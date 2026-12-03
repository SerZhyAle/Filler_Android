package com.sza.filler.core.ui

import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Ported from FastMediaSorter (core/ui/KeepScreenAwakeManager.kt, S0438, S1329, S2536; FILLER-0082).
// Deliberate differences:
// - no Hilt and no Room SettingsRepository: this standalone app persists the preventSleep boolean
//   (default true, matching FastMediaSorter AppSettings.preventSleep) in SharedPreferences and
//   exposes it as a reactive StateFlow<FillerAppSettings>, plus power-save inspection via PowerManager.

data class FillerAppSettings(
    val preventSleep: Boolean = true,
)

/**
 * Owns the app settings stream that [BaseActivity] reads for the keep-screen-on window flag, and
 * queries the OS power-saving mode so [BaseActivity.onResume] can recompute the hold when battery
 * saver changes while the screen is backgrounded (S2536).
 */
class KeepScreenAwakeManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val mutableSettings = MutableStateFlow(
        FillerAppSettings(preventSleep = prefs.getBoolean(KEY_PREVENT_SLEEP, DEFAULT_PREVENT_SLEEP)),
    )

    val settings: StateFlow<FillerAppSettings> = mutableSettings.asStateFlow()

    fun isPreventSleepEnabled(): Boolean = mutableSettings.value.preventSleep

    fun setPreventSleep(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PREVENT_SLEEP, enabled).apply()
        mutableSettings.value = FillerAppSettings(preventSleep = enabled)
    }

    fun isPowerSaveMode(): Boolean {
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return powerManager?.isPowerSaveMode == true
    }

    fun powerPolicyLevel(): PowerPolicyLevel =
        if (isPowerSaveMode()) PowerPolicyLevel.SAVING else PowerPolicyLevel.NORMAL

    companion object {
        const val PREFS_NAME = "filler_app_settings"
        const val KEY_PREVENT_SLEEP = "prevent_sleep"
        const val DEFAULT_PREVENT_SLEEP = true
    }
}
