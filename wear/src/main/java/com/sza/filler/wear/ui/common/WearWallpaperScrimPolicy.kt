package com.sza.filler.wear.ui.common

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearWallpaperScrimPolicy.kt, S2864).
// Deliberate differences: package name only.

/**
 * Contrast scrim calculation for watch wallpapers and backdrops (S2864).
 */
object WearWallpaperScrimPolicy {

    const val FLOOR_ALPHA = 0.30f
    const val CEILING_ALPHA = 0.80f
    const val DARK_SCRIM_TARGET_LUMINANCE = 0.25f
    const val LIGHT_SCRIM_TARGET_LUMINANCE = 0.60f

    private const val SAMPLES_PER_SIDE = 24
    private const val CHANNEL_MASK = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val LUMA_RED = 0.299f
    private const val LUMA_GREEN = 0.587f
    private const val LUMA_BLUE = 0.114f
    private const val BYTE_MAX = 255f

    fun alphaFor(measuredLuminance: Float?, isLightScrim: Boolean): Float {
        val measured = measuredLuminance ?: return FLOOR_ALPHA
        val needed = if (isLightScrim) {
            (LIGHT_SCRIM_TARGET_LUMINANCE - measured)
                .takeIf { measured < LIGHT_SCRIM_TARGET_LUMINANCE }
                ?.div(1f - measured)
        } else {
            (1f - DARK_SCRIM_TARGET_LUMINANCE / measured)
                .takeIf { measured > DARK_SCRIM_TARGET_LUMINANCE }
        }
        return needed?.coerceIn(FLOOR_ALPHA, CEILING_ALPHA) ?: FLOOR_ALPHA
    }

    fun averageLuminance(bitmap: Bitmap): Float {
        val stride = max(1, min(bitmap.width, bitmap.height) / SAMPLES_PER_SIDE)
        var total = 0f
        var count = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                total += pixelLuminance(
                    (pixel shr RED_SHIFT) and CHANNEL_MASK,
                    (pixel shr GREEN_SHIFT) and CHANNEL_MASK,
                    pixel and CHANNEL_MASK,
                )
                count++
                x += stride
            }
            y += stride
        }
        return if (count == 0) 0f else total / count
    }

    fun pixelLuminance(red: Int, green: Int, blue: Int): Float =
        (LUMA_RED * red + LUMA_GREEN * green + LUMA_BLUE * blue) / BYTE_MAX
}
