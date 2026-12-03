package com.sza.filler.core.input

// Ported from FastMediaSorter (core/input/GamepadNavIntent.kt, S0508; FILLER-0082).

/**
 * One discrete outcome of an analog-stick sample, produced by [GamepadNavigationTranslator].
 */
sealed interface GamepadNavIntent {

    /**
     * Move focus one step in [direction], a `android.view.View.FOCUS_*` constant
     * (FOCUS_UP / FOCUS_DOWN / FOCUS_LEFT / FOCUS_RIGHT). Left stick -> D-pad equivalent.
     */
    data class FocusMove(val direction: Int) : GamepadNavIntent

    /** Scroll the active container by [dx]/[dy] pixels. Right stick -> continuous scroll. */
    data class Scroll(val dx: Int, val dy: Int) : GamepadNavIntent
}
