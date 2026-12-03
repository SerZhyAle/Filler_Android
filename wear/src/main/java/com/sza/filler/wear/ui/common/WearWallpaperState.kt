package com.sza.filler.wear.ui.common

import androidx.compose.runtime.compositionLocalOf
import com.sza.filler.wear.domain.model.WearAnimationPalette
import com.sza.filler.wear.domain.model.WearBackground

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearWallpaperState.kt,
// S2000). Deliberate differences: carries the scheme-derived WearAnimationPalette directly (no Hilt clock-style
// store) and defaults to WearBackground.None matching WearBackgroundMode.DEFAULT (S3362, Play WO-V13).

data class WearWallpaperState(
    val background: WearBackground = WearBackground.None,
    val palette: WearAnimationPalette = WearAnimationPalette.DYNAMIC,
    val showsWallpaper: Boolean = true,
    val isResumed: Boolean = true,
)

val LocalWearWallpaperState = compositionLocalOf { WearWallpaperState() }
