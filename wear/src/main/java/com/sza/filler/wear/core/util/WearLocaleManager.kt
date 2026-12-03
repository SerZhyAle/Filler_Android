package com.sza.filler.wear.core.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.util.Log
import java.util.Locale

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/core/util/WearLocaleManager.kt,
// S1814, S2054). Deliberate differences:
// - android.util.Log instead of Timber;
// - supports clearing back to Follow system (null/blank tag -> empty LocaleList on API 33+, system locale on
//   API 28-32) and provides wrapContext for MainActivity.attachBaseContext on API 28-32.

/**
 * Manages locale resolution, validation, and runtime application on Wear OS (S1814, S2054).
 */
object WearLocaleManager {

    private const val LOG_TAG = "WearLocaleManager"

    fun resolveSupportedTag(context: Context, languageCode: String?): String? =
        WearLanguageCatalog.resolveTag(context, languageCode)

    /**
     * Applies [languageTag] to the watch app. Null or blank restores the system default ("Follow system").
     * Returns true when a legacy (API 28-32) context update requires activity recreation to refresh Compose strings.
     */
    fun applyLocale(context: Context, languageTag: String?): Boolean {
        val clearToSystem = languageTag.isNullOrBlank()
        val resolvedTag = if (clearToSystem) null else resolveSupportedTag(context, languageTag) ?: return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val localeManager = context.getSystemService(LocaleManager::class.java)
                localeManager?.applicationLocales = if (resolvedTag == null) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(resolvedTag)
                }
            } catch (e: RuntimeException) {
                Log.w(LOG_TAG, "Failed to update applicationLocales on LocaleManager", e)
            }
            return false
        }

        val targetLocale = if (resolvedTag == null) {
            Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()
        } else {
            Locale.forLanguageTag(resolvedTag)
        }
        Locale.setDefault(targetLocale)
        val config = Configuration(context.resources.configuration)
        config.setLocales(LocaleList(targetLocale))
        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
        return true
    }

    /** Wraps [base] with the stored locale on API 28-32 before Activity inflation; API 33+ uses LocaleManager. */
    fun wrapContext(base: Context, languageTag: String?): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || languageTag.isNullOrBlank()) {
            return base
        }
        val resolvedTag = resolveSupportedTag(base, languageTag) ?: return base
        val locale = Locale.forLanguageTag(resolvedTag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}
