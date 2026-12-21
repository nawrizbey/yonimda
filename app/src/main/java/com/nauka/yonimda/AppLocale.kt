package com.nauka.yonimda

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * UI language ("uz" | "ru" | "en"). Kept in plain SharedPreferences because it must be
 * readable synchronously in [MainActivity.attachBaseContext]. [AppContainer.setLanguage]
 * keeps it in sync with the API language in SessionStore.
 */
object AppLocale {
    private const val PREFS = "app_locale"
    private const val KEY = "lang"
    val SUPPORTED = listOf("uz", "ru", "en")

    fun get(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: "uz"

    fun save(context: Context, lang: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, lang).apply()
    }

    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(get(base))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
