package org.swasthyalink.rural.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.swasthyalink.rural.SwasthyaApp
import org.swasthyalink.rural.data.Facilities
import org.swasthyalink.rural.data.Profile
import org.swasthyalink.rural.data.ResourceStatus
import org.swasthyalink.rural.data.StockLevel
import org.swasthyalink.rural.data.TRACKED_MEDICINES
import org.swasthyalink.rural.ui.theme.Muted
import org.swasthyalink.rural.ui.theme.stockColor

/** "Incoming requests" for a facility: referrals addressed to this facility, most urgent first. */
@Composable
fun RequestsScreen(app: SwasthyaApp, profile: Profile, modifier: Modifier, open: (String) -> Unit) {
    val referrals by app.repo.referrals.collectAsState()
    var showAll by remember { mutableStateOf(false) }
    val mine = referrals.filter { it.env.dest == profile.nodeId }
    val list = mine.filter { showAll || it.ack == null || it.latestAction == null }
        .sortedWith(compareBy({ it.env.priority.ordinal }, { -it.env.createdAt }))
    val unacked = mine.count { it.ack == null }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Incoming requests", style = MaterialTheme.typography.headlineSmall)
            Text(
                "${Facilities.name(profile.nodeId)} · $unacked waiting for acknowledgement",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showAll, onClick = { showAll = false }, label = { Text("Needs action") })
                FilterChip(selected = showAll, onClick = { showAll = true }, label = { Text("All (${mine.size})") })
            }
        }
        if (list.isEmpty()) {
            item {
                EmptyState(
                    if (showAll) "No referrals received yet" else "Nothing waiting",
                    "Referrals addressed to ${Facilities.name(profile.nodeId)} arrive here as soon as any device carrying them comes in range.",
                )
            }
        }
        items(list, key = { it.env.id }) { v ->
            val r = v.referral
            ReferralCard(
                v, profile.nodeId,
                subtitle = listOfNotNull(
                    "From ${v.env.originName}",
                    r?.let { listOf(it.ageBand, it.sex).filter { s -> s.isNotBlank() }.joinToString(" ").ifBlank { null } },
                    r?.location?.ifBlank { null },
                    if (v.ack == null) "not acknowledged" else null,
                ).joinToString(" · "),
            ) { open(v.env.id) }
        }
    }
}

/** Medicine stock and capacity, broadcast across the district as a small status message. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResourcesEditorScreen(app: SwasthyaApp, profile: Profile, modifier: Modifier, notify: (String) -> Unit) {
    val resources by app.repo.resources.collectAsState()
    val current = resources[profile.nodeId]
    val scope = rememberCoroutineScope()

    var bedsFree by remember { mutableIntStateOf(0) }
    var bedsTotal by remember { mutableIntStateOf(10) }
    var ambulance by remember { mutableStateOf(false) }
    var doctor by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }
    val meds = remember { mutableStateMapOf<String, StockLevel>().apply { TRACKED_MEDICINES.forEach { put(it, StockLevel.IN_STOCK) } } }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(current) {
        if (!loaded && current != null) {
            bedsFree = current.bedsFree; bedsTotal = current.bedsTotal
            ambulance = current.ambulanceAvailable; doctor = current.doctorOnDuty; note = current.note
            current.medicines.forEach { (k, v) -> meds[k] = v }
            loaded = true
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Stock & capacity", style = MaterialTheme.typography.headlineSmall)
        Text(
            if (current == null) "Not yet published from this facility." else "Last published ${ago(current.updatedAt)} by ${current.updatedBy}",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )

        SectionLabel("Beds", Modifier.padding(top = 12.dp))
        Panel {
            Stepper("Free beds", bedsFree, 0..bedsTotal) { bedsFree = it }
            Stepper("Total beds", bedsTotal, 1..500) { bedsTotal = it; if (bedsFree > it) bedsFree = it }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Ambulance available", Modifier.weight(1f))
                Switch(checked = ambulance, onCheckedChange = { ambulance = it })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Doctor on duty", Modifier.weight(1f))
                Switch(checked = doctor, onCheckedChange = { doctor = it })
            }
        }

        SectionLabel("Medicines", Modifier.padding(top = 12.dp))
        Panel {
            TRACKED_MEDICINES.forEachIndexed { i, m ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                Text(m, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StockLevel.values().forEach { lvl ->
                        FilterChip(
                            selected = meds[m] == lvl,
                            onClick = { meds[m] = lvl },
                            label = { Text(lvl.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = stockColor(lvl).copy(alpha = 0.14f),
                                selectedLabelColor = stockColor(lvl),
                            ),
                        )
                    }
                }
            }
        }

        SectionLabel("Note", Modifier.padding(top = 12.dp))
        OutlinedTextField(
            value = note, onValueChange = { note = it.take(120) },
            placeholder = { Text("e.g. X-ray down until Monday") },
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                scope.launch {
                    app.repo.publishResources(
                        ResourceStatus(profile.nodeId, bedsFree, bedsTotal, ambulance, doctor, meds.toMap(), note.trim())
                    )
                    notify("Status saved and queued for broadcast")
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("BROADCAST STATUS") }
        Text(
            "Status messages expire after 24 hours so stale stock levels are not mistaken for current ones.",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
        )
    }
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(onClick = { onChange((value - 1).coerceIn(range)) }, contentPadding = PaddingValues(0.dp)) { Text("−") }
        Text("$value", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(52.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        OutlinedButton(onClick = { onChange((value + 1).coerceIn(range)) }, contentPadding = PaddingValues(0.dp)) { Text("+") }
    }
}
