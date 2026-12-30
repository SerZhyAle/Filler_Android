package com.sza.filler.wear.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.sza.filler.wear.domain.model.WearBackgroundMode
import com.sza.ui.wear.WearColorScheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Standalone watch settings store backed by [SharedPreferences] (FILLER-0088).
 *
 * Reads synchronously at creation so [com.sza.filler.wear.MainActivity] applies the stored theme and
 * locale on the very first frame without a dark-mode flash or Hilt/DataStore overhead.
 */
class WatchPreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val mutableColorScheme = MutableStateFlow(readColorScheme())
    val colorScheme: StateFlow<WearColorScheme> = mutableColorScheme.asStateFlow()

    private val mutableBackgroundMode = MutableStateFlow(readBackgroundMode())
    val backgroundMode: StateFlow<WearBackgroundMode> = mutableBackgroundMode.asStateFlow()

    private val mutableKeepScreenAwake = MutableStateFlow(readKeepScreenAwake())
    val keepScreenAwake: StateFlow<Boolean> = mutableKeepScreenAwake.asStateFlow()

    private val mutableAppLanguageTag = MutableStateFlow(readAppLanguageTag())
    val appLanguageTag: StateFlow<String?> = mutableAppLanguageTag.asStateFlow()

    private val mutableSyncWithPhone = MutableStateFlow(readSyncWithPhone())
    val syncWithPhone: StateFlow<Boolean> = mutableSyncWithPhone.asStateFlow()

    fun setColorScheme(scheme: WearColorScheme) {
        prefs.edit().putString(KEY_COLOR_SCHEME, scheme.name).apply()
        mutableColorScheme.value = scheme
    }

    fun setBackgroundMode(mode: WearBackgroundMode) {
        prefs.edit().putString(KEY_BACKGROUND_MODE, mode.name).apply()
        mutableBackgroundMode.value = mode
    }

    fun setKeepScreenAwake(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_AWAKE, enabled).apply()
        mutableKeepScreenAwake.value = enabled
    }

    /** Persists a BCP-47 tag from `res/xml/locales_config.xml`, or null/blank to follow the system language. */
    fun setAppLanguageTag(tag: String?) {
        val normalized = tag?.trim()?.takeIf { it.isNotEmpty() }
        val editor = prefs.edit()
        if (normalized == null) {
            editor.remove(KEY_APP_LANGUAGE)
        } else {
            editor.putString(KEY_APP_LANGUAGE, normalized)
        }
        editor.apply()
        mutableAppLanguageTag.value = normalized
    }

    fun setSyncWithPhone(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SYNC_WITH_PHONE, enabled).apply()
        mutableSyncWithPhone.value = enabled
    }

    fun lastAppliedSyncEpochMillis(): Long = prefs.getLong(KEY_LAST_SYNC_EPOCH, 0L)

    fun recordAppliedSyncEpochMillis(epochMillis: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_EPOCH, epochMillis).apply()
    }

    private fun readColorScheme(): WearColorScheme =
        WearColorScheme.fromNameOrDefault(prefs.getString(KEY_COLOR_SCHEME, null))

    private fun readBackgroundMode(): WearBackgroundMode =
        WearBackgroundMode.fromNameOrDefault(prefs.getString(KEY_BACKGROUND_MODE, null))

    private fun readKeepScreenAwake(): Boolean =
        prefs.getBoolean(KEY_KEEP_SCREEN_AWAKE, false)

    private fun readAppLanguageTag(): String? =
        prefs.getString(KEY_APP_LANGUAGE, null)?.trim()?.takeIf { it.isNotEmpty() }

    private fun readSyncWithPhone(): Boolean =
        prefs.getBoolean(KEY_SYNC_WITH_PHONE, true)

    companion object {
        const val PREFS_NAME = "watch_filler_prefs"
        private const val KEY_COLOR_SCHEME = "wear_color_scheme"
        private const val KEY_BACKGROUND_MODE = "wear_background_mode"
        private const val KEY_KEEP_SCREEN_AWAKE = "wear_keep_screen_awake"
        private const val KEY_APP_LANGUAGE = "wear_app_language"
        private const val KEY_SYNC_WITH_PHONE = "wear_sync_with_phone"
        private const val KEY_LAST_SYNC_EPOCH = "wear_last_sync_epoch"

        /**
         * Triggers Android's asynchronous SharedPreferences XML load early during Application.onCreate
         * without blocking the main thread on any key read (FILLER-0247).
         */
        fun preload(context: Context) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }

        /** Lightweight synchronous read used by MainActivity.attachBaseContext on API 28-32. */
        fun readStoredLanguageTag(context: Context): String? =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_APP_LANGUAGE, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
    }
}
