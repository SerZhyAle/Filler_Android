package com.sza.filler.wear.domain.model

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/domain/model/WearBackground.kt, S2000).
// Deliberate differences: omits delivered-photo Image variant (standalone Filler has no photo gallery transfer).

/**
 * Resolved backdrop layer drawn behind watch screens (S2000).
 */
sealed interface WearBackground {
    data object BrandedAnimation : WearBackground
    data object BrandedStill : WearBackground
    data object None : WearBackground

    companion object {
        fun fromMode(mode: WearBackgroundMode): WearBackground = when (mode) {
            WearBackgroundMode.BRANDED_ANIMATION -> BrandedAnimation
            WearBackgroundMode.BRANDED_STILL -> BrandedStill
            WearBackgroundMode.NONE -> None
        }
    }
}
