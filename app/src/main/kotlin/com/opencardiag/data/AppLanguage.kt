package com.opencardiag.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/** The languages the app ships. [tag] null follows the phone. */
enum class AppLanguage(
    val tag: String?,
) {
    SYSTEM(null),
    PERSIAN("fa"),
    ENGLISH("en"),

    /** Simplified Chinese (values-zh). */
    CHINESE("zh"),
    FRENCH("fr"),
    GERMAN("de"),
    ;

    companion object {
        /** Most users are Iranian and many keep their phone in English, so Persian is the default. */
        val DEFAULT = PERSIAN

        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: SYSTEM
    }
}

/**
 * The in-app language. Android 13+ keeps it as the per-app language (also editable in system settings); older
 * versions keep it in SharedPreferences, which can be read synchronously in `attachBaseContext`.
 */
object LanguageSettings {
    private const val PREFS = "language"
    private const val KEY_LANGUAGE = "app_language"
    private const val KEY_INITIALIZED = "initialized"
    private const val VALUE_SYSTEM = "system"

    /** Applies [AppLanguage.DEFAULT] on the very first launch. Call from `Application.onCreate`. */
    fun initialize(context: Context) {
        val prefs = prefs(context)
        if (prefs.getBoolean(KEY_INITIALIZED, false)) return
        set(context, AppLanguage.DEFAULT)
        prefs.edit { putBoolean(KEY_INITIALIZED, true) }
    }

    fun get(context: Context): AppLanguage =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            if (locales.isEmpty) AppLanguage.SYSTEM else AppLanguage.fromTag(locales[0].language)
        } else {
            when (val stored = prefs(context).getString(KEY_LANGUAGE, null)) {
                null -> AppLanguage.DEFAULT
                VALUE_SYSTEM -> AppLanguage.SYSTEM
                else -> AppLanguage.fromTag(stored)
            }
        }

    /** On Android 13+ the system recreates the activities; older versions need `Activity.recreate()`. */
    fun set(
        context: Context,
        language: AppLanguage,
    ) {
        prefs(context).edit { putString(KEY_LANGUAGE, language.tag ?: VALUE_SYSTEM) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                language.tag?.let { LocaleList.forLanguageTags(it) } ?: LocaleList.getEmptyLocaleList()
        }
    }

    /**
     * A context whose resources use the app language. Activities get it through `attachBaseContext`; background
     * work (notifications, PDF reports) must use it too. On Android 13+ the system usually did this already, except
     * on the very first launch: the default set in `Application.onCreate` reaches the first activity too late.
     */
    fun localize(context: Context): Context {
        val tag = get(context).tag ?: return context
        val locale = Locale.forLanguageTag(tag)
        if (context.resources.configuration.locales[0]
                .language == locale.language
        ) {
            return context
        }
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return context.createConfigurationContext(config)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
