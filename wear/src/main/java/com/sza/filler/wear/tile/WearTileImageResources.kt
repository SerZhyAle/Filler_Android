package com.sza.filler.wear.tile

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/tile/WearTileImageResources.kt,
// S2511; FILLER-0089). Deliberate differences:
// - replaces multi-destination LaunchTarget clickId() with FillerTileClickIds for the single Filler tile.

/**
 * Turns a drawable resource id into the resource key shared between the tile layout and the tile
 * resource response (`S2511`). Deriving both from one function prevents silent blank icons.
 */
fun tileImageResourceId(drawableResId: Int): String = "drawable_$drawableResId"

/** Stable clickable ids reported by the Wear OS tile renderer for actions and diagnostics (FILLER-0089, FILLER-0117). */
object FillerTileClickIds {
    const val OPEN_FILLER = "open_filler"
    const val FILL_CONFIRM = "fill_confirm"
    const val STOP_FILL = "stop_fill"
    const val CLEANUP_CONFIRM = "cleanup_confirm"
    const val TILE_ROOT = "open_filler_root"
}
