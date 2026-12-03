package com.sza.filler.core.ui

// Ported from FastMediaSorter (core/ui/KeepScreenAwakePolicy.kt, S2536, S3285; FILLER-0082).
// Deliberate differences:
// - PowerPolicyLevel is declared alongside the policy in this standalone module (no separate AnimationPolicy class);
// - activeManualFillOnScreen mirrors FastMediaSorter BaseActivity's playback-override rule (S2536): an active
//   on-screen manual fill (which runs without a foreground service on the phone, FILLER-0049) holds FLAG_KEEP_SCREEN_ON
//   even when OS Battery Saver is active so the display does not lock and interrupt the run.

enum class PowerPolicyLevel {
    NORMAL,
    REDUCED,
    SAVING,
}

/**
 * The single answer to "must this window keep the screen on", shared by [BaseActivity] and unit tests.
 * Pure and free of Android framework types so it is directly unit-testable.
 */
object KeepScreenAwakePolicy {

    /**
     * S2536: the global hold stands down in the power-saving level, whatever the user setting says,
     * unless [activeManualFillOnScreen] is true (mirroring the upstream playback override).
     */
    fun shouldKeepScreenAwake(
        preventSleep: Boolean,
        level: PowerPolicyLevel = PowerPolicyLevel.NORMAL,
        activeManualFillOnScreen: Boolean = false,
    ): Boolean {
        if (activeManualFillOnScreen) return true
        return preventSleep && level != PowerPolicyLevel.SAVING
    }

    fun shouldKeepScreenAwake(
        preventSleep: Boolean,
        isPowerSaveMode: Boolean,
        activeManualFillOnScreen: Boolean = false,
    ): Boolean = shouldKeepScreenAwake(
        preventSleep = preventSleep,
        level = if (isPowerSaveMode) PowerPolicyLevel.SAVING else PowerPolicyLevel.NORMAL,
        activeManualFillOnScreen = activeManualFillOnScreen,
    )
}
