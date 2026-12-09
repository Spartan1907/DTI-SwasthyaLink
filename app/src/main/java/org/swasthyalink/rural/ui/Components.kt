package org.swasthyalink.rural.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.swasthyalink.rural.data.DeliveryState
import org.swasthyalink.rural.data.Facilities
import org.swasthyalink.rural.data.Priority
import org.swasthyalink.rural.data.ReferralView
import org.swasthyalink.rural.mesh.MeshManager
import org.swasthyalink.rural.ui.theme.Line
import org.swasthyalink.rural.ui.theme.MonoLabel
import org.swasthyalink.rural.ui.theme.Muted
import org.swasthyalink.rural.ui.theme.OkGreen
import org.swasthyalink.rural.ui.theme.HighAmber
import org.swasthyalink.rural.ui.theme.deliveryColor
import org.swasthyalink.rural.ui.theme.priorityColor
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val hm = SimpleDateFormat("HH:mm", Locale.getDefault())
private val dhm = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())

fun fmtTime(t: Long): String {
    val c = Calendar.getInstance()
    val today = c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR)
    c.timeInMillis = t
    return if ((c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR)) == today) hm.format(Date(t)) else dhm.format(Date(t))
}

fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 48 * 60 -> "${m / 60} h ago"
        else -> "${m / 1440} d ago"
    }
}

@Composable
fun Pill(text: String, color: Color, filled: Boolean = false, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(if (filled) color else color.copy(alpha = 0.10f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text.uppercase(),
            color = if (filled) Color.White else color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun PriorityPill(p: Priority) = Pill(p.label, priorityColor(p), filled = p == Priority.URGENT)

@Composable
fun DeliveryPill(s: DeliveryState) = Pill(s.label, deliveryColor(s))

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = Muted,
        modifier = modifier.padding(top = 8.dp, bottom = 6.dp),
    )
}

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, Line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}

@Composable
fun KeyValue(key: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(key.uppercase(), style = MonoLabel, color = Muted, modifier = Modifier.width(118.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor, fontWeight = FontWeight.Medium)
    }
}

/** Strip across the top: makes it obvious the app is working offline and how many devices are in reach. */
@Composable
fun MeshBanner(state: MeshManager.State, onClick: () -> Unit) {
    val (text, color) = when {
        !state.running -> "MESH OFF · messages stay queued on this phone" to HighAmber
        state.connectedCount == 0 -> "OFFLINE MESH · searching for nearby devices" to HighAmber
        else -> "OFFLINE MESH · ${state.connectedCount} device(s) in reach" to OkGreen
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MonoLabel, color = color, fontWeight = FontWeight.Bold)
    }
}

/** Saved → Pending → Relayed → Delivered → Acknowledged. */
@Composable
fun DeliveryStepper(current: DeliveryState, modifier: Modifier = Modifier) {
    val states = DeliveryState.values()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        states.forEachIndexed { i, s ->
            val reached = s.ordinal <= current.ordinal
            val c = if (reached) deliveryColor(current) else Line
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(2.dp).background(if (i == 0) Color.Transparent else c))
                    Box(Modifier.size(if (s == current) 14.dp else 10.dp).background(c, CircleShape))
                    Box(Modifier.weight(1f).height(2.dp).background(if (i == states.lastIndex) Color.Transparent else if (s.ordinal < current.ordinal) c else Line))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    s.label.replace(" locally", ""),
                    fontSize = 10.sp,
                    color = if (reached) MaterialTheme.colorScheme.onSurface else Muted,
                    fontWeight = if (s == current) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun ReferralCard(view: ReferralView, myNode: String, subtitle: String? = null, onClick: () -> Unit) {
    val state = view.deliveryState(myNode)
    Panel(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PriorityPill(view.env.priority)
            Spacer(Modifier.width(8.dp))
            Text(view.env.caseId ?: "—", style = MonoLabel, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(fmtTime(view.env.createdAt), style = MonoLabel, color = Muted)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            view.referral?.reason ?: "Encrypted — this phone does not hold the district key",
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            subtitle ?: "To ${Facilities.name(view.env.dest)} · from ${view.env.originName}",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DeliveryPill(state)
            view.latestAction?.let { Pill(it.label, MaterialTheme.colorScheme.secondary) }
            view.assignee?.let { Pill(it, Muted) }
            view.latestDispatch?.let { Pill(it.label, Color(0xFF6941C6)) }
        }
    }
}

@Composable
fun EmptyState(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Muted, textAlign = TextAlign.Center)
    }
}
