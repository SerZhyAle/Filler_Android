package com.sza.filler.wear.domain.model

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/domain/model/WearGeometryMode.kt, S2773).
// Deliberate differences: package name only.

/**
 * Screen geometry mode used by the Wear OS shape helpers (S2773).
 */
enum class WearGeometryMode {
    /** Google Play reviewed geometry: content stays clear of round display arcs and chords (S2273, S2770). */
    STORE,

    /** Full-width unclipped geometry kept for parity with upstream helpers. */
    ORIGINAL,
}
