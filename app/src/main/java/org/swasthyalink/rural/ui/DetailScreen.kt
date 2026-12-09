package org.swasthyalink.rural.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.swasthyalink.rural.SwasthyaApp
import org.swasthyalink.rural.data.DeliveryState
import org.swasthyalink.rural.data.DispatchStatus
import org.swasthyalink.rural.data.Facilities
import org.swasthyalink.rural.data.FacilityAction
import org.swasthyalink.rural.data.Profile
import org.swasthyalink.rural.data.ReferralView
import org.swasthyalink.rural.data.Role
import org.swasthyalink.rural.ui.theme.Line
import org.swasthyalink.rural.ui.theme.MonoLabel
import org.swasthyalink.rural.ui.theme.Muted
import org.swasthyalink.rural.ui.theme.Teal
import org.swasthyalink.rural.ui.theme.UrgentRed
import org.swasthyalink.rural.ui.theme.deliveryColor
import org.swasthyalink.rural.ui.theme.priorityColor

private sealed interface Prompt {
    data object Ack : Prompt
    data class Status(val action: FacilityAction) : Prompt
    data class Dispatch(val status: DispatchStatus) : Prompt
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReferralDetailScreen(app: SwasthyaApp, profile: Profile, id: String, onBack: () -> Unit, notify: (String) -> Unit) {
    val referrals by app.repo.referrals.collectAsState()
    val mesh by app.mesh.state.collectAsState()
    val view = referrals.firstOrNull { it.env.id == id }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf<Prompt?>(null) }

