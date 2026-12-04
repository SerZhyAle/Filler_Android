package com.sza.filler.wear.ui.common

import com.sza.filler.wear.core.util.WearLanguageCatalog
import com.sza.filler.wear.data.power.resolveWearPowerPolicyLevel
import com.sza.filler.wear.ui.brand.BrandFrameGuard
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
    fun `wave particle edge reflects overshoot and points velocity inward`() {
        assertEquals(5f, WaveParticleEdge.inward(-2f, -5f, 100f), 0.001f)
        assertEquals(2f, WaveParticleEdge.reflect(-2f, 100f), 0.001f)
        assertEquals(-5f, WaveParticleEdge.inward(104f, 5f, 100f), 0.001f)
        assertEquals(96f, WaveParticleEdge.reflect(104f, 100f), 0.001f)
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
    fun `sagitta and settings row packing follow geometry contracts`() {
        assertEquals(0f, sagitta(100f, 0f), 0.001f)
        assertEquals(100f, sagitta(100f, 100f), 0.001f)
        assertEquals(100f, sagitta(100f, 150f), 0.001f)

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
        BrandFrameGuard.resetForTest()
        assertFalse(BrandFrameGuard.hasShownThisProcess)
        BrandFrameGuard.markShown()
        assertTrue(BrandFrameGuard.hasShownThisProcess)
        BrandFrameGuard.resetForTest()
    }

    @Test
    fun `clock at rest stays visible at top on 227 dp regardless of item 1 height and before layout`() {
        assertTrue(
            isWearClockAtRest(
                totalItemsCount = 0,
                hasVisibleItems = false,
                firstItemUnadjustedOffsetPx = null,
                firstItemUnadjustedSizePx = 0,
                viewportHeightPx = 454,
                beforeContentPaddingPx = 45,
                anchorIsItemStart = false,
                slopPx = 4f,
            ),
        )
        assertTrue(
            isWearClockAtRest(
                totalItemsCount = 5,
                hasVisibleItems = false,
                firstItemUnadjustedOffsetPx = null,
                firstItemUnadjustedSizePx = 0,
                viewportHeightPx = 454,
                beforeContentPaddingPx = 45,
                anchorIsItemStart = false,
                slopPx = 4f,
            ),
        )
        // 227 dp (454 px) at scroll 0: convertToCenterOffset = 0 - 227 + 45 + 34 = -148.
        assertTrue(
            isWearClockAtRest(
                totalItemsCount = 6,
                hasVisibleItems = true,
                firstItemUnadjustedOffsetPx = -148,
                firstItemUnadjustedSizePx = 68,
                viewportHeightPx = 454,
                beforeContentPaddingPx = 45,
                anchorIsItemStart = false,
                slopPx = 4f,
            ),
        )
        // ItemStart at scroll 0: convertToCenterOffset = 0 - 227 + 45 = -182.
        assertTrue(
            isWearClockAtRest(
                totalItemsCount = 6,
                hasVisibleItems = true,
                firstItemUnadjustedOffsetPx = -182,
                firstItemUnadjustedSizePx = 68,
                viewportHeightPx = 454,
                beforeContentPaddingPx = 45,
                anchorIsItemStart = true,
                slopPx = 4f,
            ),
        )
        // Centered list with item 0 below beforeContentPadding (+60 px): -148 + 60 = -88.
        assertTrue(
            isWearClockAtRest(
                totalItemsCount = 2,
                hasVisibleItems = true,
                firstItemUnadjustedOffsetPx = -88,
                firstItemUnadjustedSizePx = 68,
                viewportHeightPx = 454,
                beforeContentPaddingPx = 45,
                anchorIsItemStart = false,
                slopPx = 4f,
            ),
        )
    }

    @Test
    fun `clock at rest respects scroll slop and hides once item 0 scrolls past top`() {
        // Scrolled up 3 px (within 4 px slop): -148 - 3 = -151.
        assertTrue(
            isWearClockAtRest(
                totalItemsCount = 6,
                hasVisibleItems = true,
                firstItemUnadjustedOffsetPx = -151,
                firstItemUnadjustedSizePx = 68,
                viewportHeightPx = 454,
                beforeContentPaddingPx = 45,
                anchorIsItemStart = false,
                slopPx = 4f,
            ),
        )
        // Scrolled up 5 px (past 4 px slop): -148 - 5 = -153.
        assertFalse(
            isWearClockAtRest(
                totalItemsCount = 6,
                hasVisibleItems = true,
                firstItemUnadjustedOffsetPx = -153,
                firstItemUnadjustedSizePx = 68,
                viewportHeightPx = 454,
                beforeContentPaddingPx = 45,
                anchorIsItemStart = false,
                slopPx = 4f,
            ),
        )
        // Item 0 scrolled off-screen while later items remain visible.
        assertFalse(
            isWearClockAtRest(
                totalItemsCount = 6,
                hasVisibleItems = true,
                firstItemUnadjustedOffsetPx = null,
                firstItemUnadjustedSizePx = 0,
                viewportHeightPx = 454,
                beforeContentPaddingPx = 45,
                anchorIsItemStart = false,
                slopPx = 4f,
            ),
        )
    }
}
