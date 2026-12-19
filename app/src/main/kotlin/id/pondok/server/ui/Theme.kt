package id.pondok.server.ui

import id.pondok.server.tr
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * HostBox light palette: warm paper, soft ink, pastel fills.
 * Pure white and pure black are avoided on purpose so long sessions stay easy on the eyes;
 * the bright lime from the app icon is kept for buttons and small accents only.
 */
object Hb {
    val Paper = Color(0xFFF6F4EE)      // app background
    val Card = Color(0xFFFFFDF8)       // cards and panels
    val Ink = Color(0xFF1E2124)        // text, borders, hard shadows
    val Muted = Color(0xFF5A6068)      // secondary text
    val Line = Color(0xFFD9D5C8)       // thin dividers
    val Lime = Color(0xFFB8F04A)       // primary buttons, selected tab
    val LimeSoft = Color(0xFFE4F9BE)   // large highlighted areas
    val Coral = Color(0xFFFF8A5C)      // accent from the icon's orange
    val CoralSoft = Color(0xFFFFE1D3)
    val Mint = Color(0xFFCDEFD9)
    val Sky = Color(0xFFCFE6FF)
    val Butter = Color(0xFFFFF1B8)
    val Lilac = Color(0xFFE5DBFF)
    val Green = Color(0xFF1F9D55)
    val Red = Color(0xFFD64545)
    val Amber = Color(0xFFE0A100)
    // Kept for existing call sites.
    val White = Card
}

private val Light = lightColorScheme(
    primary = Color(0xFF3F6B00), onPrimary = Color.White,
    primaryContainer = Hb.Lime, onPrimaryContainer = Hb.Ink,
    secondary = Color(0xFF4F5B3A), secondaryContainer = Hb.LimeSoft, onSecondaryContainer = Hb.Ink,
    tertiary = Color(0xFFB4501F), tertiaryContainer = Hb.CoralSoft,
    background = Hb.Paper, onBackground = Hb.Ink,
    surface = Hb.Paper, onSurface = Hb.Ink,
    surfaceVariant = Color(0xFFEDEAE0), onSurfaceVariant = Hb.Muted,
    surfaceContainerLowest = Hb.Card, surfaceContainerLow = Color(0xFFFAF8F2),
    surfaceContainer = Color(0xFFF1EEE6), surfaceContainerHigh = Color(0xFFFBF9F3),
    surfaceContainerHighest = Hb.Card,
    outline = Hb.Ink, outlineVariant = Hb.Line, error = Color(0xFFC03A3A),
)

/** Always light: the app is designed around one comfortable bright theme. */
@Composable
fun PondokTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = Light,
    shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(14.dp)),
    content = content,
)

@Composable
fun shadowTone(): Color = Hb.Ink

/** Filled box with a hard border and an offset shadow. The shadow needs [offset] of free space right and below. */
fun Modifier.brutal(fill: Color, border: Color, shadow: Color, radius: Dp = 14.dp, stroke: Dp = 2.dp, offset: Dp = 4.dp): Modifier = this
    .padding(end = offset, bottom = offset)
    .drawBehind {
        drawRoundRect(shadow, topLeft = Offset(offset.toPx(), offset.toPx()), size = size, cornerRadius = CornerRadius(radius.toPx()))
    }
    .clip(RoundedCornerShape(radius))
    .background(fill)
    .border(stroke, border, RoundedCornerShape(radius))

/**
 * Clickable neobrutal box that "presses down" into its shadow when touched,
 * instead of a ripple flash.
 */
@Composable
fun Modifier.pressable(
    fill: Color, radius: Dp = 14.dp, offset: Dp = 4.dp, enabled: Boolean = true,
    border: Color = Hb.Ink, shadow: Color = Hb.Ink, onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shift by animateDpAsState(if (pressed && enabled) offset * 0.75f else 0.dp, tween(90, easing = FastOutSlowInEasing), label = "press")
    return this
        .padding(end = offset, bottom = offset)
        .drawBehind {
            drawRoundRect(shadow, topLeft = Offset(offset.toPx(), offset.toPx()), size = size, cornerRadius = CornerRadius(radius.toPx()))
        }
        .offset(shift, shift)
        .clip(RoundedCornerShape(radius))
        .background(fill)
        .border(2.dp, border, RoundedCornerShape(radius))
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun Heading(title: String, subtitle: String, art: Int? = null) = Row(
    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 28.sp, fontWeight = FontWeight.Black, lineHeight = 32.sp)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 20.sp)
    }
    if (art != null) Image(painterResource(art), null, Modifier.size(76.dp))
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth()
        .brutal(Hb.Card, Hb.Ink, Hb.Ink)
        .animateContentSize(tween(220, easing = FastOutSlowInEasing))
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
)

/** A numbered step; the number turns into a check mark once it is done. */
@Composable
fun Step(number: Int, title: String, done: Boolean, active: Boolean, content: @Composable ColumnScope.() -> Unit) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val lit = done || active
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                .background(if (done) Hb.Mint else if (active) Hb.Lime else MaterialTheme.colorScheme.surfaceVariant)
                .border(2.dp, Hb.Ink, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(if (done) "✓" else "$number", color = if (lit) Hb.Ink else Hb.Muted, fontWeight = FontWeight.Black) }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = if (lit) Hb.Ink else Hb.Muted)
    }
    if (active) content()
}

@Composable
fun BigButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .pressable(
                if (enabled) Hb.Lime else MaterialTheme.colorScheme.surfaceVariant,
                enabled = enabled, border = if (enabled) Hb.Ink else Hb.Line, shadow = if (enabled) Hb.Ink else Hb.Line,
                onClick = onClick,
            )
            .height(54.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Black, color = if (enabled) Hb.Ink else Hb.Muted)
    }
}

fun friendlyStatus(status: String) = when (status) {
    "RUNNING" -> tr("Aktif", "Running")
    "STARTING" -> tr("Sedang dijalankan", "Starting")
    "STOPPING" -> tr("Sedang dihentikan", "Stopping")
    "BACKOFF" -> tr("Terjadi masalah, mencoba ulang", "Error, retrying")
    "FAILED" -> tr("Gagal dijalankan", "Failed to start")
    "SLEEPING" -> tr("Jeda sesuai jadwal", "Paused on schedule")
    else -> tr("Nonaktif", "Stopped")
}
