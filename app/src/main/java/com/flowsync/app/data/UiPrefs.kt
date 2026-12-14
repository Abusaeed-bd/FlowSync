package com.flowsync.app.data

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import java.util.Locale

/**
 * Theme and language. Kept in plain preferences (nothing secret) so they can be read
 * before the activity is created.
 */
object UiPrefs {
    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"
    const val LANG_SYSTEM = "system"
    const val LANG_BN = "bn"
    const val LANG_EN = "en"

    private const val FILE = "flowsync_ui"
    private const val K_THEME = "theme"
    private const val K_LANG = "lang"

    /** Observed by the theme, so a change shows at once. */
    val theme = mutableStateOf(THEME_SYSTEM)

    fun load(context: Context) {
        theme.value = prefs(context).getString(K_THEME, THEME_SYSTEM) ?: THEME_SYSTEM
    }

    fun setTheme(context: Context, value: String) {
        prefs(context).edit { putString(K_THEME, value) }
        theme.value = value
    }

    fun language(context: Context): String = prefs(context).getString(K_LANG, LANG_SYSTEM) ?: LANG_SYSTEM

    fun setLanguage(context: Context, value: String) = prefs(context).edit { putString(K_LANG, value) }

    /** Wraps a context so its strings use the chosen language. */
    fun wrap(base: Context): Context {
        val lang = language(base)
        if (lang == LANG_SYSTEM) return base
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