    Scaffold(
        topBar = { BackTopBar(view?.env?.caseId ?: "Referral", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (view == null) {
            EmptyState("Not found", "This referral is no longer on this phone.")
            return@Scaffold
        }
        val env = view.env
        val state = view.deliveryState(profile.nodeId)
        val r = view.referral
        val isDestination = env.dest == profile.nodeId
        val isOrigin = env.origin == profile.nodeId

        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            MeshBanner(mesh) {}
            Spacer(Modifier.height(10.dp))

            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PriorityPill(env.priority)
                    Spacer(Modifier.width(8.dp))
                    DeliveryPill(state)
                }
                Spacer(Modifier.height(10.dp))
                DeliveryStepper(state)
                Spacer(Modifier.height(10.dp))
                Text(
                    when (state) {
                        DeliveryState.SAVED, DeliveryState.PENDING ->
                            if (mesh.connectedCount == 0) "Waiting for route — no device in reach. It stays on this phone and moves automatically."
                            else "Handing to a nearby device…"
                        DeliveryState.RELAYED -> "Passed on, but not yet confirmed at ${Facilities.name(env.dest)}. Transmission ≠ delivery."
                        DeliveryState.DELIVERED -> "Reached ${Facilities.name(env.dest)}; waiting for a person to acknowledge it."
                        DeliveryState.ACKNOWLEDGED -> "Acknowledged by ${view.ack?.env?.originName}."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = deliveryColor(state),
                )
            }

            SectionLabel("Message", Modifier.padding(top = 12.dp))
            Panel {
                KeyValue("Case", env.caseId ?: "—")
                KeyValue("Destination", Facilities.name(env.dest))
                KeyValue("Urgency", env.priority.label, priorityColor(env.priority))
                KeyValue("From", env.originName)
                KeyValue("Created", fmtTime(env.createdAt))
                KeyValue("Last try", view.msg.lastTryAt?.let { fmtTime(it) } ?: "—")
                KeyValue("Transfers", "${view.msg.relayCount}")
                KeyValue("Hops", "${env.hops} of max ${env.maxHops}")
                KeyValue("Expires", fmtTime(env.expiresAt))
                KeyValue("Message ID", env.id.take(8))
            }

            SectionLabel("Patient", Modifier.padding(top = 12.dp))
            Panel {
                if (r == null) {
                    Text("Encrypted. This phone carries the message but does not hold the district key.", color = Muted)
                } else {
                    Text(r.reason, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    KeyValue("Reference", r.patientRef)
                    KeyValue("Age / sex", listOf(r.ageBand, r.sex).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "—" })
                    KeyValue("Location", r.location.ifBlank { "—" })
                    KeyValue("Transport", if (r.needsTransport) "Needed" else "Not requested", if (r.needsTransport) UrgentRed else MaterialTheme.colorScheme.onSurface)
                    if (r.symptoms.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            r.symptoms.forEach { Pill(it, UrgentRed) }
                        }
                    }
                    if (r.notes.isNotBlank()) Text(r.notes, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                }
            }

            // ---- Actions by role ----
            if (isDestination && profile.role == Role.FACILITY) {
                SectionLabel("Respond", Modifier.padding(top = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { prompt = Prompt.Ack }, enabled = view.ack == null, modifier = Modifier.weight(1f)) { Text("ACKNOWLEDGE") }
                    Button(onClick = { prompt = Prompt.Status(FacilityAction.ACCEPTED) }, modifier = Modifier.weight(1f)) { Text("ACCEPT") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    OutlinedButton(onClick = { prompt = Prompt.Status(FacilityAction.ASSIGNED) }, modifier = Modifier.weight(1f)) { Text("ASSIGN") }
                    OutlinedButton(
                        onClick = { prompt = Prompt.Status(FacilityAction.ESCALATED) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = UrgentRed),
                        modifier = Modifier.weight(1f),
                    ) { Text("ESCALATE") }
                }
                TextButton(onClick = { prompt = Prompt.Status(FacilityAction.DECLINED) }) { Text("Cannot receive this patient") }
            }
            if (profile.role == Role.DISTRICT) {
                SectionLabel("Dispatch", Modifier.padding(top = 12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DispatchStatus.values().forEach { s ->
                        OutlinedButton(onClick = { prompt = Prompt.Dispatch(s) }) { Text(s.label) }
                    }
                }
            }
            if (isOrigin && state.ordinal < DeliveryState.DELIVERED.ordinal) {
                TextButton(onClick = {
                    app.mesh.syncAll()
                    scope.launch { snackbar.showSnackbar(if (mesh.connectedCount == 0) "No device in reach yet; it will retry automatically." else "Retrying with ${mesh.connectedCount} device(s)") }
                }, modifier = Modifier.padding(top = 8.dp)) { Text("Retry now") }
            }

            SectionLabel("Timeline", Modifier.padding(top = 12.dp))
            Panel {
                val tl = view.timeline()
                tl.forEachIndexed { i, e ->
                    Row {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(18.dp)) {
                            Box(Modifier.padding(top = 5.dp).size(9.dp).background(Teal, CircleShape))
                            if (i < tl.lastIndex) Box(Modifier.width(2.dp).height(34.dp).background(Line))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(fmtTime(e.at), style = MonoLabel, color = Muted, modifier = Modifier.width(80.dp).padding(top = 2.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            if (e.detail.isNotBlank()) Text(e.detail, style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
            }
            Text(
                "SwasthyaLink transmits information. It does not diagnose, allocate clinical resources or guarantee availability.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }

        prompt?.let { pr ->
            NotePrompt(pr, view, onDismiss = { prompt = null }) { note, vehicle ->
                prompt = null
                scope.launch {
                    when (pr) {
                        Prompt.Ack -> app.repo.acknowledge(view, note)
                        is Prompt.Status -> app.repo.setStatus(view, pr.action, note)
                        is Prompt.Dispatch -> app.repo.dispatch(view, pr.status, vehicle, note)
                    }
                    snackbar.showSnackbar("Saved and queued; it travels back over the mesh.")
                }
            }
        }
    }
}

@Composable
private fun NotePrompt(prompt: Prompt, view: ReferralView, onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    var note by remember { mutableStateOf("") }
    var vehicle by remember { mutableStateOf("") }
    val (title, hint, required) = when (prompt) {
        Prompt.Ack -> Triple("Acknowledge ${view.env.caseId}", "Optional message to the sender", false)
        is Prompt.Status -> when (prompt.action) {
            FacilityAction.ACCEPTED -> Triple("Accept ${view.env.caseId}", "Optional: e.g. bed 4 ready, come to emergency", false)
            FacilityAction.ASSIGNED -> Triple("Assign ${view.env.caseId}", "Staff name", true)
            FacilityAction.ESCALATED -> Triple("Escalate ${view.env.caseId}", "Why, and where should the patient go?", true)
            FacilityAction.DECLINED -> Triple("Cannot receive ${view.env.caseId}", "Reason (alerts district coordinators)", true)
        }
        is Prompt.Dispatch -> Triple(prompt.status.label, "Optional note, e.g. ETA 40 min", false)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (prompt is Prompt.Dispatch && prompt.status != DispatchStatus.UNAVAILABLE) {
                    OutlinedTextField(value = vehicle, onValueChange = { vehicle = it.take(30) }, label = { Text("Vehicle") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(value = note, onValueChange = { note = it.take(140) }, label = { Text(hint) })
            }
        },
        confirmButton = {
            TextButton(enabled = !required || note.isNotBlank(), onClick = { onConfirm(note.trim(), vehicle.trim()) }) { Text("Send") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
