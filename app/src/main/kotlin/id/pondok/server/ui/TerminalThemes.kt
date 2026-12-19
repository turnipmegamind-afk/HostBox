package id.pondok.server.ui

import id.pondok.server.UiPrefs
import id.pondok.server.tr
import java.util.Properties

/**
 * A ready-made terminal color set: background, text, cursor, and the 16 ANSI colors.
 * Choosing one in Settings changes every terminal at once.
 */
class TerminalPreset(
    val id: String,
    private val idName: String,
    private val enName: String,
    val background: Int,
    val foreground: Int,
    val cursor: Int,
    /** ANSI colors 0-15: black, red, green, yellow, blue, magenta, cyan, white, then the bright ones. */
    val ansi: IntArray,
) {
    val name: String get() = tr(idName, enName)

    fun toProperties() = Properties().apply {
        setProperty("background", hex(background))
        setProperty("foreground", hex(foreground))
        setProperty("cursor", hex(cursor))
        ansi.forEachIndexed { index, color -> setProperty("color$index", hex(color)) }
    }

    private fun hex(color: Int) = "#%06x".format(color and 0xFFFFFF)
}

private fun colors(vararg values: Long) = IntArray(values.size) { values[it].toInt() }

object TerminalPresets {
    val all = listOf(
        TerminalPreset(
            "hostbox_light", "HostBox Terang", "HostBox Light",
            0xFFF6F4EE.toInt(), 0xFF1E2124.toInt(), 0xFF3F6B00.toInt(),
            // Darker yellow and gray so every color stays readable on the light paper.
            colors(0xFF1E2124, 0xFFC03A3A, 0xFF2E7D32, 0xFF9A6A00, 0xFF2459B8, 0xFF8A3FA0, 0xFF117A8B, 0xFF5A6068,
                0xFF5A6068, 0xFFD64545, 0xFF3F6B00, 0xFFB07D00, 0xFF3A6FD8, 0xFFA552BE, 0xFF1592A6, 0xFF33383E),
        ),
        TerminalPreset(
            "hostbox_dark", "HostBox Gelap", "HostBox Dark",
            0xFF16181B.toInt(), 0xFFECE9E0.toInt(), 0xFFB8F04A.toInt(),
            colors(0xFF2A2E34, 0xFFE05252, 0xFF8FD14F, 0xFFE8B020, 0xFF6EA8FE, 0xFFC792EA, 0xFF5CCFE6, 0xFFD9D5C8,
                0xFF5A6068, 0xFFFF7A7A, 0xFFB8F04A, 0xFFFFD866, 0xFF9CC3FF, 0xFFDDB3FF, 0xFF89E3F5, 0xFFFFFDF8),
        ),
        TerminalPreset(
            "classic", "Klasik", "Classic",
            0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(),
            colors(0xFF000000, 0xFFCD0000, 0xFF00CD00, 0xFFCDCD00, 0xFF6495ED, 0xFFCD00CD, 0xFF00CDCD, 0xFFE5E5E5,
                0xFF7F7F7F, 0xFFFF0000, 0xFF00FF00, 0xFFFFFF00, 0xFF5C5CFF, 0xFFFF00FF, 0xFF00FFFF, 0xFFFFFFFF),
        ),
        TerminalPreset(
            "matrix", "Matrix", "Matrix",
            0xFF0B0F0B.toInt(), 0xFF39FF6A.toInt(), 0xFF39FF6A.toInt(),
            colors(0xFF0B0F0B, 0xFF4CAF50, 0xFF39FF6A, 0xFFA5FF7A, 0xFF2E7D32, 0xFF66BB6A, 0xFF81C784, 0xFFB9F6CA,
                0xFF1B5E20, 0xFF69F0AE, 0xFF76FF03, 0xFFCCFF90, 0xFF43A047, 0xFF9CCC65, 0xFFA5D6A7, 0xFFE8F5E9),
        ),
        TerminalPreset(
            "dracula", "Dracula", "Dracula",
            0xFF282A36.toInt(), 0xFFF8F8F2.toInt(), 0xFFF8F8F2.toInt(),
            colors(0xFF21222C, 0xFFFF5555, 0xFF50FA7B, 0xFFF1FA8C, 0xFFBD93F9, 0xFFFF79C6, 0xFF8BE9FD, 0xFFF8F8F2,
                0xFF6272A4, 0xFFFF6E6E, 0xFF69FF94, 0xFFFFFFA5, 0xFFD6ACFF, 0xFFFF92DF, 0xFFA4FFFF, 0xFFFFFFFF),
        ),
        TerminalPreset(
            "solarized_dark", "Solarized Gelap", "Solarized Dark",
            0xFF002B36.toInt(), 0xFF93A1A1.toInt(), 0xFF93A1A1.toInt(),
            colors(0xFF073642, 0xFFDC322F, 0xFF859900, 0xFFB58900, 0xFF268BD2, 0xFFD33682, 0xFF2AA198, 0xFFEEE8D5,
                0xFF002B36, 0xFFCB4B16, 0xFF586E75, 0xFF657B83, 0xFF839496, 0xFF6C71C4, 0xFF93A1A1, 0xFFFDF6E3),
        ),
        TerminalPreset(
            "solarized_light", "Solarized Terang", "Solarized Light",
            0xFFFDF6E3.toInt(), 0xFF586E75.toInt(), 0xFF586E75.toInt(),
            colors(0xFF073642, 0xFFDC322F, 0xFF859900, 0xFFB58900, 0xFF268BD2, 0xFFD33682, 0xFF2AA198, 0xFF93A1A1,
                0xFF586E75, 0xFFCB4B16, 0xFF586E75, 0xFF657B83, 0xFF839496, 0xFF6C71C4, 0xFF657B83, 0xFF002B36),
        ),
        TerminalPreset(
            "gruvbox", "Gruvbox", "Gruvbox",
            0xFF282828.toInt(), 0xFFEBDBB2.toInt(), 0xFFEBDBB2.toInt(),
            colors(0xFF282828, 0xFFCC241D, 0xFF98971A, 0xFFD79921, 0xFF458588, 0xFFB16286, 0xFF689D6A, 0xFFA89984,
                0xFF928374, 0xFFFB4934, 0xFFB8BB26, 0xFFFABD2F, 0xFF83A598, 0xFFD3869B, 0xFF8EC07C, 0xFFEBDBB2),
        ),
    )

    /** The preset in use: the saved one, or the HostBox set that matches the app theme for "auto". */
    val current: TerminalPreset
        get() = all.firstOrNull { it.id == UiPrefs.terminalPreset }
            ?: if (UiPrefs.isDark) all[1] else all[0]
}
