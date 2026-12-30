package com.sza.filler.wear.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.sza.filler.wear.domain.model.WearBackground
import com.sza.filler.wear.domain.model.WearBackgroundMode
import com.sza.ui.wear.WearColorScheme
import com.sza.ui.wear.backdrop.WearAnimationPalette
import com.sza.ui.wear.paletteFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies all 8 FastMediaSorter watch colour palettes and background defaults (S2522, S3362, S4052, FILLER-0088). */
class WearColorSchemePalettesTest {

    @Test
    fun `all eight FastMediaSorter watch schemes are declared with DARK default`() {
        assertEquals(8, WearColorScheme.entries.size)
        assertEquals(WearColorScheme.DARK, WearColorScheme.DEFAULT)
        assertEquals(WearColorScheme.DARK, WearColorScheme.fromNameOrDefault("AUTO"))
        assertEquals(WearColorScheme.DARK, WearColorScheme.fromNameOrDefault(null))
        assertEquals(WearColorScheme.LIGHT_BLUE, WearColorScheme.fromNameOrDefault("LIGHT_BLUE"))
    }

    @Test
    fun `light schemes have bright backgrounds with dark content and dark schemes have dark backgrounds with white content`() {
        for (scheme in WearColorScheme.entries) {
            val palette = paletteFor(scheme)
            if (scheme.isLight) {
                assertTrue("${scheme.name} background must be light", palette.background.luminance() > 0.7f)
                assertTrue("${scheme.name} onBackground must be dark", palette.onBackground.luminance() < 0.1f)
                assertEquals(Color(0xFFD32F2F), palette.error)
            } else {
                assertTrue("${scheme.name} background must be dark", palette.background.luminance() < 0.05f)
                assertEquals(Color.White, palette.onBackground)
                assertEquals(Color(0xFFEF5350), palette.error)
            }
        }
    }

    @Test
    fun `all eight palettes use distinct primary colors`() {
        val primaries = WearColorScheme.entries.map { paletteFor(it).primary }.toSet()
        assertEquals(8, primaries.size)
    }

    @Test
    fun `background defaults to NONE for Play WO-V13 and maps every mode cleanly`() {
        assertEquals(WearBackgroundMode.NONE, WearBackgroundMode.DEFAULT)
        assertEquals(WearBackgroundMode.NONE, WearBackgroundMode.fromNameOrDefault("UNKNOWN"))
        assertEquals(WearBackground.None, WearBackground.fromMode(WearBackgroundMode.NONE))
        assertEquals(WearBackground.BrandedAnimation, WearBackground.fromMode(WearBackgroundMode.BRANDED_ANIMATION))
        assertEquals(WearBackground.BrandedStill, WearBackground.fromMode(WearBackgroundMode.BRANDED_STILL))
    }

    @Test
    fun `animation palette harmonizes with accent scheme families`() {
        assertEquals(WearAnimationPalette.DYNAMIC, WearAnimationPalette.forScheme(WearColorScheme.DARK))
        assertEquals(WearAnimationPalette.DYNAMIC, WearAnimationPalette.forScheme(WearColorScheme.LIGHT))
        assertEquals(WearAnimationPalette.GREEN, WearAnimationPalette.forScheme(WearColorScheme.DARK_GREEN))
        assertEquals(WearAnimationPalette.BLUE, WearAnimationPalette.forScheme(WearColorScheme.LIGHT_BLUE))
        assertEquals(WearAnimationPalette.PINK, WearAnimationPalette.forScheme(WearColorScheme.DARK_RED))
        assertFalse(WearColorScheme.DARK.isLight)
    }
}
