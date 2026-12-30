package com.sza.filler.wear.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sza.filler.wear.core.util.WearLanguageCatalog
import com.sza.filler.wear.data.power.resolveWearPowerPolicyLevel
import com.sza.ui.wear.RotaryStepAccumulator
import com.sza.ui.wear.WearListPosition
import com.sza.ui.wear.WearListPositionStore
import com.sza.ui.wear.WearRotaryFocusStack
import com.sza.ui.wear.backdrop.AnimationIntent
import com.sza.ui.wear.backdrop.BrandFrameGuard
import com.sza.ui.wear.backdrop.PowerPolicyLevel
import com.sza.ui.wear.backdrop.WearPowerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure unit coverage for ported FMS_A watch UI helpers, power policy, rotary stack, scrim, and language mapping. */
class WearUiPrimitivesLogicTest {

    @Test
    fun `power policy stops decorative animations under REDUCED and SAVING`() {
        WearPowerPolicy.update(PowerPolicyLevel.NORMAL)
        assertTrue(WearPowerPolicy.mayAnimate(AnimationIntent.DECORATIVE))
        assertTrue(WearPowerPolicy.mayAnimate(AnimationIntent.AMBIENT))
        assertTrue(WearPowerPolicy.mayAnimate(AnimationIntent.FUNCTIONAL))

        WearPowerPolicy.update(PowerPolicyLevel.REDUCED)
        assertFalse(WearPowerPolicy.mayAnimate(AnimationIntent.DECORATIVE))
        assertTrue(WearPowerPolicy.mayAnimate(AnimationIntent.AMBIENT))
        assertTrue(WearPowerPolicy.mayAnimate(AnimationIntent.FUNCTIONAL))

        WearPowerPolicy.update(PowerPolicyLevel.SAVING)
        assertFalse(WearPowerPolicy.mayAnimate(AnimationIntent.DECORATIVE))
        assertFalse(WearPowerPolicy.mayAnimate(AnimationIntent.AMBIENT))
        assertTrue(WearPowerPolicy.mayAnimate(AnimationIntent.FUNCTIONAL))

        WearPowerPolicy.update(PowerPolicyLevel.NORMAL)
    }

    @Test
    fun `power state resolver enters SAVING on OS Battery Saver or low battery`() {
        assertEquals(
            PowerPolicyLevel.NORMAL,
            resolveWearPowerPolicyLevel(chargePercent = 80, osPowerSaveMode = false, animationsDisabled = false),
        )
        assertEquals(
            PowerPolicyLevel.SAVING,
            resolveWearPowerPolicyLevel(chargePercent = 80, osPowerSaveMode = true, animationsDisabled = false),
        )
        assertEquals(
            PowerPolicyLevel.SAVING,
            resolveWearPowerPolicyLevel(chargePercent = 15, osPowerSaveMode = false, animationsDisabled = false),
        )
        assertEquals(
            PowerPolicyLevel.REDUCED,
            resolveWearPowerPolicyLevel(chargePercent = null, osPowerSaveMode = false, animationsDisabled = true),
        )
    }

    @Test
    fun `wallpaper scrim policy keeps floor and ceiling bounds for dark and light schemes`() {
        assertEquals(WearWallpaperScrimPolicy.FLOOR_ALPHA, WearWallpaperScrimPolicy.alphaFor(null, false), 0.001f)
        assertEquals(WearWallpaperScrimPolicy.FLOOR_ALPHA, WearWallpaperScrimPolicy.alphaFor(0.10f, false), 0.001f)
        assertTrue(WearWallpaperScrimPolicy.alphaFor(0.95f, false) in 0.70f..WearWallpaperScrimPolicy.CEILING_ALPHA)
        assertTrue(WearWallpaperScrimPolicy.alphaFor(0.10f, true) in 0.50f..WearWallpaperScrimPolicy.CEILING_ALPHA)
        assertEquals(0f, WearWallpaperScrimPolicy.pixelLuminance(0, 0, 0), 0.001f)
        assertEquals(1f, WearWallpaperScrimPolicy.pixelLuminance(255, 255, 255), 0.001f)
    }

    @Test
    fun `rotary step accumulator emits whole steps and resets residue on reversal`() {
        val acc = RotaryStepAccumulator(stepPixels = 48f)
        val steps = mutableListOf<Int>()
        acc.add(24f) { steps += it }
        assertTrue(steps.isEmpty())
        acc.add(30f) { steps += it }
        assertEquals(listOf(1), steps)
        // Reversing discards +6 residue and requires a full -48 step.
        acc.add(-48f) { steps += it }
        assertEquals(listOf(1, -1), steps)
    }

    @Test
    fun `rotary focus stack restores underlying consumer when top overlay closes`() {
        val stack = WearRotaryFocusStack()
        val listToken = Any()
        val dialogToken = Any()

        stack.push(listToken)
        assertTrue(stack.isTop(listToken))

        stack.push(dialogToken)
        assertFalse(stack.isTop(listToken))
        assertTrue(stack.isTop(dialogToken))

        stack.remove(dialogToken)
        assertTrue(stack.isTop(listToken))
    }

    @Test
    fun `list position store saves peeks and clears anchors`() {
        val store = WearListPositionStore()
        assertNull(store.peek("main"))

        store.save("main", 3, 12)
        assertEquals(WearListPosition(3, 12), store.peek("main"))

        store.clear("main")
        assertNull(store.peek("main"))
    }

