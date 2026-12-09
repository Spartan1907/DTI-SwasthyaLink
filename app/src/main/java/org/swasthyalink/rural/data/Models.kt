package org.swasthyalink.rural.data

import org.json.JSONArray
import org.json.JSONObject

const val BROADCAST = "*"
const val MAX_HOPS = 12

enum class Role(val label: String, val blurb: String) {
    ASHA("ASHA / frontline worker", "Create referrals offline and track whether they reached the facility"),
    FACILITY("Facility (CHC / PHC)", "Receive referrals, acknowledge, accept or escalate; publish medicine and bed status"),
    DISTRICT("Ambulance / district coordinator", "See transport requests and escalations, update dispatch status"),
    RELAY("Relay node", "Carry messages between villages and facilities (store and forward)")
}

enum class MsgType { REFERRAL, RECEIPT, ACK, STATUS, RESOURCE, DISPATCH }

enum class Priority(val label: String) { URGENT("Urgent"), HIGH("High"), ROUTINE("Routine") }

/** Distinct states reduce false confidence: queued is not sent; transmitted is not delivered; delivered is not acknowledged. */
enum class DeliveryState(val label: String) {
    SAVED("Saved locally"),
    PENDING("Pending"),
    RELAYED("Relayed"),
    DELIVERED("Delivered"),
    ACKNOWLEDGED("Acknowledged")
}

enum class StockLevel(val label: String) { IN_STOCK("In stock"), LOW("Low"), OUT("Out") }

enum class FacilityAction(val label: String) { ACCEPTED("Accepted"), ESCALATED("Escalated"), ASSIGNED("Assigned"), DECLINED("Cannot receive") }

enum class DispatchStatus(val label: String) { DISPATCHED("Ambulance dispatched"), EN_ROUTE("Patient en route"), ARRIVED("Arrived at facility"), UNAVAILABLE("No vehicle available") }

data class Facility(val id: String, val name: String)

object Facilities {
    val all = listOf(
        Facility("CHC-NORTH", "CHC North"),
        Facility("CHC-SOUTH", "CHC South"),
        Facility("PHC-EAST", "PHC East"),
        Facility("DH-DISTRICT", "District Hospital"),
    )

    fun name(id: String): String = all.firstOrNull { it.id == id }?.name ?: id
}

val TRACKED_MEDICINES = listOf(
    "ORS + Zinc",
    "Paracetamol",
    "Amoxicillin",
    "Oxytocin",
    "Magnesium sulphate",
    "IV fluids (RL / NS)",
    "Anti-snake venom",
    "Oxygen cylinder",
)

val SYMPTOMS = listOf(
    "High fever", "Breathing difficulty", "Bleeding", "Labour / delivery", "Injury / trauma",
    "Snake bite", "Diarrhoea / dehydration", "Unconscious", "Chest pain", "Convulsions",
)

val AGE_BANDS = listOf("0-5", "6-17", "18-44", "45-64", "65+")

data class Profile(
    val nodeId: String,
    val displayName: String,
    val role: Role,
    val passphrase: String,
)

/**
 * The unit that crosses the district. Routing metadata is in the clear (id, timestamps, priority,
 * hops, expiry, case id) so relays can store, forward and deduplicate; the clinical payload is
 * AES-GCM encrypted with the district key.
 */
data class Envelope(
    val id: String,
    val type: MsgType,
    val origin: String,
    val originName: String,
    val dest: String,
    val priority: Priority,
    val createdAt: Long,
    val expiresAt: Long,
    val hops: Int,
    val maxHops: Int,
    val refId: String?,
    val caseId: String?,
    val payload: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("type", type.name); put("o", origin); put("on", originName); put("d", dest)
        put("p", priority.name); put("c", createdAt); put("x", expiresAt); put("h", hops); put("mh", maxHops)
        if (refId != null) put("r", refId)
        if (caseId != null) put("cid", caseId)
        put("pl", payload)
    }

    companion object {
        fun fromJson(o: JSONObject) = Envelope(
            id = o.getString("id"),
            type = MsgType.valueOf(o.getString("type")),
            origin = o.getString("o"),
            originName = o.optString("on"),
            dest = o.getString("d"),
            priority = Priority.valueOf(o.getString("p")),
            createdAt = o.getLong("c"),
            expiresAt = o.getLong("x"),
            hops = o.getInt("h"),
            maxHops = o.optInt("mh", MAX_HOPS),
            refId = o.optString("r").ifEmpty { null },
            caseId = o.optString("cid").ifEmpty { null },
            payload = o.getString("pl"),
        )
    }
}

data class StoredMessage(
    val env: Envelope,
    val receivedAt: Long,
    val relayCount: Int,
    val firstRelayAt: Long?,
    val lastTryAt: Long?,
    /** Decrypted payload, or null when this device does not hold the right district key. */
    val body: JSONObject? = null,
)

data class AuditEntry(val at: Long, val action: String, val detail: String)

// ---------- Payloads ----------

data class Referral(
    val patientRef: String,
    val ageBand: String,
    val sex: String,
    val reason: String,
    val symptoms: List<String>,
    val location: String,
    val needsTransport: Boolean,
    val notes: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("pref", patientRef); put("age", ageBand); put("sex", sex); put("reason", reason)
        put("sym", JSONArray(symptoms)); put("loc", location); put("tx", needsTransport); put("notes", notes)
    }

    companion object {
        fun fromJson(o: JSONObject): Referral {
            val arr = o.optJSONArray("sym") ?: JSONArray()
            return Referral(
                patientRef = o.optString("pref"),
                ageBand = o.optString("age"),
                sex = o.optString("sex"),
                reason = o.optString("reason"),
                symptoms = (0 until arr.length()).map { arr.getString(it) },
                location = o.optString("loc"),
                needsTransport = o.optBoolean("tx"),
                notes = o.optString("notes"),
            )
        }
    }
}

