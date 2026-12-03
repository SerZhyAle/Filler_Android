package com.sza.filler.wear.domain.model

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/domain/model/WearClockStyle.kt,
// S3557, WAVE-PARTICLES section 3.3). Deliberate differences: isolates WearAnimationPalette without watch-face
// clock-style wire types and adds paletteForScheme() so the standalone wave backdrop harmonises with the active
// watch colour scheme.

/**
 * WAVE-PARTICLES section 3.3 palette keys.
 */
enum class WearAnimationPalette {
    DYNAMIC,
    GREEN,
    PINK,
    BLUE;

    companion object {
        fun fromWireName(name: String?): WearAnimationPalette =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DYNAMIC

        fun forScheme(scheme: WearColorScheme): WearAnimationPalette = when (scheme) {
            WearColorScheme.DARK_GREEN, WearColorScheme.LIGHT_GREEN -> GREEN
            WearColorScheme.DARK_BLUE, WearColorScheme.LIGHT_BLUE -> BLUE
            WearColorScheme.DARK_RED, WearColorScheme.LIGHT_RED -> PINK
            WearColorScheme.DARK, WearColorScheme.LIGHT -> DYNAMIC
        }
    }
}
