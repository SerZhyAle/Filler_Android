package com.sza.filler.ui.common

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.sza.filler.ui.common.input.InputAction

// Ported from FastMediaSorter (ui/common/MouseEventHandler.kt, S0289, S0333; FILLER-0082).
// Deliberate differences:
// - no KeyBindingManager remapping dependency (this standalone app uses the standard mouse button
//   mappings directly).

/**
 * Shared mouse parser. Emits both per-button callbacks and semantic [InputAction]s.
 *
 * Features covered:
 * - single / double left click
 * - right click with cursor coordinates
 * - middle click -> [InputAction.ToggleFavourite]
 * - mouse wheel with Shift / Ctrl modifiers -> [InputAction.ScrollWheel]
 * - hover enter / exit
 * - XButton1 / XButton2 (back / forward)
 * - [MotionEvent.TOOL_TYPE_FINGER] guard so touchscreen finger taps carrying `SOURCE_MOUSE`
 *   never get consumed by mouse handling (S0289).
 */
class MouseEventHandler(
    private val callbacks: MouseEventCallbacks,
    /**
     * When false, the primary (left) click is NOT consumed: [handleMouseUp] returns false so the
     * event keeps propagating to the view under the cursor for normal click handling (S0333).
     */
    private val consumePrimaryClick: Boolean = true,
) {

    interface MouseEventCallbacks {
        fun onSingleClick(view: View) {}
        fun onDoubleClick(view: View) {}
        fun onRightClick(view: View, x: Float, y: Float) {}
        fun onMiddleClick(view: View) {}
        fun onScrollWheel(view: View, deltaY: Float, deltaX: Float, withShift: Boolean, withCtrl: Boolean) {}
        fun onHoverEnter(view: View) {}
        fun onHoverExit(view: View) {}
        fun onNavigateBack(view: View) {}
        fun onNavigateForward(view: View) {}
        fun onInputAction(view: View, action: InputAction): Boolean = false
    }

    companion object {
        private const val DOUBLE_CLICK_THRESHOLD_MS = 300L
    }

    private var lastClickTime = 0L
    private var lastClickView: View? = null

    fun handleMotionEvent(view: View, event: MotionEvent): Boolean {
        if (!isMouseEvent(event)) return false

        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> handleMouseDown(view, event)
            MotionEvent.ACTION_UP -> handleMouseUp(view, event)
            MotionEvent.ACTION_BUTTON_PRESS -> handleButtonPress(view, event)
            else -> false
        }
    }

    fun handleGenericMotionEvent(view: View, event: MotionEvent): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_SCROLL -> handleScroll(view, event)
            MotionEvent.ACTION_HOVER_ENTER -> {
                callbacks.onHoverEnter(view)
                false
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                callbacks.onHoverExit(view)
                false
            }
            else -> false
        }
    }

    private fun isMouseEvent(event: MotionEvent): Boolean {
        // S0289: do NOT rely on event.source - on the Android emulator, Quest3 controller
        // pointer and TV/Chromebook devices with touchpad the touchscreen-injected events
        // can carry SOURCE_MOUSE in event.source while still being finger taps.
        val tool = event.getToolType(0)
        if (tool == MotionEvent.TOOL_TYPE_FINGER) return false
        return tool == MotionEvent.TOOL_TYPE_MOUSE ||
            tool == MotionEvent.TOOL_TYPE_STYLUS ||
            tool == MotionEvent.TOOL_TYPE_ERASER ||
            event.buttonState != 0
    }

    private fun handleMouseDown(view: View, event: MotionEvent): Boolean {
        val button = event.actionButton
        if (button != 0 && button != MotionEvent.BUTTON_PRIMARY) {
            return dispatchSecondaryButton(view, event, button)
        }
        return false
    }

    private fun handleMouseUp(view: View, event: MotionEvent): Boolean {
        val released = event.actionButton
        if (released != 0 && released != MotionEvent.BUTTON_PRIMARY) return false
        if (released == 0 && event.buttonState != 0) return false
        if (!consumePrimaryClick) {
            return false
        }
        val now = System.currentTimeMillis()
        val since = now - lastClickTime
        val sameView = lastClickView == view
        return if (sameView && since < DOUBLE_CLICK_THRESHOLD_MS) {
            lastClickTime = 0L
            lastClickView = null
            callbacks.onDoubleClick(view)
            callbacks.onInputAction(view, InputAction.DoubleClickOpen)
            true
        } else {
            lastClickTime = now
            lastClickView = view
            callbacks.onSingleClick(view)
            true
        }
    }

    private fun handleButtonPress(view: View, event: MotionEvent): Boolean {
        val button = event.actionButton
        if (button == 0 || button == MotionEvent.BUTTON_PRIMARY) return false
        return dispatchSecondaryButton(view, event, button)
    }

    private fun dispatchSecondaryButton(view: View, event: MotionEvent, button: Int): Boolean {
        return when (button) {
            MotionEvent.BUTTON_SECONDARY -> {
                callbacks.onRightClick(view, event.x, event.y)
                callbacks.onInputAction(view, InputAction.ShowContextMenuAt(event.x, event.y))
                true
            }
            MotionEvent.BUTTON_TERTIARY -> {
                callbacks.onMiddleClick(view)
                callbacks.onInputAction(view, InputAction.ToggleFavourite)
                true
            }
            MotionEvent.BUTTON_BACK -> {
                callbacks.onNavigateBack(view)
                callbacks.onInputAction(view, InputAction.MouseNavigateBack)
                true
            }
            MotionEvent.BUTTON_FORWARD -> {
                callbacks.onNavigateForward(view)
                callbacks.onInputAction(view, InputAction.MouseNavigateForward)
                true
            }
            else -> false
        }
    }

    private fun handleScroll(view: View, event: MotionEvent): Boolean {
        val vertical = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        val horizontal = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
        if (vertical == 0f && horizontal == 0f) return false
        val metaState = event.metaState
        val shift = (metaState and KeyEvent.META_SHIFT_ON) != 0
        val ctrl = (metaState and KeyEvent.META_CTRL_ON) != 0
        callbacks.onScrollWheel(view, vertical, horizontal, shift, ctrl)
        return callbacks.onInputAction(
            view,
            InputAction.ScrollWheel(
                deltaY = vertical,
                deltaX = horizontal,
                withShift = shift,
                withCtrl = ctrl,
            ),
        ) || true
    }

    fun reset() {
        lastClickTime = 0L
        lastClickView = null
    }
}
