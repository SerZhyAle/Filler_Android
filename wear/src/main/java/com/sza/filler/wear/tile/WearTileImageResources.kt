package com.sza.filler.wear.tile

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/tile/WearTileImageResources.kt,
// S2511; FILLER-0089). Deliberate differences:
// - replaces multi-destination LaunchTarget clickId() with FillerTileClickIds for the single Filler tile.

/**
 * Turns a drawable resource id into the resource key shared between the tile layout and the tile
 * resource response (`S2511`). Deriving both from one function prevents silent blank icons.
 */
fun tileImageResourceId(drawableResId: Int): String = "drawable_$drawableResId"

/** Stable clickable ids reported by the Wear OS tile renderer for diagnostics. */
object FillerTileClickIds {
    const val OPEN_FILLER = "open_filler"
    const val TILE_ROOT = "open_filler_root"
}
