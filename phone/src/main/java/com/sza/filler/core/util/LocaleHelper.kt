package com.sza.filler.core.util

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.os.SystemClock
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import com.sza.filler.BuildConfig
import com.sza.filler.core.debug.StrictModeHelper
import com.sza.filler.core.logging.AppLog
import com.sza.filler.widget.ScheduledTasksWidgetRefresher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

// Ported from FastMediaSorter (core/util/LocaleHelper.kt, S1190, S2571, S2936, S3092, S4512, S4603; FILLER-0084).
// Deliberate differences:
// - uses AppLog instead of Timber and com.sza.filler.BuildConfig.DEBUG;
// - getLanguage() API 33+ branch passes `locales[0].toLanguageTag()` into resolveSupportedLanguageCode()
//   so script-subtagged locales such as `zh-Hans` resolve identically across API 26-37;
// - adds clearCacheForTesting() for unit test isolation.

/**
 * Manages live in-app interface language across API 26-37 without process restart.
 *
 * Android 13+ (API 33) uses system [LocaleManager]; API 26-32 uses [AppCompatDelegate.setApplicationLocales]
 * alongside SharedPreferences and `attachBaseContext`.
 */
object LocaleHelper {

    private const val TAG = "LocaleHelper"
    private const val PREFS_NAME = "app_settings"
    private const val PREF_SELECTED_LANGUAGE = "selected_language"
    private const val DEFAULT_LANGUAGE = "en"
    const val FOLLOW_SYSTEM_LANGUAGE = "system"
    private const val LEGACY_DEFAULT_LANGUAGE = "default"

    private const val RESTART_STATE_PREFS = "app_restart_state"
    private const val PREF_RETURN_TO_SETTINGS = "return_to_settings"

    private const val SNAPSHOT_MEMO_TTL_MS = 1_000L

    @Volatile
    private var cachedLanguageCode: String? = null

    @Volatile
    private var lastLoggedSystemFallback: String? = null

    @Volatile
    private var lastLoggedAppliedLanguage: String? = null

    @Volatile
    private var lastLoggedReadSource: String? = null

    @Volatile
    private var lastLoggedReadLanguage: String? = null

    private val snapshotMemoLock = Any()
    private var memoSnapshot: Any? = null
    private var memoRevision = 0
    private var memoReadAtMs = 0L
    private var memoLanguage: String? = null

    private val languageRevisionState = MutableStateFlow(0)

    /** Bumped whenever the stored language changes (S2571). */
    val languageRevision: StateFlow<Int> = languageRevisionState.asStateFlow()

    fun isFollowSystemLanguage(languageCode: String?): Boolean {
        val normalized = languageCode?.trim()?.lowercase(Locale.ROOT)
        return normalized.isNullOrBlank() ||
            normalized == FOLLOW_SYSTEM_LANGUAGE ||
            normalized == LEGACY_DEFAULT_LANGUAGE
    }

    /** Resolves [languageCode] against [UiLanguageCatalog] (S1190), defaulting to `en`. */
    fun resolveSupportedLanguageCode(languageCode: String?): String {
        val normalized = languageCode?.trim()
        if (isFollowSystemLanguage(normalized)) return detectSystemLanguage()
        return UiLanguageCatalog.resolveTag(normalized) ?: DEFAULT_LANGUAGE
    }

    fun isFollowingSystemLanguage(context: Context): Boolean = StrictModeHelper.allowDiskReads {
        isFollowingSystemLanguageInternal(context)
    }

