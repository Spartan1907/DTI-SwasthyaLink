package org.swasthyalink.rural.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.swasthyalink.rural.SwasthyaApp
import org.swasthyalink.rural.data.Facilities
import org.swasthyalink.rural.data.MsgType
import org.swasthyalink.rural.data.Profile
import org.swasthyalink.rural.data.StockLevel
import org.swasthyalink.rural.mesh.MeshService
import org.swasthyalink.rural.ui.theme.MonoLabel
import org.swasthyalink.rural.ui.theme.Muted
import org.swasthyalink.rural.ui.theme.OkGreen
import org.swasthyalink.rural.ui.theme.UrgentRed
import org.swasthyalink.rural.ui.theme.HighAmber
import org.swasthyalink.rural.ui.theme.stockColor

// ---------------- Facilities board ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacilitiesBoardScreen(app: SwasthyaApp, modifier: Modifier) {
    val resources by app.repo.resources.collectAsState()
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Facility status", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Last status each facility broadcast. It may be hours old; it is not a guarantee of availability.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
        items(Facilities.all, key = { it.id }) { f ->
            val r = resources[f.id]
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(r?.let { ago(it.updatedAt) } ?: "no update", style = MonoLabel, color = Muted)
                }
                if (r == null) {
                    Text("No status has reached this phone yet.", style = MaterialTheme.typography.bodySmall, color = Muted)
                } else {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill("${r.bedsFree}/${r.bedsTotal} beds", if (r.bedsFree == 0) UrgentRed else OkGreen)
                        Pill(if (r.ambulanceAvailable) "Ambulance" else "No ambulance", if (r.ambulanceAvailable) OkGreen else HighAmber)
                        Pill(if (r.doctorOnDuty) "Doctor on duty" else "No doctor", if (r.doctorOnDuty) OkGreen else HighAmber)
                    }
                    val issues = r.medicines.filter { it.value != StockLevel.IN_STOCK }
                    Spacer(Modifier.height(8.dp))
                    if (issues.isEmpty()) {
                        Text("All tracked medicines in stock", style = MaterialTheme.typography.bodySmall, color = OkGreen)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            issues.forEach { (m, lvl) -> Pill("$m: ${lvl.label}", stockColor(lvl)) }
                        }
                    }
                    if (r.note.isNotBlank()) {
                        Text(r.note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}

// ---------------- Dispatch board ----------------

@Composable
fun DispatchBoardScreen(app: SwasthyaApp, profile: Profile, modifier: Modifier, open: (String) -> Unit) {
    val referrals by app.repo.referrals.collectAsState()
    var showAll by remember { mutableStateOf(false) }
    val list = referrals.filter { showAll || (it.needsDistrict && it.isOpen) }
        .sortedWith(compareBy({ it.env.priority.ordinal }, { -it.env.createdAt }))

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Dispatch board", style = MaterialTheme.typography.headlineSmall)
            Text("Transport requests and escalations seen by this phone.", style = MaterialTheme.typography.bodySmall, color = Muted)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showAll, onClick = { showAll = false }, label = { Text("Needs transport / escalated") })
                FilterChip(selected = showAll, onClick = { showAll = true }, label = { Text("All referrals") })
            }
        }
        if (list.isEmpty()) {
            item { EmptyState("Nothing to dispatch", "Referrals that need transport, or that a facility escalates, show up here.") }
        }
        items(list, key = { it.env.id }) { v ->
            ReferralCard(
                v, profile.nodeId,
                subtitle = "To ${Facilities.name(v.env.dest)}" + (v.referral?.location?.ifBlank { null }?.let { " · pickup: $it" } ?: ""),
            ) { open(v.env.id) }
        }
    }
}

// ---------------- Network ----------------

