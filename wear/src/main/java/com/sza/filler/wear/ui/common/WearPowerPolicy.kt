package com.sza.filler.wear.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearPowerPolicy.kt, S2536).
// Deliberate differences: package name only.

/**
 * How strongly the watch app is currently conserving power (S2536).
 */
enum class PowerPolicyLevel {
    NORMAL,
    REDUCED,
    SAVING,
}

/**
 * Declared purpose of a Compose animation site (S2536).
 */
enum class AnimationIntent {
    /** Pure ornament - the branded backdrop behind watch screens. */
    DECORATIVE,

    /** Continuous ambient redraw. */
    AMBIENT,

    /** Bounded state feedback - progress bars, swipe-dismiss gesture. */
    FUNCTIONAL,
}

/**
 * Process-wide Compose snapshot state controlling whether decorative/ambient animations may run (S2536).
 */
object WearPowerPolicy {

    private var currentLevel by mutableStateOf(PowerPolicyLevel.NORMAL)

    val level: PowerPolicyLevel
        get() = currentLevel

    fun mayAnimate(intent: AnimationIntent): Boolean = when (currentLevel) {
        PowerPolicyLevel.NORMAL -> true
        PowerPolicyLevel.REDUCED -> intent != AnimationIntent.DECORATIVE
        PowerPolicyLevel.SAVING -> intent == AnimationIntent.FUNCTIONAL
    }

    fun update(level: PowerPolicyLevel) {
        currentLevel = level
    }
}