    private fun isFollowingSystemLanguageInternal(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val localeManager = context.getSystemService(LocaleManager::class.java)
                val locales = localeManager?.applicationLocales
                if (locales != null) return locales.isEmpty
            } catch (e: Exception) {
                AppLog.w(TAG, "Failed to inspect LocaleManager state, falling back to SharedPreferences", e)
            }
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return !prefs.contains(PREF_SELECTED_LANGUAGE) ||
            isFollowSystemLanguage(prefs.getString(PREF_SELECTED_LANGUAGE, null))
    }

    /**
     * Detects the OS display language (ordered `LocaleManager.systemLocales` on API 33+, S2936)
     * and maps it to a declared tag in [UiLanguageCatalog], falling back to English.
     */
    fun detectSystemLanguage(context: Context? = null): String {
        val resolved = resolveSystemLanguageViaManager(context) ?: run {
            val systemLang = (systemConfigLocale() ?: Locale.getDefault()).toLanguageTag()
            UiLanguageCatalog.resolveTag(systemLang) ?: DEFAULT_LANGUAGE
        }
        return resolved
    }

    private fun resolveSystemLanguageViaManager(context: Context?): String? {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return try {
            val systemLocales = context.getSystemService(LocaleManager::class.java)?.systemLocales
            if (systemLocales == null || systemLocales.isEmpty) {
                null
            } else {
                (0 until systemLocales.size()).firstNotNullOfOrNull { i ->
                    val tag = systemLocales[i].toLanguageTag()
                    UiLanguageCatalog.resolveTag(tag)
                }
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to read systemLocales for language, falling back to system resources", e)
            null
        }
    }

    /** Device region (S2598), preserved even when a per-app locale without country subtag is active. */
    fun systemRegion(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val systemLocales = context.getSystemService(LocaleManager::class.java)?.systemLocales
                if (systemLocales != null && !systemLocales.isEmpty) return systemLocales[0].country
            } catch (e: Exception) {
                AppLog.w(TAG, "Failed to read systemLocales for region, falling back to system resources", e)
            }
        }
        return systemConfigLocale()?.country.orEmpty()
    }

    /** Active language tag (`en`, `ru`, `zh-Hans`, etc.), honoring LocaleManager > SharedPreferences > OS. */
    fun getLanguage(context: Context): String = StrictModeHelper.allowDiskReads {
        UiLanguageCatalog.ensureInitialized(context)

        // S3092: LocaleManager outranks in-memory cache so external changes in System Settings apply immediately.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val localeManager = context.getSystemService(LocaleManager::class.java)
                val locales = localeManager?.applicationLocales
                if (locales != null && !locales.isEmpty) {
                    val languageCode = resolveSupportedLanguageCode(locales[0].toLanguageTag())
                    logLanguageRead("LocaleManager", languageCode)
                    cachedLanguageCode = languageCode
                    return@allowDiskReads languageCode
                }
            } catch (e: Exception) {
                AppLog.w(TAG, "Failed to read from LocaleManager, falling back to SharedPreferences", e)
            }
        }

        cachedLanguageCode?.let { cached ->
            if (!isFollowingSystemLanguageInternal(context)) {
                logLanguageRead("cache", cached)
                return@allowDiskReads cached
            }
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(PREF_SELECTED_LANGUAGE)) {
            val storedLanguageCode = prefs.getString(PREF_SELECTED_LANGUAGE, null)
            if (!isFollowSystemLanguage(storedLanguageCode)) {
                val languageCode = resolveSupportedLanguageCode(storedLanguageCode)
                logLanguageRead("SharedPreferences", languageCode)
                cachedLanguageCode = languageCode
                return@allowDiskReads languageCode
            }
        }

        val systemLanguage = detectSystemLanguage(context)
        if (systemLanguage != lastLoggedSystemFallback) {
            lastLoggedSystemFallback = systemLanguage
            AppLog.d(TAG, "No saved language preference; using system language: $systemLanguage")
        }
        cachedLanguageCode = null
        return@allowDiskReads systemLanguage
    }

    /** Memoized read per emission snapshot (S4512). */
    fun getLanguageForSnapshot(snapshot: Any, context: Context): String {
        val revision = languageRevisionState.value
        synchronized(snapshotMemoLock) {
            val now = SystemClock.elapsedRealtime()
            memoizedLanguageOrNull(snapshot, revision, now)?.let { return it }
            val language = getLanguage(context)
            memoSnapshot = snapshot
            memoRevision = revision
            memoReadAtMs = now
            memoLanguage = language
            return language
        }
    }

    private fun memoizedLanguageOrNull(snapshot: Any, revision: Int, now: Long): String? = memoLanguage.takeIf {
        memoSnapshot === snapshot && memoRevision == revision && now - memoReadAtMs < SNAPSHOT_MEMO_TTL_MS
    }

    private fun logLanguageRead(source: String, languageCode: String) {
        if (source == lastLoggedReadSource && languageCode == lastLoggedReadLanguage) return
        lastLoggedReadSource = source
        lastLoggedReadLanguage = languageCode
        AppLog.d(TAG, "Read language from $source: $languageCode")
    }

    /** Saves language choice to SharedPreferences and API 33+ LocaleManager. */
    fun saveLanguage(context: Context, languageCode: String) = StrictModeHelper.allowDiskIO {
        UiLanguageCatalog.ensureInitialized(context)
        val followSystem = isFollowSystemLanguage(languageCode)
        val resolvedLanguageCode = if (followSystem) {
            detectSystemLanguage(context)
        } else {
            resolveSupportedLanguageCode(languageCode)
        }
        AppLog.d(TAG, "Saving language: ${if (followSystem) FOLLOW_SYSTEM_LANGUAGE else resolvedLanguageCode}")
        cachedLanguageCode = if (followSystem) null else resolvedLanguageCode

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            if (followSystem) {
                remove(PREF_SELECTED_LANGUAGE)
            } else {
                putString(PREF_SELECTED_LANGUAGE, resolvedLanguageCode)
            }
        }.apply()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val localeManager = context.getSystemService(LocaleManager::class.java)
                val localeList = if (followSystem) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList(Locale.forLanguageTag(resolvedLanguageCode))
                }
                localeManager?.applicationLocales = localeList
                val langLabel = if (followSystem) FOLLOW_SYSTEM_LANGUAGE else resolvedLanguageCode
                AppLog.d(TAG, "Set language via LocaleManager: $langLabel")
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to set language via LocaleManager", e)
            }
        }

        languageRevisionState.update { it + 1 }
    }

    /** Clears saved language back to Follow system across cache, prefs, LocaleManager, and AppCompat. */
    fun resetLanguage(context: Context) = StrictModeHelper.allowDiskWrites {
        UiLanguageCatalog.ensureInitialized(context)
        cachedLanguageCode = null

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(PREF_SELECTED_LANGUAGE)
            .apply()

        val systemLanguage = detectSystemLanguage(context)
        Locale.setDefault(Locale.forLanguageTag(systemLanguage))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                    LocaleList.getEmptyLocaleList()
            } catch (e: Exception) {
                AppLog.w(TAG, "Failed to clear LocaleManager override during reset", e)
            }
        }

        syncAppCompatLocales(FOLLOW_SYSTEM_LANGUAGE)
        languageRevisionState.update { it + 1 }
        ScheduledTasksWidgetRefresher.refreshAsync(context)
    }

    /** Applies locale to [context] and updates [Locale.setDefault]. Call from `attachBaseContext`. */
    fun applyLocale(context: Context, languageCode: String = getLanguage(context)): Context {
        UiLanguageCatalog.ensureInitialized(context)
        val resolvedLanguageCode = resolveSupportedLanguageCode(languageCode)
        if (resolvedLanguageCode != lastLoggedAppliedLanguage) {
            lastLoggedAppliedLanguage = resolvedLanguageCode
            if (BuildConfig.DEBUG) {
                val t0 = SystemClock.uptimeMillis()
                val caller = Thread.currentThread().stackTrace
                    .dropWhile { frame -> !frame.className.contains("LocaleHelper") }
                    .drop(1)
                    .firstOrNull { frame ->
                        frame.className.contains("com.sza.filler") &&
                            !frame.className.contains("LocaleHelper")
                    }
                val callerLabel = if (caller != null) {
                    "${caller.className.substringAfterLast('.')}.${caller.methodName}"
                } else {
                    "unknown"
                }
                AppLog.d(TAG, "applyLocale('$resolvedLanguageCode') from $callerLabel [${t0}ms uptime]")
            }
        }

        val localized = localizedContext(context, languageCode)
        Locale.setDefault(Locale.forLanguageTag(resolvedLanguageCode))
        return localized
    }

    /**
     * Returns a configuration context for [languageCode] without changing [Locale.setDefault] (S2571).
     */
    fun localizedContext(context: Context, languageCode: String): Context {
        UiLanguageCatalog.ensureInitialized(context)
        val resolvedLanguageCode = resolveSupportedLanguageCode(languageCode)
        val locale = Locale.forLanguageTag(resolvedLanguageCode)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }

    /**
     * Switches the interface language live without a process restart (S4603).
     * API 33+ uses LocaleManager; API 26-32 uses AppCompatDelegate to recreate open activities.
     */
    fun applyLanguageLive(context: Context, languageCode: String) {
        saveLanguage(context, languageCode)
        val resolvedLanguageCode = if (isFollowSystemLanguage(languageCode)) {
            detectSystemLanguage(context)
        } else {
            resolveSupportedLanguageCode(languageCode)
        }
        Locale.setDefault(Locale.forLanguageTag(resolvedLanguageCode))
        syncAppCompatLocales(languageCode)
        ScheduledTasksWidgetRefresher.refreshAsync(context)
    }

    /**
     * Restores the saved locale into [AppCompatDelegate] on API 26-32 at process start (S4603).
     */
    fun restoreForAppCompat(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        if (isFollowingSystemLanguage(context)) return
        val languageCode = getLanguage(context)
        AppCompatDelegate.setApplicationLocales(appCompatLocales(languageCode))
    }

    private fun syncAppCompatLocales(languageCode: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        val locales = appCompatLocales(languageCode)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            AppCompatDelegate.setApplicationLocales(locales)
        } else {
            Handler(Looper.getMainLooper()).post { AppCompatDelegate.setApplicationLocales(locales) }
        }
    }

    private fun appCompatLocales(languageCode: String): LocaleListCompat =
        if (isFollowSystemLanguage(languageCode)) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(resolveSupportedLanguageCode(languageCode))
        }

    fun markReturnToSettings(context: Context) = StrictModeHelper.allowDiskIO {
        context.getSharedPreferences(RESTART_STATE_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_RETURN_TO_SETTINGS, true).apply()
    }

    fun consumeReturnToSettings(context: Context): Boolean = StrictModeHelper.allowDiskIO {
        val prefs = context.getSharedPreferences(RESTART_STATE_PREFS, Context.MODE_PRIVATE)
        val value = prefs.getBoolean(PREF_RETURN_TO_SETTINGS, false)
        if (value) prefs.edit().remove(PREF_RETURN_TO_SETTINGS).apply()
        value
    }

    fun restartApp(activity: Activity) {
        val intent = activity.packageManager.getLaunchIntentForPackage(activity.packageName)
        intent?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity.startActivity(intent)
        activity.finish()
    }

    fun getLanguageName(languageCode: String): String =
        UiLanguageCatalog.displayName(resolveSupportedLanguageCode(languageCode))

    fun getLanguageIndex(languageCode: String): Int {
        val resolved = resolveSupportedLanguageCode(languageCode)
        return UiLanguageCatalog.supportedTags.indexOf(resolved).coerceAtLeast(0)
    }

    internal fun clearCacheForTesting() {
        cachedLanguageCode = null
        lastLoggedSystemFallback = null
        lastLoggedAppliedLanguage = null
        lastLoggedReadSource = null
        lastLoggedReadLanguage = null
        synchronized(snapshotMemoLock) {
            memoSnapshot = null
            memoRevision = 0
            memoReadAtMs = 0L
            memoLanguage = null
        }
    }

    private fun systemConfigLocale(): Locale? = ConfigurationCompat.getLocales(Resources.getSystem().configuration)[0]
}
