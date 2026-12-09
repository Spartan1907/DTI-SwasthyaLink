package org.swasthyalink.rural.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.swasthyalink.rural.data.Facilities
import org.swasthyalink.rural.data.PayloadCipher
import org.swasthyalink.rural.data.Profile
import org.swasthyalink.rural.data.Repository
import org.swasthyalink.rural.data.Role
import org.swasthyalink.rural.ui.theme.Line
import org.swasthyalink.rural.ui.theme.Muted
import org.swasthyalink.rural.ui.theme.Teal

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(repo: Repository) {
    var name by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf(Role.ASHA) }
    var facility by rememberSaveable { mutableStateOf(Facilities.all.first().id) }
    var pass by rememberSaveable { mutableStateOf(PayloadCipher.DEFAULT_PASSPHRASE) }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text("GROUP 11 · DTI PILOT", style = MaterialTheme.typography.labelSmall, color = Teal)
        Spacer(Modifier.height(6.dp))
        Text("SwasthyaLink", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Healthcare messages that keep moving when the network doesn't. Referrals are saved on this phone first, " +
                "then carried device-to-device over Bluetooth and Wi-Fi Direct until they reach the facility.",
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
        )

        SectionLabel("Your name", Modifier.padding(top = 18.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(30) },
            placeholder = { Text("e.g. Sunita Devi / CHC North desk") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        SectionLabel("Your role", Modifier.padding(top = 14.dp))
        Role.values().forEach { r ->
            val shape = RoundedCornerShape(12.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .border(1.dp, if (r == role) Teal else Line, shape)
                    .clickable { role = r }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = r == role, onClick = { role = r })
                Column(Modifier.padding(end = 8.dp)) {
                    Text(r.label, style = MaterialTheme.typography.titleSmall)
                    Text(r.blurb, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }

        if (role == Role.FACILITY) {
            SectionLabel("Which facility is this phone at?", Modifier.padding(top = 14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Facilities.all.forEach { f ->
                    FilterChip(selected = facility == f.id, onClick = { facility = f.id }, label = { Text(f.name) })
                }
            }
        }

        SectionLabel("District key", Modifier.padding(top = 14.dp))
        OutlinedTextField(
            value = pass,
            onValueChange = { pass = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            supportingText = { Text("Encrypts patient details. Every phone in the pilot must use the same key.") },
        )

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                val p = Profile(
                    nodeId = repo.newNodeId(role, facility),
                    displayName = name.trim().ifEmpty { if (role == Role.FACILITY) Facilities.name(facility) else role.label },
                    role = role,
                    passphrase = pass.ifBlank { PayloadCipher.DEFAULT_PASSPHRASE },
                )
                repo.saveProfile(p)
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("CONTINUE") }

        Spacer(Modifier.height(12.dp))
        Row {
            Spacer(Modifier.width(2.dp))
            Text(
                "Pilot prototype for a design-thinking project. It transmits information; it does not diagnose, " +
                    "allocate clinical resources or guarantee availability.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
    }
}