@Composable
fun NetworkScreen(app: SwasthyaApp, profile: Profile, modifier: Modifier, startMesh: () -> Unit) {
    val ctx = LocalContext.current
    val mesh by app.mesh.state.collectAsState()
    val messages by app.repo.messages.collectAsState()
    val now = System.currentTimeMillis()
    val carrying = messages.count { it.env.origin != profile.nodeId && it.env.dest != profile.nodeId && it.env.expiresAt > now }
    val ownQueued = messages.count { it.env.origin == profile.nodeId && it.relayCount == 0 && it.env.type == MsgType.REFERRAL }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Offline network", style = MaterialTheme.typography.headlineSmall)
            Text(
                "This phone stores messages and passes them to any SwasthyaLink phone in Bluetooth / Wi-Fi Direct range. " +
                    "No internet or mobile signal is used.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(if (mesh.running) OkGreen else HighAmber, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(if (mesh.running) "Mesh running" else "Mesh stopped", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (mesh.running) {
                        OutlinedButton(onClick = { MeshService.stop(ctx) }) { Text("Stop") }
                    } else {
                        Button(onClick = startMesh) { Text("Start") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                KeyValue("This node", profile.nodeId)
                KeyValue("In reach", "${mesh.connectedCount} device(s)")
                KeyValue("Own queued", "$ownQueued referral(s) not yet handed on", if (ownQueued > 0) HighAmber else MaterialTheme.colorScheme.onSurface)
                KeyValue("Carrying", "$carrying message(s) for others")
                KeyValue("Last sync", mesh.lastSync?.let { fmtTime(it) } ?: "—")
                mesh.error?.let {
                    Text(it, color = UrgentRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    Text(
                        "Check that Bluetooth and Wi-Fi are switched on (they don't need to be connected to anything), and Location on older Android versions.",
                        style = MaterialTheme.typography.bodySmall, color = Muted,
                    )
                }
                if (mesh.running && mesh.connectedCount > 0) {
                    TextButton(onClick = { app.mesh.syncAll() }) { Text("Sync now") }
                }
            }
        }
        item { SectionLabel("Devices") }
        if (mesh.peers.isEmpty()) {
            item {
                Text(
                    if (mesh.running) "Searching… bring another phone running SwasthyaLink within ~30 m." else "Start the mesh to find nearby devices.",
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
            }
        }
        items(mesh.peers, key = { it.endpointId }) { p ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                        Text("${p.nodeId} · ${p.role.lowercase().replaceFirstChar { it.uppercase() }}", style = MonoLabel, color = Muted)
                    }
                    Pill(if (p.connected) "Linked" else "Connecting", if (p.connected) OkGreen else HighAmber)
                }
            }
        }
        item {
            SectionLabel("Transports")
            Panel {
                KeyValue("Local", "Bluetooth / BLE / Wi-Fi Direct (active)", OkGreen)
                KeyValue("Long range", "LoRa relay gateway (planned, not in this build)", Muted)
                KeyValue("Optional sync", "Internet dashboard (not in this build)", Muted)
            }
        }
        item { SectionLabel("Activity") }
        items(mesh.log) { line ->
            Text(line, style = MonoLabel, color = Muted)
        }
    }
}

// ---------------- Settings ----------------

@Composable
fun SettingsScreen(app: SwasthyaApp, profile: Profile, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val audit by app.repo.audit.collectAsState()
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(profile.passphrase) }
    var confirmReset by remember { mutableStateOf(false) }
    var demoLoaded by remember { mutableStateOf(false) }

    Scaffold(topBar = { BackTopBar("Settings", onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Panel {
                    KeyValue("Name", profile.displayName)
                    KeyValue("Role", profile.role.label)
                    KeyValue("Node ID", profile.nodeId)
                }
            }
            item {
                SectionLabel("District key")
                Panel {
                    OutlinedTextField(value = key, onValueChange = { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Patient details are encrypted (AES-GCM) with this key. Phones with a different key can still relay messages but cannot read them.",
                        style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 6.dp),
                    )
                    TextButton(enabled = key.isNotBlank() && key != profile.passphrase, onClick = { app.repo.changePassphrase(key) }) { Text("Save key") }
                }
            }
            item {
                SectionLabel("Demo")
                Panel {
                    Text("Load an illustrative scenario (referrals R-0241 to R-0252 and facility status) so the screens can be shown without a field setup.", style = MaterialTheme.typography.bodySmall, color = Muted)
                    TextButton(enabled = !demoLoaded, onClick = { demoLoaded = true; scope.launch { app.repo.loadDemoData() } }) {
                        Text(if (demoLoaded) "Demo data loaded" else "Load demo data")
                    }
                }
            }
            item {
                SectionLabel("Reset")
                Panel {
                    Text("Erase every message, the audit log and this profile from this phone.", style = MaterialTheme.typography.bodySmall, color = Muted)
                    TextButton(onClick = { confirmReset = true }, colors = ButtonDefaults.textButtonColors(contentColor = UrgentRed)) { Text("Reset this phone") }
                }
            }
            item { SectionLabel("Audit log (this phone)") }
            if (audit.isEmpty()) item { Text("No entries yet.", style = MaterialTheme.typography.bodySmall, color = Muted) }
            items(audit) { a ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row {
                        Text(fmtTime(a.at), style = MonoLabel, color = Muted, modifier = Modifier.width(96.dp))
                        Text(a.action, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (a.detail.isNotBlank()) Text(a.detail, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(start = 96.dp))
                }
                HorizontalDivider()
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset this phone?") },
            text = { Text("Queued messages that have not been relayed yet will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    MeshService.stop(ctx)
                    scope.launch { app.repo.resetAll() }
                }, colors = ButtonDefaults.textButtonColors(contentColor = UrgentRed)) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}