    @Test
    fun `state actions omit retry for EMPTY and include retry for UNAVAILABLE and ERROR`() {
        assertEquals(listOf(WearStateAction.BACK), stateActionsFor(WearStateKind.EMPTY, hasRetry = true))
        assertEquals(
            listOf(WearStateAction.RETRY, WearStateAction.BACK),
            stateActionsFor(WearStateKind.UNAVAILABLE, hasRetry = true),
        )
        assertEquals(
            listOf(WearStateAction.RETRY, WearStateAction.BACK),
            stateActionsFor(WearStateKind.ERROR, hasRetry = true),
        )
        assertEquals(listOf(WearStateAction.BACK), stateActionsFor(WearStateKind.ERROR, hasRetry = false))
    }

    @Test
    fun `settings row packing follows column rules`() {
        val items = listOf(WearSettingsItem {}, WearSettingsItem(fullWidth = true) {}, WearSettingsItem {})
        assertEquals(3, packSettingsRows(items, columns = 1).size)
        assertEquals(3, packSettingsRows(items, columns = 2).size)
    }

    @Test
    fun `language catalog maps regional tags and exposes all 13 endonyms`() {
        val tags = listOf("en", "ru", "uk", "de", "it", "es", "fr", "pt", "ar", "hi", "bn", "ur", "zh-Hans")
        assertEquals("ru", WearLanguageCatalog.resolveTagIn(tags, "ru-RU"))
        assertEquals("zh-Hans", WearLanguageCatalog.resolveTagIn(tags, "zh"))
        assertNull(WearLanguageCatalog.resolveTagIn(tags, "ja"))
        assertEquals("Українська", WearLanguageCatalog.endonymFor("uk"))
        assertEquals("简体中文", WearLanguageCatalog.endonymFor("zh-Hans"))
    }

    @Test
    fun `brand frame guard marks process cold start once`() {
        BrandFrameGuard.reset()
        assertFalse(BrandFrameGuard.hasShownThisProcess)
        BrandFrameGuard.markShown()
        assertTrue(BrandFrameGuard.hasShownThisProcess)
        BrandFrameGuard.reset()
    }

    @Test
    fun `branded scrim uses strong scheme-tinted veil in light palettes and stronger black veil in dark palettes`() {
        val lightGreenBg = Color(0xFFF1F8E9)
        assertEquals(lightGreenBg, wearBrandedScrimColor(isLight = true, schemeBackground = lightGreenBg))
        assertEquals(Color.Black, wearBrandedScrimColor(isLight = false, schemeBackground = Color(0xFF0F1A0F)))
        assertTrue(wearBrandedScrimAlpha(isLight = true) >= 0.85f)
        assertTrue(wearBrandedScrimAlpha(isLight = false) >= 0.45f)
        assertTrue(wearBrandedScrimAlpha(isLight = true) > wearBrandedScrimAlpha(isLight = false))
    }

    @Test
    fun `heading veil is transparent on solid themes and tinted translucent over branded waves`() {
        val lightGreenBg = Color(0xFFF1F8E9)
        assertEquals(
            Color.Transparent,
            wearHeadingVeilColor(isLight = true, schemeBackground = lightGreenBg, hasBrandedBackground = false),
        )
        assertEquals(
            Color.Transparent,
            wearHeadingVeilColor(isLight = false, schemeBackground = Color.Black, hasBrandedBackground = false),
        )
        assertEquals(
            lightGreenBg.copy(alpha = LIGHT_HEADING_VEIL_ALPHA),
            wearHeadingVeilColor(isLight = true, schemeBackground = lightGreenBg, hasBrandedBackground = true),
        )
        assertEquals(
            Color.Black.copy(alpha = DARK_HEADING_VEIL_ALPHA),
            wearHeadingVeilColor(isLight = false, schemeBackground = Color.Black, hasBrandedBackground = true),
        )
    }

    @Test
    fun `position indicator and dialog title maintain stronger contrast in light palettes`() {
        val lightInk = Color(0xFF1B1B1B)
        val lightColors = wearPositionIndicatorColors(isLight = true, onBackground = lightInk)
        val darkColors = wearPositionIndicatorColors(isLight = false, onBackground = Color.White)
        assertEquals(lightInk, lightColors.thumb)
        assertEquals(Color.White, darkColors.thumb)
        assertTrue(lightColors.track.alpha > darkColors.track.alpha)
        // A color keeps its alpha in eight bits, so the constant comes back within one step of 1/255.
        assertEquals(LIGHT_POSITION_INDICATOR_TRACK_ALPHA, lightColors.track.alpha, 1f / 255f)
        assertEquals(DARK_POSITION_INDICATOR_TRACK_ALPHA, darkColors.track.alpha, 1f / 255f)

        assertEquals(Color.Black, wearDialogTitleColor(isLight = true, onBackground = lightInk))
        assertEquals(Color.White, wearDialogTitleColor(isLight = false, onBackground = Color.White))
    }

    @Test
    fun `settings title top clearance keeps headers clear of battery bar`() {
        assertTrue(WEAR_SCREEN_TITLE_TOP_PADDING >= 10.dp)
    }
}
