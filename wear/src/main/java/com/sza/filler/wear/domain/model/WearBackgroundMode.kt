package com.sza.filler.wear.domain.model

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/domain/model/WearBackgroundMode.kt,
// S2000, S3362). Deliberate differences: omits IMAGE and FOLLOW_PHONE because Filler is a standalone storage utility
// with no photo transfer or launcher clock wallpaper feed; DEFAULT is NONE matching StandardWearAppearanceDefaults
// (S3362, Play WO-V13).

/**
 * What the watch draws behind its screens (S2000, S3362).
 */
enum class WearBackgroundMode {
    NONE,
    BRANDED_ANIMATION,
    BRANDED_STILL;

    companion object {
        /**
         * Starting background on a fresh install: solid scheme background (true black under DARK),
         * satisfying Wear OS review item WO-V13 while keeping animated and still waves selectable in settings.
         */
        val DEFAULT = NONE

        fun fromNameOrDefault(name: String?): WearBackgroundMode =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
