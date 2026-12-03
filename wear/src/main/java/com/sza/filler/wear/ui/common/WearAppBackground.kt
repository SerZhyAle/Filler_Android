package com.sza.filler.wear.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.MaterialTheme
import com.sza.filler.wear.domain.model.WearAnimationPalette
import com.sza.filler.wear.domain.model.WearBackground
import com.sza.filler.wear.ui.theme.WearAppTheme

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearAppBackground.kt,
// S2000, S2864). Deliberate differences:
// - omits delivered-photo Image branch (standalone Filler has no photo gallery transfer);
// - under WearBackground.None fills with MaterialTheme.colors.background so every colour scheme renders its own
//   tinted solid surface (true black under DARK, tinted surfaces under accent/light schemes);
// - applies WearWallpaperScrimPolicy light-scrim target luminance over the dark-canvas wave renderer when a light
//   scheme is active so near-black text maintains contrast.

private const val BRANDED_WAVE_BASE_LUMINANCE = 0.12f

/**
 * Shared backdrop layer drawn behind every watch screen (S2000, S2864).
 */
@Composable
fun WearAppBackground(
    background: WearBackground,
    running: Boolean,
    modifier: Modifier = Modifier,
    palette: WearAnimationPalette = WearAnimationPalette.DYNAMIC,
) {
    val isLight = WearAppTheme.colors.isLight
    val opposing = if (isLight) Color.White else Color.Black
    val scrimAlpha = if (isLight) {
        WearWallpaperScrimPolicy.alphaFor(BRANDED_WAVE_BASE_LUMINANCE, isLightScrim = true)
    } else {
        WearWallpaperScrimPolicy.FLOOR_ALPHA
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colors.background),
    ) {
        when (background) {
            is WearBackground.BrandedAnimation -> {
                WaveParticleBackground(
                    modifier = Modifier.fillMaxSize(),
                    running = running,
                    intent = AnimationIntent.DECORATIVE,
                    palette = palette,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(opposing.copy(alpha = scrimAlpha)),
                )
            }

            is WearBackground.BrandedStill -> {
                WaveParticleBackground(
                    modifier = Modifier.fillMaxSize(),
                    running = false,
                    intent = AnimationIntent.DECORATIVE,
                    palette = palette,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(opposing.copy(alpha = scrimAlpha)),
                )
            }

            is WearBackground.None -> {
                // Solid scheme background already painted on the outer Box (true black under DARK).
            }
        }
    }
}
