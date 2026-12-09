package org.swasthyalink.rural.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.swasthyalink.rural.data.DeliveryState
import org.swasthyalink.rural.data.Priority
import org.swasthyalink.rural.data.StockLevel

val Teal = Color(0xFF0F766E)
val TealDark = Color(0xFF115E59)
val TealSoft = Color(0xFFDDF1EE)
val Ink = Color(0xFF1C2421)
val Muted = Color(0xFF5E6B66)
val Paper = Color(0xFFF7F8F6)
val Line = Color(0xFFDCE2DF)

val UrgentRed = Color(0xFFB42318)
val HighAmber = Color(0xFFB54708)
val RoutineSlate = Color(0xFF475467)
val OkGreen = Color(0xFF067647)

fun priorityColor(p: Priority) = when (p) {
    Priority.URGENT -> UrgentRed
    Priority.HIGH -> HighAmber
    Priority.ROUTINE -> RoutineSlate
}

fun deliveryColor(s: DeliveryState) = when (s) {
    DeliveryState.SAVED, DeliveryState.PENDING -> HighAmber
    DeliveryState.RELAYED -> Color(0xFF1D4ED8)
    DeliveryState.DELIVERED -> Teal
    DeliveryState.ACKNOWLEDGED -> OkGreen
}

fun stockColor(s: StockLevel) = when (s) {
    StockLevel.IN_STOCK -> OkGreen
    StockLevel.LOW -> HighAmber
    StockLevel.OUT -> UrgentRed
}

private val Colors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = TealSoft,
    onPrimaryContainer = TealDark,
    secondary = TealDark,
    background = Paper,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEFF2F0),
    onSurfaceVariant = Muted,
    outline = Line,
    outlineVariant = Line,
    error = UrgentRed,
    surfaceContainer = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color(0xFFF1F4F2),
)

private val Base = Typography()
private val Type = Typography(
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = Base.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
)

val MonoLabel = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, letterSpacing = 0.3.sp)

@Composable
fun SwasthyaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)
}
