package com.sza.filler.wear.ui.common

import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.ScalingParams

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearGridScaling.kt, S1970).
// Deliberate differences: package name only.

private const val GRID_MIN_TRANSITION_AREA = 0.55f
private const val GRID_MAX_TRANSITION_AREA = 0.65f

/**
 * Scaling shared by watch lists that draw rectangular cards and chips so outer corners stay inside the round glass
 * without shrinking interactive tap targets past Wear OS review floor WO-V2 (S1970).
 */
val WearGridScalingParams: ScalingParams = ScalingLazyColumnDefaults.scalingParams(
    minTransitionArea = GRID_MIN_TRANSITION_AREA,
    maxTransitionArea = GRID_MAX_TRANSITION_AREA,
)