data class ResourceStatus(
    val facilityId: String,
    val bedsFree: Int,
    val bedsTotal: Int,
    val ambulanceAvailable: Boolean,
    val doctorOnDuty: Boolean,
    val medicines: Map<String, StockLevel>,
    val note: String,
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("fid", facilityId); put("bf", bedsFree); put("bt", bedsTotal)
        put("amb", ambulanceAvailable); put("doc", doctorOnDuty); put("note", note)
        put("med", JSONObject().apply { medicines.forEach { (k, v) -> put(k, v.name) } })
    }

    companion object {
        fun fromJson(o: JSONObject, at: Long, by: String): ResourceStatus {
            val med = o.optJSONObject("med") ?: JSONObject()
            val map = linkedMapOf<String, StockLevel>()
            med.keys().forEach { k -> runCatching { map[k] = StockLevel.valueOf(med.getString(k)) } }
            return ResourceStatus(
                facilityId = o.optString("fid"),
                bedsFree = o.optInt("bf"),
                bedsTotal = o.optInt("bt"),
                ambulanceAvailable = o.optBoolean("amb"),
                doctorOnDuty = o.optBoolean("doc"),
                medicines = map,
                note = o.optString("note"),
                updatedAt = at,
                updatedBy = by,
            )
        }
    }
}

data class TimelineEntry(val at: Long, val title: String, val detail: String = "")

/** A referral plus everything the district has said about it (receipts, acks, status, dispatch). */
data class ReferralView(
    val msg: StoredMessage,
    val referral: Referral?,
    val related: List<StoredMessage>,
) {
    val env get() = msg.env
    val receipt: StoredMessage? = related.filter { it.env.type == MsgType.RECEIPT }.minByOrNull { it.env.createdAt }
    val ack: StoredMessage? = related.filter { it.env.type == MsgType.ACK }.minByOrNull { it.env.createdAt }
    val statuses: List<StoredMessage> = related.filter { it.env.type == MsgType.STATUS }.sortedBy { it.env.createdAt }
    val dispatches: List<StoredMessage> = related.filter { it.env.type == MsgType.DISPATCH }.sortedBy { it.env.createdAt }

    val latestAction: FacilityAction? = statuses.lastOrNull()?.body?.optString("action")
        ?.let { runCatching { FacilityAction.valueOf(it) }.getOrNull() }
    val assignee: String? = statuses.lastOrNull { it.body?.optString("action") == FacilityAction.ASSIGNED.name }
        ?.body?.optString("note")?.ifBlank { null }
    val latestDispatch: DispatchStatus? = dispatches.lastOrNull()?.body?.optString("status")
        ?.let { runCatching { DispatchStatus.valueOf(it) }.getOrNull() }

    fun deliveryState(myNode: String): DeliveryState = when {
        ack != null -> DeliveryState.ACKNOWLEDGED
        receipt != null -> DeliveryState.DELIVERED
        msg.relayCount > 0 || env.origin != myNode -> DeliveryState.RELAYED
        else -> DeliveryState.PENDING
    }

    val isOpen: Boolean
        get() = latestAction != FacilityAction.DECLINED && latestDispatch != DispatchStatus.ARRIVED &&
            !(latestAction == FacilityAction.ACCEPTED && referral?.needsTransport != true)

    val needsDistrict: Boolean
        get() = referral?.needsTransport == true || latestAction == FacilityAction.ESCALATED ||
            latestAction == FacilityAction.DECLINED

    fun timeline(): List<TimelineEntry> {
        val out = mutableListOf<TimelineEntry>()
        out += TimelineEntry(env.createdAt, "Saved locally", "On ${env.originName}'s phone")
        out += TimelineEntry(env.createdAt, "Pending", "Queued in outbox, waiting for a route")
        msg.firstRelayAt?.let { out += TimelineEntry(it, "Relayed", "Handed to a nearby device (${msg.relayCount} transfer(s))") }
        receipt?.let { out += TimelineEntry(it.env.createdAt, "Delivered", "Received by ${Facilities.name(it.env.origin)} after ${env.hops}+ hop(s)") }
        ack?.let {
            val note = it.body?.optString("note").orEmpty()
            out += TimelineEntry(it.env.createdAt, "Acknowledged", "by ${it.env.originName}" + if (note.isNotBlank()) " — $note" else "")
        }
        statuses.forEach { s ->
            val action = s.body?.optString("action")?.let { a -> runCatching { FacilityAction.valueOf(a).label }.getOrNull() } ?: "Status"
            val note = s.body?.optString("note").orEmpty()
            out += TimelineEntry(s.env.createdAt, action, "by ${s.env.originName}" + if (note.isNotBlank()) " — $note" else "")
        }
        dispatches.forEach { d ->
            val st = d.body?.optString("status")?.let { a -> runCatching { DispatchStatus.valueOf(a).label }.getOrNull() } ?: "Dispatch"
            val parts = listOfNotNull(
                d.body?.optString("vehicle")?.ifBlank { null },
                d.body?.optString("note")?.ifBlank { null },
            )
            out += TimelineEntry(d.env.createdAt, st, "by ${d.env.originName}" + if (parts.isNotEmpty()) " — " + parts.joinToString(" · ") else "")
        }
        return out.sortedBy { it.at }
    }
}
