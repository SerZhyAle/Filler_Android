package com.sza.filler.wear.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/theme/WearAppColors.kt,
// S2161, S2468, S2522). Deliberate differences: retains the tones used by Filler's watch UI (toggleOn, toggleOff,
// canvasBlack, isLight) and adds chargingGreen for WearBatteryBar's charging indicator, omitting FastMediaSorter
// tourist/audio-recorder-only tones.

/** S2468: dedicated toggle tones on the watch - blue for on and brown for off. */
private const val TOGGLE_ON_BLUE = 0xFF4A90E2
private const val TOGGLE_OFF_BROWN = 0xFF8D6E63
private const val CANVAS_TRUE_BLACK = 0xFF000000
private const val CHARGING_GREEN = 0xFF4CAF50

/**
 * Companion tones Filler's watch UI adds on top of Wear Compose's 13-role [androidx.wear.compose.material.Colors],
 * plus [isLight] which Wear Compose's `Colors` does not carry (S2522).
 */
@Immutable
data class WearAppColors(
    val toggleOn: Color = Color(TOGGLE_ON_BLUE),
    val toggleOff: Color = Color(TOGGLE_OFF_BROWN),
    val canvasBlack: Color = Color(CANVAS_TRUE_BLACK),
    val chargingGreen: Color = Color(CHARGING_GREEN),
    val isLight: Boolean = false,
)

internal val LocalWearAppColors = staticCompositionLocalOf { WearAppColors() }
