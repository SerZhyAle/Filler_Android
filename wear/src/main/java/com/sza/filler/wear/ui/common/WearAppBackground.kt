package com.sza.filler.wear.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.MaterialTheme
import com.sza.filler.wear.domain.model.WearBackground
import com.sza.ui.wear.WearAppTheme
import com.sza.ui.wear.backdrop.AnimationIntent
import com.sza.ui.wear.backdrop.WaveParticleBackground
import com.sza.ui.wear.backdrop.WearAnimationPalette

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearAppBackground.kt,
// S2000, S2864). Deliberate differences:
// - omits delivered-photo Image branch (standalone Filler has no photo gallery transfer);
// - under WearBackground.None fills with MaterialTheme.colors.background so every colour scheme renders its own
//   tinted solid surface (true black under DARK, tinted surfaces under accent/light schemes);
// - FILLER-0248: over dark-canvas branded waves uses a stronger scheme-tinted light veil (0.88f) in light palettes
//   so backdrops stay bright and tinted instead of mid-grey, strengthens the dark wave veil (0.50f), and provides
//   WearHeadingBackdrop so screen titles and section headings stay crisp over animated or still waves.

internal const val LIGHT_BRANDED_SCRIM_ALPHA = 0.88f
internal const val DARK_BRANDED_SCRIM_ALPHA = 0.50f
internal const val LIGHT_HEADING_VEIL_ALPHA = 0.78f
internal const val DARK_HEADING_VEIL_ALPHA = 0.62f

/** Top clearance for watch settings screen titles so they sit comfortably below the battery bar (FILLER-0248). */
internal val WEAR_SCREEN_TITLE_TOP_PADDING: Dp = 12.dp

private val HEADING_VEIL_SHAPE = RoundedCornerShape(12.dp)
private val HEADING_VEIL_HORIZONTAL_PADDING = 10.dp
private val HEADING_VEIL_VERTICAL_PADDING = 2.dp

internal fun wearBrandedScrimAlpha(isLight: Boolean): Float =
    if (isLight) LIGHT_BRANDED_SCRIM_ALPHA else DARK_BRANDED_SCRIM_ALPHA

internal fun wearBrandedScrimColor(isLight: Boolean, schemeBackground: Color): Color =
    if (isLight) schemeBackground else Color.Black

internal fun wearHeadingVeilColor(
    isLight: Boolean,
    schemeBackground: Color,
    hasBrandedBackground: Boolean,
): Color = when {
    !hasBrandedBackground -> Color.Transparent
    isLight -> schemeBackground.copy(alpha = LIGHT_HEADING_VEIL_ALPHA)
    else -> Color.Black.copy(alpha = DARK_HEADING_VEIL_ALPHA)
}

/**
 * Wraps a centered watch screen title or section heading with a subtle theme-aware translucent veil
 * whenever a branded wave backdrop (animated or still) is active so neon wave lines never wash out
 * heading text (FILLER-0248). Draws no extra pill on solid [WearBackground.None] themes.
 */
@Composable
fun WearHeadingBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val wallpaper = LocalWearWallpaperState.current
    val hasBranded = wallpaper.showsWallpaper && wallpaper.background !is WearBackground.None
    val veilColor = wearHeadingVeilColor(
        isLight = WearAppTheme.colors.isLight,
        schemeBackground = MaterialTheme.colors.background,
        hasBrandedBackground = hasBranded,
    )
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = if (hasBranded) {
                Modifier
                    .clip(HEADING_VEIL_SHAPE)
                    .background(veilColor, HEADING_VEIL_SHAPE)
                    .padding(
                        horizontal = HEADING_VEIL_HORIZONTAL_PADDING,
                        vertical = HEADING_VEIL_VERTICAL_PADDING,
                    )
            } else {
                Modifier
            },
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/**
 * Renders [WearAppBackground] from [LocalWearWallpaperState] for [com.sza.ui.wear.WearScreenScaffold]'s
 * `backgroundContent` slot, keeping Filler's slim backdrop variant wired to every watch screen (FILLER-0262).
 */
@Composable
fun WearLocalAppBackground(modifier: Modifier = Modifier) {
    val wallpaper = LocalWearWallpaperState.current
    if (wallpaper.showsWallpaper) {
        WearAppBackground(
            background = wallpaper.background,
            running = wallpaper.isResumed,
            palette = wallpaper.palette,
            modifier = modifier,
        )
    }
}

/**
 * Shared backdrop layer drawn behind every watch screen (S2000, S2864, FILLER-0248).
 */
@Composable
fun WearAppBackground(
    background: WearBackground,
    running: Boolean,
    modifier: Modifier = Modifier,
    palette: WearAnimationPalette = WearAnimationPalette.DYNAMIC,
) {
    val isLight = WearAppTheme.colors.isLight
    val schemeBackground = MaterialTheme.colors.background
    val scrimColor = wearBrandedScrimColor(isLight = isLight, schemeBackground = schemeBackground)
    val scrimAlpha = wearBrandedScrimAlpha(isLight = isLight)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(schemeBackground),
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
                        .background(scrimColor.copy(alpha = scrimAlpha)),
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
                        .background(scrimColor.copy(alpha = scrimAlpha)),
                )
            }

            is WearBackground.None -> {
                // Solid scheme background already painted on the outer Box (true black under DARK).
            }
        }
    }
}
