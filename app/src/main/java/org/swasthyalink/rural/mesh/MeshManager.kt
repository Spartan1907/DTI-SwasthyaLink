package org.swasthyalink.rural.mesh

import android.content.Context
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.swasthyalink.rural.data.Envelope
import org.swasthyalink.rural.data.Repository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Store-and-forward mesh over Google Nearby Connections (Bluetooth, BLE and Wi-Fi Direct;
 * no internet or cellular needed).
 *
 * Every phone advertises and discovers at the same time. When two phones meet they swap an
 * inventory of message ids and send each other only what the other lacks (epidemic routing).
 * New messages are pushed to every connected peer and re-forwarded until they expire or hit
 * the hop limit. Duplicates are dropped by message id, so retries are safe.
 *
 * Long-range LoRa radios would plug in here as a second transport carrying the same envelopes.
 */
class MeshManager(context: Context, private val repo: Repository) {

    data class Peer(val endpointId: String, val nodeId: String, val name: String, val role: String, val connected: Boolean, val since: Long)

    data class State(
        val running: Boolean = false,
        val peers: List<Peer> = emptyList(),
        val log: List<String> = emptyList(),
        val error: String? = null,
        val lastSync: Long? = null,
    ) {
        val connectedCount get() = peers.count { it.connected }
    }

    private val appContext = context.applicationContext
    private val client by lazy { Nearby.getConnectionsClient(appContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val peers = ConcurrentHashMap<String, Peer>()
    private val pending = ConcurrentHashMap<Long, String>() // Nearby payload id -> message id
    private var syncJob: Job? = null
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        repo.outgoing = { env -> broadcast(env, exceptEndpoint = null) }
    }

    private fun log(line: String) {
        _state.update { it.copy(log = (listOf("${clock.format(Date())}  $line") + it.log).take(80)) }
    }

    private fun publishPeers() {
        _state.update { it.copy(peers = peers.values.sortedBy { p -> p.name }) }
    }

    private fun myEndpointName(): String? {
        val p = repo.profile.value ?: return null
        return "${p.nodeId}|${p.displayName.take(18)}|${p.role.name}"
    }

    private fun parseName(raw: String): Triple<String, String, String> {
        val parts = raw.split("|")
        return Triple(parts.getOrElse(0) { raw }, parts.getOrElse(1) { raw }, parts.getOrElse(2) { "" })
    }

    // ---------------- Lifecycle ----------------

    @Synchronized
    fun start() {
        if (_state.value.running) return
        val name = myEndpointName() ?: return
        _state.update { it.copy(running = true, error = null) }
        log("Starting mesh")

        client.startAdvertising(name, SERVICE_ID, lifecycle, AdvertisingOptions.Builder().setStrategy(STRATEGY).build())
            .addOnSuccessListener { log("Advertising to nearby devices") }
            .addOnFailureListener { e -> failAndStop("Could not advertise", e) }

        client.startDiscovery(SERVICE_ID, discovery, DiscoveryOptions.Builder().setStrategy(STRATEGY).build())
            .addOnSuccessListener { log("Scanning for nearby devices") }
            .addOnFailureListener { e -> failAndStop("Could not scan", e) }

        syncJob = scope.launch {
            while (isActive) {
                delay(30_000)
                syncAll()
            }
        }
    }

    @Synchronized
    fun stop() {
        if (!_state.value.running) return
        syncJob?.cancel()
        runCatching {
            client.stopAdvertising()
            client.stopDiscovery()
            client.stopAllEndpoints()
        }
        peers.clear()
        pending.clear()
        _state.update { it.copy(running = false, peers = emptyList()) }
        log("Mesh stopped; new messages stay queued on this phone")
    }

    /** Stops the mesh so the Start button is offered again, and explains the Nearby status code. */
    private fun failAndStop(what: String, e: Exception) {
        val code = (e as? ApiException)?.statusCode
        val reason = when (code) {
            8030, 8031, 8037, 8038, 8039 -> "Bluetooth permission missing. Tap Start and allow \"Nearby devices\"."
            8032, 8033 -> "Wi-Fi permission missing."
            8034, 8036 -> "Location permission missing. Tap Start and allow Location (needed by Android to scan for nearby phones)."
            8040 -> "\"Nearby devices\" (Wi-Fi) permission missing. Tap Start and allow it."
            8007 -> "Bluetooth or Wi-Fi radio problem. Turn Bluetooth and Wi-Fi off and on, then tap Start."
            8001, 8002 -> null // already running, harmless
            else -> e.message
        }
        if (reason == null) return
        val msg = "$what: $reason" + (code?.let { " (code $it)" } ?: "")
        stop()
        log(msg)
        _state.update { it.copy(error = msg) }
    }

    /** Re-exchange inventories with every connected peer (retry path). */
    fun syncAll() {
        val connected = peers.values.filter { it.connected }
        connected.forEach { sendHello(it.endpointId) }
        if (connected.isNotEmpty()) _state.update { it.copy(lastSync = System.currentTimeMillis()) }
    }

    // ---------------- Nearby callbacks ----------------

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val (node, name, _) = parseName(info.endpointName)
            if (peers[endpointId]?.connected == true) return
            val me = repo.profile.value?.nodeId ?: return
            if (node == me) return // our own (or a stale) advertisement
            log("Found $name ($node)")
            // Tie-break so both sides don't dial at once; the other side retries if nothing happens.
            if (me < node) {
                requestConnection(endpointId)
            } else {
                scope.launch {
                    delay(6_000)
                    if (peers[endpointId] == null) requestConnection(endpointId)
                }
            }
        }

