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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.swasthyalink.rural.SwasthyaApp
import org.swasthyalink.rural.data.AGE_BANDS
import org.swasthyalink.rural.data.DeliveryState
import org.swasthyalink.rural.data.Facilities
import org.swasthyalink.rural.data.Priority
import org.swasthyalink.rural.data.Profile
import org.swasthyalink.rural.data.Referral
import org.swasthyalink.rural.data.SYMPTOMS
import org.swasthyalink.rural.data.StockLevel
import org.swasthyalink.rural.ui.theme.Muted
import org.swasthyalink.rural.ui.theme.UrgentRed
import org.swasthyalink.rural.ui.theme.priorityColor

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ComposeReferralScreen(app: SwasthyaApp, profile: Profile, modifier: Modifier, onSaved: (String) -> Unit) {
    val resources by app.repo.resources.collectAsState()
    val scope = rememberCoroutineScope()

    var patientRef by rememberSaveable { mutableStateOf("") }
    var age by rememberSaveable { mutableStateOf("") }
    var sex by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    val symptoms = remember { mutableStateListOf<String>() }
    var location by rememberSaveable { mutableStateOf("") }
    var transport by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf(Priority.HIGH) }
    var dest by rememberSaveable { mutableStateOf(Facilities.all.first().id) }
    var saving by remember { mutableStateOf(false) }

    val effectiveReason = reason.trim().ifEmpty { symptoms.joinToString(" + ") }
    val valid = patientRef.isNotBlank() && effectiveReason.isNotBlank()

    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("New referral", style = MaterialTheme.typography.headlineSmall)
        Text("Saved on this phone first. No signal needed.", style = MaterialTheme.typography.bodySmall, color = Muted)

        SectionLabel("Patient reference", Modifier.padding(top = 12.dp))
        OutlinedTextField(
            value = patientRef,
            onValueChange = { patientRef = it.take(30) },
            placeholder = { Text("Household ID / initials") },
            supportingText = { Text("Data minimisation: avoid full names and phone numbers.") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        SectionLabel("Age band")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AGE_BANDS.forEach { a -> FilterChip(selected = age == a, onClick = { age = if (age == a) "" else a }, label = { Text(a) }) }
        }
        SectionLabel("Sex")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("F", "M", "Other").forEach { s -> FilterChip(selected = sex == s, onClick = { sex = if (sex == s) "" else s }, label = { Text(s) }) }
        }

        SectionLabel("Danger signs")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SYMPTOMS.forEach { s ->
                val on = s in symptoms
                FilterChip(
                    selected = on,
                    onClick = { if (on) symptoms.remove(s) else symptoms.add(s) },
                    label = { Text(s) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = UrgentRed.copy(alpha = 0.12f), selectedLabelColor = UrgentRed),
                )
            }
        }

        SectionLabel("Reason for referral", Modifier.padding(top = 6.dp))
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = it.take(120) },
            placeholder = { Text(if (symptoms.isEmpty()) "e.g. High fever + breathing difficulty" else symptoms.joinToString(" + ")) },
            modifier = Modifier.fillMaxWidth(),
        )

        SectionLabel("Priority")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Priority.values().forEachIndexed { i, p ->
                SegmentedButton(
                    selected = priority == p,
                    onClick = { priority = p },
                    shape = SegmentedButtonDefaults.itemShape(i, Priority.values().size),
                    colors = SegmentedButtonDefaults.colors(activeContainerColor = priorityColor(p).copy(alpha = 0.14f), activeContentColor = priorityColor(p)),
                ) { Text(p.label) }
            }
        }

        SectionLabel("Destination", Modifier.padding(top = 6.dp))
        Facilities.all.forEach { f ->
            val r = resources[f.id]
            val shortages = r?.medicines?.count { it.value == StockLevel.OUT } ?: 0
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(selected = dest == f.id, onClick = { dest = f.id }, label = { Text(f.name) })
                Spacer(Modifier.padding(4.dp))
                Text(
                    if (r == null) "no status received" else
                        "${r.bedsFree} beds free" + (if (r.ambulanceAvailable) " · ambulance" else "") +
                            (if (shortages > 0) " · $shortages out of stock" else "") + " · ${ago(r.updatedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }

        SectionLabel("Village / location", Modifier.padding(top = 6.dp))
        OutlinedTextField(value = location, onValueChange = { location = it.take(60) }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Needs transport", style = MaterialTheme.typography.titleSmall)
                Text("Alerts ambulance / district coordinators", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Switch(checked = transport, onCheckedChange = { transport = it })
        }

        SectionLabel("Notes (optional)", Modifier.padding(top = 6.dp))
        OutlinedTextField(value = notes, onValueChange = { notes = it.take(200) }, modifier = Modifier.fillMaxWidth(), minLines = 2)

        Spacer(Modifier.height(16.dp))
        Button(
            enabled = valid && !saving,
            onClick = {
                saving = true
                scope.launch {
                    val env = app.repo.createReferral(
                        dest, priority,
                        Referral(patientRef.trim(), age, sex, effectiveReason, symptoms.toList(), location.trim(), transport, notes.trim()),
                    )
                    patientRef = ""; age = ""; sex = ""; reason = ""; symptoms.clear(); location = ""; transport = false; notes = ""
                    priority = Priority.HIGH
                    saving = false
                    onSaved(env.id)
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("SAVE TO OUTBOX") }
        if (!valid) {
            Text("Add a patient reference and a reason or danger sign.", style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun OutboxScreen(app: SwasthyaApp, profile: Profile, modifier: Modifier, open: (String) -> Unit) {
    val referrals by app.repo.referrals.collectAsState()
    val mine = referrals.filter { it.env.origin == profile.nodeId }.sortedByDescending { it.env.createdAt }
    val pending = mine.count { it.deliveryState(profile.nodeId).ordinal < DeliveryState.DELIVERED.ordinal }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Outbox", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (pending == 0) "Everything you sent has reached its facility." else "$pending not yet delivered: queued is not sent, relayed is not delivered.",
                style = MaterialTheme.typography.bodySmall,
                color = if (pending == 0) Muted else Color(0xFFB54708),
            )
        }
        if (mine.isEmpty()) {
            item { EmptyState("No referrals yet", "Referrals you create appear here with their delivery status.") }
        }
        items(mine, key = { it.env.id }) { v ->
            ReferralCard(v, profile.nodeId, subtitle = "To ${Facilities.name(v.env.dest)}" + (v.referral?.patientRef?.let { " · $it" } ?: "")) { open(v.env.id) }
        }
    }
}
