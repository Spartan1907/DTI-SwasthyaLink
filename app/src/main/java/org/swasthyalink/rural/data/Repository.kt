package org.swasthyalink.rural.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.swasthyalink.rural.util.Notifier
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Single source of truth. Everything is written to the local database first; the mesh only
 * ever moves envelopes between local databases. Nothing here requires connectivity.
 */
class Repository(context: Context, private val notifier: Notifier) {
    private val db = Db(context)
    private val prefs = context.getSharedPreferences("profile", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _profile = MutableStateFlow(loadProfile())
    val profile: StateFlow<Profile?> = _profile.asStateFlow()

    private val _messages = MutableStateFlow<List<StoredMessage>>(emptyList())
    val messages: StateFlow<List<StoredMessage>> = _messages.asStateFlow()

    private val _referrals = MutableStateFlow<List<ReferralView>>(emptyList())
    val referrals: StateFlow<List<ReferralView>> = _referrals.asStateFlow()

    private val _resources = MutableStateFlow<Map<String, ResourceStatus>>(emptyMap())
    val resources: StateFlow<Map<String, ResourceStatus>> = _resources.asStateFlow()

    private val _audit = MutableStateFlow<List<AuditEntry>>(emptyList())
    val audit: StateFlow<List<AuditEntry>> = _audit.asStateFlow()

    /** Set by the mesh: called whenever this device creates a new envelope that should go out. */
    @Volatile var outgoing: ((Envelope) -> Unit)? = null

    @Volatile private var cipherCache: Pair<String, PayloadCipher>? = null
    private val plainCache = ConcurrentHashMap<String, JSONObject>()

    init {
        scope.launch { reload() }
    }

    // ---------------- Profile ----------------

    private fun loadProfile(): Profile? {
        val node = prefs.getString("nodeId", null) ?: return null
        return Profile(
            nodeId = node,
            displayName = prefs.getString("name", "") ?: "",
            role = Role.valueOf(prefs.getString("role", Role.ASHA.name)!!),
            passphrase = prefs.getString("pass", PayloadCipher.DEFAULT_PASSPHRASE)!!,
        )
    }

    fun saveProfile(p: Profile) {
        prefs.edit().putString("nodeId", p.nodeId).putString("name", p.displayName)
            .putString("role", p.role.name).putString("pass", p.passphrase).apply()
        _profile.value = p
        scope.launch {
            writeAudit("Profile", "${p.role.label} · ${p.nodeId}")
            reload()
        }
    }

    fun changePassphrase(pass: String) {
        val p = _profile.value ?: return
        saveProfile(p.copy(passphrase = pass))
    }

    fun newNodeId(role: Role, facilityId: String?): String = when (role) {
        Role.FACILITY -> facilityId ?: Facilities.all.first().id
        Role.ASHA -> "ASHA-" + shortCode()
        Role.DISTRICT -> "DIST-" + shortCode()
        Role.RELAY -> "RELAY-" + shortCode()
    }

    private fun shortCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..4).map { chars[Random.nextInt(chars.length)] }.joinToString("")
    }

    private fun cipher(): PayloadCipher? {
        val p = _profile.value ?: return null
        cipherCache?.let { if (it.first == p.passphrase) return it.second }
        val c = PayloadCipher(p.passphrase)
        plainCache.clear()
        cipherCache = p.passphrase to c
        return c
    }

    // ---------------- Reads ----------------

    private suspend fun reload() = withContext(Dispatchers.IO) {
        val rows = mutex.withLock { db.all() }
        val c = cipher()
        val msgs = rows.map { m ->
            val body = plainCache[m.env.id] ?: c?.open(m.env.payload, m.env.id)
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?.also { plainCache[m.env.id] = it }
            m.copy(body = body)
        }
        _messages.value = msgs

        val byRef = msgs.filter { it.env.refId != null }.groupBy { it.env.refId!! }
        _referrals.value = msgs.filter { it.env.type == MsgType.REFERRAL }.map { m ->
            ReferralView(m, m.body?.let { runCatching { Referral.fromJson(it) }.getOrNull() }, byRef[m.env.id].orEmpty())
        }

        _resources.value = msgs.filter { it.env.type == MsgType.RESOURCE && it.body != null }
            .map { ResourceStatus.fromJson(it.body!!, it.env.createdAt, it.env.originName) }
            .groupBy { it.facilityId }
            .mapValues { (_, list) -> list.maxBy { it.updatedAt } }

        _audit.value = mutex.withLock { db.auditLog(200) }
    }

    fun refresh() {
        scope.launch { reload() }
    }

    /** Most recent unexpired message ids, sent to a peer on connect so it can send only what we lack. */
    suspend fun inventory(): List<String> = mutex.withLock { db.carriable(System.currentTimeMillis(), 500) }.map { it.id }

    suspend fun carriable(): List<Envelope> = mutex.withLock { db.carriable(System.currentTimeMillis(), 500) }

    // ---------------- Writes ----------------

    private suspend fun writeAudit(action: String, detail: String) {
        mutex.withLock { db.audit(System.currentTimeMillis(), action, detail) }
    }

    private suspend fun emit(
        type: MsgType,
        dest: String,
        priority: Priority,
        refId: String?,
        caseId: String?,
        body: JSONObject,
        ttlHours: Int,
    ): Envelope {
        val p = _profile.value ?: error("Not set up")
        val c = cipher() ?: error("No key")
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val env = Envelope(
            id = id, type = type, origin = p.nodeId, originName = p.displayName, dest = dest,
            priority = priority, createdAt = now, expiresAt = now + ttlHours * 3_600_000L,
            hops = 0, maxHops = MAX_HOPS, refId = refId, caseId = caseId,
            payload = c.seal(body.toString(), id),
        )
        plainCache[id] = body
        mutex.withLock { db.insertIfNew(env, now) }
        reload()
        outgoing?.invoke(env)
        return env
    }

    suspend fun createReferral(dest: String, priority: Priority, referral: Referral): Envelope {
        val caseId = "R-" + Random.nextInt(1000, 9999)
        val env = emit(MsgType.REFERRAL, dest, priority, null, caseId, referral.toJson(), ttlHours = 72)
        writeAudit("Referral saved", "$caseId → ${Facilities.name(dest)} (${priority.label})")
        reload()
        return env
    }

    suspend fun acknowledge(view: ReferralView, note: String) {
        emit(MsgType.ACK, view.env.origin, view.env.priority, view.env.id, view.env.caseId, JSONObject().put("note", note), 72)
        writeAudit("Acknowledged", view.env.caseId.orEmpty())
        reload()
    }

    suspend fun setStatus(view: ReferralView, action: FacilityAction, note: String) {
        if (view.ack == null && view.env.dest == _profile.value?.nodeId) {
            // Any facility response implies the request was seen.
            acknowledge(view, "")
        }
        emit(MsgType.STATUS, BROADCAST, view.env.priority, view.env.id, view.env.caseId,
            JSONObject().put("action", action.name).put("note", note), 72)
        writeAudit(action.label, "${view.env.caseId} ${note}".trim())
        reload()
    }

    suspend fun dispatch(view: ReferralView, status: DispatchStatus, vehicle: String, note: String) {
        emit(MsgType.DISPATCH, BROADCAST, view.env.priority, view.env.id, view.env.caseId,
            JSONObject().put("status", status.name).put("vehicle", vehicle).put("note", note), 72)
        writeAudit(status.label, "${view.env.caseId} $vehicle".trim())
        reload()
    }

    suspend fun publishResources(rs: ResourceStatus) {
        emit(MsgType.RESOURCE, BROADCAST, Priority.ROUTINE, null, null, rs.toJson(), ttlHours = 24)
        writeAudit("Status published", "${Facilities.name(rs.facilityId)}: ${rs.bedsFree}/${rs.bedsTotal} beds")
        reload()
    }

    suspend fun markRelayed(id: String) {
        mutex.withLock { db.markRelayed(id, System.currentTimeMillis()) }
        reload()
    }

    /**
     * Called by the mesh for every envelope a peer sends. Deduplicates by id, stores, and, if
     * this device is the destination of a referral, issues a delivery receipt.
     * Returns true when the envelope was new (so the mesh should keep forwarding it).
     */
    suspend fun receive(env: Envelope): Boolean {
        val now = System.currentTimeMillis()
        if (env.expiresAt < now) return false
        val isNew = mutex.withLock { db.insertIfNew(env, now) }
        if (!isNew) return false
        val me = _profile.value

        if (me != null && env.type == MsgType.REFERRAL && env.dest == me.nodeId) {
            writeAudit("Referral received", "${env.caseId} from ${env.originName} (${env.hops} hop(s))")
            val already = mutex.withLock { db.exists(MsgType.RECEIPT, env.id, me.nodeId) }
            if (!already) {
                emit(MsgType.RECEIPT, env.origin, env.priority, env.id, env.caseId, JSONObject().put("hops", env.hops), 72)
            }
        }
        reload()
        if (me != null) notifyIfRelevant(env, me)
        return true
    }

    private fun bodyOf(env: Envelope): JSONObject? = plainCache[env.id]

    private fun notifyIfRelevant(env: Envelope, me: Profile) {
        val label = env.caseId ?: "Message"
        when (env.type) {
            MsgType.REFERRAL -> {
                val view = _referrals.value.firstOrNull { it.env.id == env.id }
                if (env.dest == me.nodeId) {
                    notifier.alert(
                        "New ${env.priority.label.lowercase()} referral $label",
                        "From ${env.originName}: ${view?.referral?.reason ?: "open to view"}",
                        env.priority == Priority.URGENT,
                    )
                } else if (me.role == Role.DISTRICT && view?.referral?.needsTransport == true) {
                    notifier.alert("Transport requested: $label", "${env.priority.label} · to ${Facilities.name(env.dest)}", env.priority == Priority.URGENT)
                }
            }
            MsgType.RECEIPT, MsgType.ACK, MsgType.STATUS, MsgType.DISPATCH -> {
                val ref = _referrals.value.firstOrNull { it.env.id == env.refId } ?: return
                val body = bodyOf(env)
                val text = when (env.type) {
                    MsgType.RECEIPT -> "Delivered to ${Facilities.name(env.origin)}"
                    MsgType.ACK -> "Acknowledged by ${env.originName}"
                    MsgType.STATUS -> body?.optString("action")?.let { runCatching { FacilityAction.valueOf(it).label }.getOrNull() } ?: "Status update"
                    else -> body?.optString("status")?.let { runCatching { DispatchStatus.valueOf(it).label }.getOrNull() } ?: "Dispatch update"
                }
                if (ref.env.origin == me.nodeId) {
                    notifier.alert("$label · $text", "Referral to ${Facilities.name(ref.env.dest)}", false)
                } else if (me.role == Role.DISTRICT && env.type == MsgType.STATUS &&
                    body?.optString("action").let { it == FacilityAction.ESCALATED.name || it == FacilityAction.DECLINED.name }
                ) {
                    notifier.alert("$label · $text", body?.optString("note").orEmpty(), true)
                }
            }
            MsgType.RESOURCE -> Unit
        }
    }

    // ---------------- Maintenance ----------------

    suspend fun resetAll() {
        mutex.withLock { db.clearAll() }
        plainCache.clear()
        prefs.edit().clear().apply()
        _profile.value = null
        reload()
    }

    /** Fills the device with an illustrative scenario (mirrors the deck's prototype screens). */
    suspend fun loadDemoData() {
        val me = _profile.value ?: return
        val c = cipher() ?: return
        val now = System.currentTimeMillis()
        val min = 60_000L
        val asha = if (me.role == Role.ASHA) me.nodeId else "ASHA-DEMO"
        val ashaName = if (me.role == Role.ASHA) me.displayName else "Sunita (demo ASHA)"
        val facility = if (me.role == Role.FACILITY) me.nodeId else "CHC-NORTH"

        fun env(type: MsgType, origin: String, originName: String, dest: String, pr: Priority, ago: Long,
                ref: String?, case: String?, body: JSONObject, hops: Int = 2): Envelope {
            val id = UUID.randomUUID().toString()
            plainCache[id] = body
            return Envelope(id, type, origin, originName, dest, pr, now - ago * min, now + 48 * 3_600_000L,
                hops, MAX_HOPS, ref, case, c.seal(body.toString(), id))
        }

        val batch = mutableListOf<Envelope>()
        val relayed = mutableListOf<Envelope>()

        fun referral(case: String, pr: Priority, ago: Long, dest: String, r: Referral): Envelope =
            env(MsgType.REFERRAL, asha, ashaName, dest, pr, ago, null, case, r.toJson()).also { batch += it; relayed += it }

        fun follow(ref: Envelope, type: MsgType, origin: String, name: String, ago: Long, body: JSONObject) {
            batch += env(type, origin, name, if (type == MsgType.ACK || type == MsgType.RECEIPT) ref.origin else BROADCAST,
                ref.priority, ago, ref.id, ref.caseId, body)
        }

        val r247 = referral("R-0247", Priority.URGENT, 60, facility, Referral(
            "HH-112 / K.D.", "0-5", "F", "High fever + breathing difficulty",
            listOf("High fever", "Breathing difficulty"), "Ward 4, Rampur", true, "SpO2 not measured; child lethargic"))
        follow(r247, MsgType.RECEIPT, facility, Facilities.name(facility), 53, JSONObject().put("hops", 2))

        val r245 = referral("R-0245", Priority.HIGH, 75, facility, Referral(
            "HH-087 / M.B.", "18-44", "F", "Third-trimester bleeding",
            listOf("Bleeding"), "Kheri village", true, ""))
        follow(r245, MsgType.RECEIPT, facility, Facilities.name(facility), 70, JSONObject().put("hops", 3))
        follow(r245, MsgType.ACK, facility, "${Facilities.name(facility)} desk", 68, JSONObject().put("note", ""))
        follow(r245, MsgType.STATUS, facility, "${Facilities.name(facility)} desk", 66, JSONObject().put("action", "ASSIGNED").put("note", "A. Singh"))
        follow(r245, MsgType.DISPATCH, "DIST-DEMO", "District 108 desk", 60, JSONObject().put("status", "DISPATCHED").put("vehicle", "108 / KA-02").put("note", "ETA 40 min"))

        val r241 = referral("R-0241", Priority.ROUTINE, 140, facility, Referral(
            "HH-034 / R.P.", "45-64", "M", "Diabetic foot wound, worsening",
            listOf("Injury / trauma"), "Sonpur", false, "Can travel by bus"))
        follow(r241, MsgType.RECEIPT, facility, Facilities.name(facility), 120, JSONObject().put("hops", 1))
        follow(r241, MsgType.ACK, facility, "${Facilities.name(facility)} desk", 110, JSONObject().put("note", "Come to OPD tomorrow 10am"))
        follow(r241, MsgType.STATUS, facility, "${Facilities.name(facility)} desk", 109, JSONObject().put("action", "ACCEPTED").put("note", ""))

        val r250 = referral("R-0250", Priority.HIGH, 45, "CHC-SOUTH", Referral(
            "HH-201 / S.Y.", "18-44", "F", "Prolonged labour",
            listOf("Labour / delivery"), "Bhojpur", true, ""))
        follow(r250, MsgType.RECEIPT, "CHC-SOUTH", "CHC South", 40, JSONObject().put("hops", 2))
        follow(r250, MsgType.STATUS, "CHC-SOUTH", "CHC South desk", 35, JSONObject().put("action", "ESCALATED").put("note", "No obstetrician on duty, refer to District Hospital"))

        // Still waiting for a route: never handed to another device.
        batch += env(MsgType.REFERRAL, asha, ashaName, "PHC-EAST", Priority.URGENT, 5, null, "R-0252",
            Referral("HH-150 / A.K.", "65+", "M", "Snake bite, left leg", listOf("Snake bite"), "Field near Dhanpur", true, "Bite ~30 min ago").toJson(), hops = 0)

        fun res(fid: String, bf: Int, bt: Int, amb: Boolean, doc: Boolean, ago: Long, vararg med: Pair<String, StockLevel>) {
            val rs = ResourceStatus(fid, bf, bt, amb, doc,
                TRACKED_MEDICINES.associateWith { StockLevel.IN_STOCK } + med.toMap(), "")
            batch += env(MsgType.RESOURCE, fid, "${Facilities.name(fid)} (demo)", BROADCAST, Priority.ROUTINE, ago, null, null, rs.toJson())
        }
        res("CHC-NORTH", 4, 30, true, true, 25, "Anti-snake venom" to StockLevel.LOW, "Oxygen cylinder" to StockLevel.LOW)
        res("CHC-SOUTH", 0, 24, false, false, 50, "Oxytocin" to StockLevel.OUT)
        res("PHC-EAST", 2, 6, false, true, 90, "Anti-snake venom" to StockLevel.IN_STOCK, "IV fluids (RL / NS)" to StockLevel.LOW)
        res("DH-DISTRICT", 18, 120, true, true, 15)

        mutex.withLock {
            batch.forEach { db.insertIfNew(it, now) }
            relayed.forEach { db.markRelayed(it.id, it.createdAt + 4 * min) }
            db.audit(now, "Demo data", "Loaded illustrative scenario (${batch.size} messages)")
        }
        reload()
    }
}
