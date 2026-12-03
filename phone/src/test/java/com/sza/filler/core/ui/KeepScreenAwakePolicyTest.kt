package com.sza.filler.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Ported from FastMediaSorter (core/ui/KeepScreenAwakePolicyTest.kt, S2536, S3285; FILLER-0082).
// Deliberate differences:
// - adds activeManualFillOnScreen coverage proving an active manual fill on screen holds
//   FLAG_KEEP_SCREEN_ON even when OS Battery Saver (PowerPolicyLevel.SAVING) is active.

class KeepScreenAwakePolicyTest {

    @Test
    fun `the setting holds the screen at every level but saving`() {
        assertTrue(KeepScreenAwakePolicy.shouldKeepScreenAwake(true, PowerPolicyLevel.NORMAL))
        assertTrue(KeepScreenAwakePolicy.shouldKeepScreenAwake(true, PowerPolicyLevel.REDUCED))
    }

    @Test
    fun `the saving level stands the hold down even with the setting on`() {
        assertFalse(KeepScreenAwakePolicy.shouldKeepScreenAwake(true, PowerPolicyLevel.SAVING))
        assertFalse(KeepScreenAwakePolicy.shouldKeepScreenAwake(preventSleep = true, isPowerSaveMode = true))
    }

    @Test
    fun `the setting off never holds the screen when idle, whatever the level`() {
        for (level in PowerPolicyLevel.entries) {
            assertFalse(
                "preventSleep is off, so $level must not hold the screen",
                KeepScreenAwakePolicy.shouldKeepScreenAwake(false, level),
            )
        }
    }

    @Test
    fun `an active manual fill on screen holds the screen awake even in saving mode`() {
        assertTrue(
            KeepScreenAwakePolicy.shouldKeepScreenAwake(
                preventSleep = true,
                level = PowerPolicyLevel.SAVING,
                activeManualFillOnScreen = true,
            ),
        )
        assertTrue(
            KeepScreenAwakePolicy.shouldKeepScreenAwake(
                preventSleep = false,
                isPowerSaveMode = true,
                activeManualFillOnScreen = true,
            ),
        )
    }
}
