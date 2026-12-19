package id.pondok.server

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * App language (Indonesian or English). Stored in plain SharedPreferences so it can be read
 * synchronously at startup, including by the foreground service and its notification.
 * The flag is Compose state, so every screen updates the moment the user switches language.
 */
object Lang {
    private const val PREFS = "ui"
    private const val KEY = "language"

    var english by mutableStateOf(false)
        private set

    fun init(context: Context) {
        english = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "id") == "en"
        id.pondok.core.CoreText.english = english
    }

    fun set(context: Context, useEnglish: Boolean) {
        english = useEnglish
        id.pondok.core.CoreText.english = useEnglish
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, if (useEnglish) "en" else "id").apply()
    }
}

/** Returns the text for the current language: [id] in Indonesian, [en] in English. */
fun tr(id: String, en: String): String = if (Lang.english) en else id
