package com.sza.filler.wear.ui.common

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Ported verbatim from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WaveParticleEdge.kt,
// WAVE-PARTICLES 0.12 section 4). Deliberate differences: package name only.

/**
 * Mirrors an overshooting particle back inside `[0, extent]` and turns its velocity inward.
 * Call [inward] before [reflect].
 */
internal object WaveParticleEdge {

    fun reflect(position: Float, extent: Float): Float = when {
        position < 0f -> min(-position, extent)
        position > extent -> max(extent + extent - position, 0f)
        else -> position
    }

    fun inward(position: Float, velocity: Float, extent: Float): Float = when {
        position < 0f -> abs(velocity)
        position > extent -> -abs(velocity)
        else -> velocity
    }
}