        override fun onEndpointLost(endpointId: String) {
            log("Lost sight of a device")
        }
    }

    private fun requestConnection(endpointId: String) {
        val name = myEndpointName() ?: return
        client.requestConnection(name, endpointId, lifecycle)
            .addOnFailureListener { e -> log("Connect attempt failed: ${e.message}") }
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val (node, name, role) = parseName(info.endpointName)
            if (node == repo.profile.value?.nodeId) {
                client.rejectConnection(endpointId)
                return
            }
            peers[endpointId] = Peer(endpointId, node, name, role, connected = false, since = System.currentTimeMillis())
            publishPeers()
            // Payloads are end-to-end encrypted with the district key, so the link itself is auto-accepted.
            client.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            val peer = peers[endpointId]
            if (result.status.isSuccess && peer != null) {
                peers[endpointId] = peer.copy(connected = true, since = System.currentTimeMillis())
                log("Connected to ${peer.name} (${peer.nodeId})")
                sendHello(endpointId)
            } else {
                peers.remove(endpointId)
                log("Connection to ${peer?.name ?: "device"} failed (${result.status.statusCode})")
            }
            publishPeers()
        }

        override fun onDisconnected(endpointId: String) {
            val peer = peers.remove(endpointId)
            log("Disconnected from ${peer?.name ?: "device"}")
            publishPeers()
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes() ?: return
            scope.launch {
                runCatching { handleFrame(endpointId, String(bytes, Charsets.UTF_8)) }
                    .onFailure { log("Bad frame: ${it.message}") }
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            when (update.status) {
                PayloadTransferUpdate.Status.SUCCESS ->
                    pending.remove(update.payloadId)?.let { id -> scope.launch { repo.markRelayed(id) } }
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED ->
                    pending.remove(update.payloadId)?.let { log("Transfer failed; will retry on next sync") }
                else -> Unit
            }
        }
    }

    // ---------------- Protocol ----------------

    private fun sendHello(endpointId: String) {
        scope.launch {
            val ids = JSONArray(repo.inventory())
            sendFrame(endpointId, JSONObject().put("t", "hello").put("ids", ids), messageId = null)
        }
    }

    private suspend fun handleFrame(endpointId: String, text: String) {
        val o = JSONObject(text)
        when (o.getString("t")) {
            "hello" -> {
                val arr = o.getJSONArray("ids")
                val theirs = HashSet<String>(arr.length()).apply { for (i in 0 until arr.length()) add(arr.getString(i)) }
                val missing = repo.carriable().filter { it.id !in theirs }
                if (missing.isNotEmpty()) {
                    log("Sending ${missing.size} message(s) to ${peers[endpointId]?.name ?: "peer"}")
                    missing.forEach { sendEnvelope(endpointId, it) }
                }
                _state.update { it.copy(lastSync = System.currentTimeMillis()) }
            }
            "msg" -> {
                val env = Envelope.fromJson(o.getJSONObject("env"))
                val isNew = repo.receive(env)
                if (isNew) {
                    log("Received ${env.type.name.lowercase()} ${env.caseId ?: ""} from ${peers[endpointId]?.name ?: "peer"} (hop ${env.hops})")
                    if (env.hops < env.maxHops) broadcast(env, exceptEndpoint = endpointId)
                }
            }
        }
    }

    private fun broadcast(env: Envelope, exceptEndpoint: String?) {
        peers.values.filter { it.connected && it.endpointId != exceptEndpoint }
            .forEach { sendEnvelope(it.endpointId, env) }
    }

    private fun sendEnvelope(endpointId: String, env: Envelope) {
        val forwarded = env.copy(hops = env.hops + 1)
        sendFrame(endpointId, JSONObject().put("t", "msg").put("env", forwarded.toJson()), env.id)
    }

    private fun sendFrame(endpointId: String, frame: JSONObject, messageId: String?) {
        val payload = Payload.fromBytes(frame.toString().toByteArray(Charsets.UTF_8))
        if (messageId != null) pending[payload.id] = messageId
        client.sendPayload(endpointId, payload)
            .addOnFailureListener { e ->
                pending.remove(payload.id)
                log("Send failed: ${e.message}")
            }
    }

    companion object {
        const val SERVICE_ID = "org.swasthyalink.rural.mesh"
        private val STRATEGY = Strategy.P2P_CLUSTER
    }
}
