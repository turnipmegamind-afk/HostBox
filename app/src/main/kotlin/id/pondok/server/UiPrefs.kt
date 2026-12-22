package id.pondok.server

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** App theme choice. SYSTEM follows the phone's dark mode setting. */
enum class AppTheme { SYSTEM, LIGHT, DARK }

/**
 * Display preferences: app theme, terminal color preset, and terminal font size.
 * Stored in plain SharedPreferences (like [Lang]) so they are ready on the first frame.
 * The values are Compose state, so every screen updates the moment they change.
 */
object UiPrefs {
    private const val PREFS = "ui"

    var theme by mutableStateOf(AppTheme.SYSTEM)
        private set
    /** Name of a [id.pondok.server.ui.TerminalPreset], or "auto" to follow the app theme. */
    var terminalPreset by mutableStateOf("auto")
        private set
    var terminalFontSize by mutableIntStateOf(12)
        private set
    /** Worker shown with a quick start/stop switch on the home screen; 0 means none. */
    var defaultWorkerId by mutableLongStateOf(0L)
        private set
    /** Imported script used as the WhatsApp / Telegram bot; 0 means the built-in bot. */
    var waProfileId by mutableLongStateOf(0L)
        private set
    var tgProfileId by mutableLongStateOf(0L)
        private set
    /** Whether the phone itself is in dark mode; refreshed by MainActivity. */
    var systemDark by mutableStateOf(false)

    val isDark: Boolean
        get() = when (theme) {
            AppTheme.LIGHT -> false
            AppTheme.DARK -> true
            AppTheme.SYSTEM -> systemDark
        }

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        theme = runCatching { AppTheme.valueOf(prefs.getString("theme", null) ?: "SYSTEM") }.getOrDefault(AppTheme.SYSTEM)
        terminalPreset = prefs.getString("terminal_preset", "auto") ?: "auto"
        terminalFontSize = prefs.getInt("terminal_font_size", 12).coerceIn(MIN_FONT, MAX_FONT)
        defaultWorkerId = prefs.getLong("default_worker", 0L)
        waProfileId = prefs.getLong("bot_profile_wa", 0L)
        tgProfileId = prefs.getLong("bot_profile_tg", 0L)
        updateSystemDark(context)
    }

    fun updateSystemDark(context: Context) {
        systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    fun setTheme(context: Context, value: AppTheme) {
        theme = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("theme", value.name).apply()
    }

    fun setTerminalPreset(context: Context, value: String) {
        terminalPreset = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("terminal_preset", value).apply()
    }

    fun setTerminalFontSize(context: Context, value: Int) {
        terminalFontSize = value.coerceIn(MIN_FONT, MAX_FONT)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("terminal_font_size", terminalFontSize).apply()
    }

    fun setDefaultWorker(context: Context, workerId: Long) {
        defaultWorkerId = workerId
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("default_worker", workerId).apply()
    }

    /** [whatsapp] picks which preference to update; 0 selects the built-in bot. */
    fun setBotProfile(context: Context, whatsapp: Boolean, workerId: Long) {
        if (whatsapp) waProfileId = workerId else tgProfileId = workerId
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(if (whatsapp) "bot_profile_wa" else "bot_profile_tg", workerId).apply()
    }

    const val MIN_FONT = 8
    const val MAX_FONT = 24
}
