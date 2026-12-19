package id.pondok.server.ui

import id.pondok.server.tr
import id.pondok.server.UiPrefs
import android.app.Activity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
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
 * HostBox palette: warm paper, soft ink, pastel fills, in a light and a dark variant.
 * Pure white and pure black are avoided on purpose so long sessions stay easy on the eyes;
 * the bright lime from the app icon is kept for buttons and small accents only.
 * Values are read through [UiPrefs.isDark], which is Compose state, so switching the theme
 * recomposes every screen. Pastel "sticker" fills (Sky, Mint, ...) stay light in both themes
 * because the menu icons drawn on them use dark lines.
 */
object Hb {
    val dark: Boolean get() = UiPrefs.isDark
    private fun pick(light: Long, dark: Long) = Color(if (this.dark) dark else light)

    val Paper get() = pick(0xFFF6F4EE, 0xFF16181B)      // app background
    val Card get() = pick(0xFFFFFDF8, 0xFF22262B)       // cards and panels
    val Sunken get() = pick(0xFFF0EEE6, 0xFF1C1F23)     // recessed areas such as the log card
    val Ink get() = pick(0xFF1E2124, 0xFFECE9E0)        // text
    val Edge get() = pick(0xFF1E2124, 0xFF4A5059)       // hard borders
    val Shade get() = pick(0xFF1E2124, 0xFF000000)      // hard offset shadows
    val Muted get() = pick(0xFF5A6068, 0xFFA1A8B0)      // secondary text
    val Line get() = pick(0xFFD9D5C8, 0xFF343940)       // thin dividers
    val Link get() = pick(0xFF3F6B00, 0xFFB8F04A)
    val Lime = Color(0xFFB8F04A)                        // primary buttons, selected tab
    val OnLime = Color(0xFF1E2124)                      // text and icons drawn on Lime or pastels
    val LimeSoft = Color(0xFFE4F9BE)
    val Coral = Color(0xFFFF8A5C)                       // accent from the icon's orange
    val CoralSoft = Color(0xFFFFE1D3)
    val Mint = Color(0xFFCDEFD9)
    val Sky = Color(0xFFCFE6FF)
    val Butter = Color(0xFFFFF1B8)
    val Lilac = Color(0xFFE5DBFF)
    val HeroOn get() = pick(0xFFE4F9BE, 0xFF2C3A12)     // "server running" card
    val HeroOff get() = pick(0xFFFFF1B8, 0xFF3A3214)    // "server idle" card
    val Green get() = pick(0xFF1F9D55, 0xFF2BB566)
    val Red get() = pick(0xFFD64545, 0xFFE05252)
    val Amber get() = pick(0xFFE0A100, 0xFFE8B020)
    // Kept for existing call sites.
    val White get() = Card
}

private val Light = lightColorScheme(
    primary = Color(0xFF3F6B00), onPrimary = Color.White,
    primaryContainer = Color(0xFFB8F04A), onPrimaryContainer = Color(0xFF1E2124),
    secondary = Color(0xFF4F5B3A), secondaryContainer = Color(0xFFE4F9BE), onSecondaryContainer = Color(0xFF1E2124),
    tertiary = Color(0xFFB4501F), tertiaryContainer = Color(0xFFFFE1D3),
    background = Color(0xFFF6F4EE), onBackground = Color(0xFF1E2124),
    surface = Color(0xFFF6F4EE), onSurface = Color(0xFF1E2124),
    surfaceVariant = Color(0xFFEDEAE0), onSurfaceVariant = Color(0xFF5A6068),
    surfaceContainerLowest = Color(0xFFFFFDF8), surfaceContainerLow = Color(0xFFFAF8F2),
    surfaceContainer = Color(0xFFF1EEE6), surfaceContainerHigh = Color(0xFFFBF9F3),
    surfaceContainerHighest = Color(0xFFFFFDF8),
    outline = Color(0xFF1E2124), outlineVariant = Color(0xFFD9D5C8), error = Color(0xFFC03A3A),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB8F04A), onPrimary = Color(0xFF1E2124),
    primaryContainer = Color(0xFFB8F04A), onPrimaryContainer = Color(0xFF1E2124),
    secondary = Color(0xFFA9C77A), onSecondary = Color(0xFF1E2124),
    secondaryContainer = Color(0xFF2C3A12), onSecondaryContainer = Color(0xFFECE9E0),
    tertiary = Color(0xFFFF9E73), tertiaryContainer = Color(0xFF45291D), onTertiaryContainer = Color(0xFFECE9E0),
    background = Color(0xFF16181B), onBackground = Color(0xFFECE9E0),
    surface = Color(0xFF16181B), onSurface = Color(0xFFECE9E0),
    surfaceVariant = Color(0xFF2A2E34), onSurfaceVariant = Color(0xFFA1A8B0),
    surfaceContainerLowest = Color(0xFF22262B), surfaceContainerLow = Color(0xFF1C1F23),
    surfaceContainer = Color(0xFF202328), surfaceContainerHigh = Color(0xFF262A30),
    surfaceContainerHighest = Color(0xFF2C3036),
    outline = Color(0xFF4A5059), outlineVariant = Color(0xFF343940), error = Color(0xFFFF6B6B),
)

/** Light or dark, from Settings > Theme (or the phone's own setting when that is "Automatic"). */
@Composable
fun PondokTheme(content: @Composable () -> Unit) {
    val dark = Hb.dark
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val paper = (if (dark) 0xFF16181B else 0xFFF6F4EE).toInt()
        @Suppress("DEPRECATION")
        window.statusBarColor = paper
        @Suppress("DEPRECATION")
        window.navigationBarColor = paper
        window.decorView.setBackgroundColor(paper)
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(14.dp)),
        content = content,
    )
}

@Composable
fun shadowTone(): Color = Hb.Shade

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
    border: Color = Hb.Edge, shadow: Color = Hb.Shade, onClick: () -> Unit,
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
        .brutal(Hb.Card, Hb.Edge, Hb.Shade)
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
                .border(2.dp, Hb.Edge, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(if (done) "✓" else "$number", color = if (lit) Hb.OnLime else Hb.Muted, fontWeight = FontWeight.Black) }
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
                enabled = enabled, border = if (enabled) Hb.Edge else Hb.Line, shadow = if (enabled) Hb.Shade else Hb.Line,
                onClick = onClick,
            )
            .height(54.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Black, color = if (enabled) Hb.OnLime else Hb.Muted)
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
