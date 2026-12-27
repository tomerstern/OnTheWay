package com.tomer.ontheway.core.data.locale

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/** User-selectable in Settings. [HEBREW] is the default, so the app never changes language on its own. */
enum class AppLanguage {
    SYSTEM,
    HEBREW,
    ENGLISH,
}

/**
 * Applies the in-app language choice by overriding the Configuration of whatever context is wrapped
 * (minSdk 26 is below Android 13's per-app language API).
 *
 * The choice lives in SharedPreferences rather than in UserPreferences' DataStore because
 * attachBaseContext runs before injection and needs the value synchronously.
 */
object AppLocale {
    private const val PREFS_NAME = "app_language"
    private const val KEY_LANGUAGE = "language"
    private val HEBREW = Locale.forLanguageTag("he")

    fun getLanguage(context: Context): AppLanguage =
        prefs(context).getString(KEY_LANGUAGE, null)
            ?.let { stored -> runCatching { AppLanguage.valueOf(stored) }.getOrNull() }
            ?: AppLanguage.HEBREW

    fun setLanguage(context: Context, language: AppLanguage) {
        prefs(context).edit().putString(KEY_LANGUAGE, language.name).apply()
    }

    fun wrap(context: Context): Context {
        // The system's own resources, not the context's: the latter may already carry our override.
        val systemLocales = Resources.getSystem().configuration.locales
        val locale = resolveLocale(getLanguage(context), List(systemLocales.size()) { systemLocales[it] })
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }

    /**
     * [AppLanguage.SYSTEM] takes the first system language the app supports, and English when it
     * supports none of them. English keeps the system's own region (en-GB, ...) for date formats.
     */
    internal fun resolveLocale(language: AppLanguage, systemLocales: List<Locale>): Locale {
        val systemEnglish = systemLocales.firstOrNull { it.isEnglish() } ?: Locale.ENGLISH
        return when (language) {
            AppLanguage.HEBREW -> HEBREW
            AppLanguage.ENGLISH -> systemEnglish
            AppLanguage.SYSTEM ->
                if (systemLocales.firstOrNull { it.isHebrew() || it.isEnglish() }?.isHebrew() == true) HEBREW else systemEnglish
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // "iw" is the legacy code older Java/Android versions still report for Hebrew.
    private fun Locale.isHebrew() = language == "he" || language == "iw"

    private fun Locale.isEnglish() = language == "en"
}
