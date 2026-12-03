package com.sza.filler.ui.common.input

// Ported from FastMediaSorter (ui/common/input/InputAction.kt, mouse semantics subset, S0289; FILLER-0082).
// Deliberate differences:
// - carries the mouse and common navigation semantic actions produced by MouseEventHandler;
//   FastMediaSorter's file-browser and media-player actions are omitted.

sealed interface InputAction {

    /** Toggle favourite / middle-click action. */
    data object ToggleFavourite : InputAction

    /** Raw wheel action; surface decides scroll / zoom / seek. */
    data class ScrollWheel(
        val deltaY: Float,
        val deltaX: Float = 0f,
        val withShift: Boolean = false,
        val withCtrl: Boolean = false,
    ) : InputAction

    /** Right-click with cursor coordinates for anchored menus. */
    data class ShowContextMenuAt(val x: Float, val y: Float) : InputAction

    /** Double-click. Surface decides what "open" means. */
    data object DoubleClickOpen : InputAction

    /** Navigation back (XButton1). */
    data object MouseNavigateBack : InputAction

    /** Navigation forward (XButton2). */
    data object MouseNavigateForward : InputAction
}
