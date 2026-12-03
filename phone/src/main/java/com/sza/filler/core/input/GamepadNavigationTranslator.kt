package com.sza.filler.core.input

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

// Ported from FastMediaSorter (core/input/GamepadNavigationTranslator.kt, S0508; FILLER-0082).
// Deliberate differences:
// - DEADZONE = 0.15f (from FastMediaSorter GamepadInputManager.DEADZONE) is declared directly on this
//   companion object because this app has no player GamepadInputManager.

/**
 * Translates raw gamepad/joystick motion into a discrete [GamepadNavIntent]: left stick -> focus
 * move (D-pad equivalent), right stick -> continuous scroll. Pure and unit-testable; the time source
 * is injectable so repeat-acceleration intervals can be exercised with a virtual clock. S0508.
 */
class GamepadNavigationTranslator(
    private val now: () -> Long = { SystemClock.uptimeMillis() },
) {

    private var lastFocusDirection = 0
    private var focusRepeatCount = 0
    private var lastFocusEmitMs = Long.MIN_VALUE / 2
    private var lastScrollMs = Long.MIN_VALUE / 2

    /**
     * @return the navigation intent for this motion sample, or null when the event is not a gamepad
     * move, the sticks rest inside the dead-zone, or the emission is rate-limited.
     */
    fun translate(event: MotionEvent): GamepadNavIntent? {
        if (!event.isFromGamepad()) return null
        if (event.action != MotionEvent.ACTION_MOVE) return null

        val focus = resolveFocusMove(event)
        if (focus != null) return focus
        return resolveScroll(event)
    }

    private fun resolveFocusMove(event: MotionEvent): GamepadNavIntent.FocusMove? {
        val x = event.getAxisValue(MotionEvent.AXIS_X)
        // Invert AXIS_Y so stick-up reads as positive.
        val y = -event.getAxisValue(MotionEvent.AXIS_Y)
        val direction = when {
            abs(x) <= DEADZONE && abs(y) <= DEADZONE -> 0
            abs(x) >= abs(y) -> if (x > 0f) View.FOCUS_RIGHT else View.FOCUS_LEFT
            else -> if (y > 0f) View.FOCUS_UP else View.FOCUS_DOWN
        }

        if (direction == 0) {
            lastFocusDirection = 0
            focusRepeatCount = 0
            return null
        }

        val timeNow = now()
        if (direction != lastFocusDirection) {
            lastFocusDirection = direction
            focusRepeatCount = 0
            lastFocusEmitMs = timeNow
            return GamepadNavIntent.FocusMove(direction)
        }

        val interval = if (focusRepeatCount >= ACCEL_REPEAT_THRESHOLD) FAST_REPEAT_MS else BASE_REPEAT_MS
        if (timeNow - lastFocusEmitMs < interval) return null
        focusRepeatCount++
        lastFocusEmitMs = timeNow
        return GamepadNavIntent.FocusMove(direction)
    }

    private fun resolveScroll(event: MotionEvent): GamepadNavIntent.Scroll? {
        val z = event.getAxisValue(MotionEvent.AXIS_Z)
        val rz = event.getAxisValue(MotionEvent.AXIS_RZ)
        if (abs(z) <= DEADZONE && abs(rz) <= DEADZONE) return null

        val timeNow = now()
        if (timeNow - lastScrollMs < SCROLL_INTERVAL_MS) return null
        lastScrollMs = timeNow

        val dx = scrollStep(z)
        val dy = scrollStep(rz)
        if (dx == 0 && dy == 0) return null
        return GamepadNavIntent.Scroll(dx, dy)
    }

    private fun scrollStep(axisValue: Float): Int {
        val magnitude = abs(axisValue)
        if (magnitude <= DEADZONE) return 0
        val normalised = (magnitude - DEADZONE) / (1f - DEADZONE)
        val px = (MAX_SCROLL_STEP_PX * normalised).toInt()
        return if (axisValue > 0f) px else -px
    }

    private fun MotionEvent.isFromGamepad(): Boolean =
        (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD

    companion object {
        /** Hard deadzone for analog sticks to ignore rest-position jitter (FastMediaSorter GamepadInputManager.DEADZONE). */
        const val DEADZONE = 0.15f
        /** Repeat count past which held navigation accelerates. */
        const val ACCEL_REPEAT_THRESHOLD = 6
        /** Base interval between focus steps while the stick is held (un-accelerated). */
        const val BASE_REPEAT_MS = 140L
        /** Shortened interval once the repeat counter passes the acceleration threshold. */
        const val FAST_REPEAT_MS = 60L
        /** Minimum interval between scroll emissions (~one frame) so motion events do not flood. */
        const val SCROLL_INTERVAL_MS = 16L
        /** Maximum pixels scrolled per tick when a stick is fully deflected. */
        const val MAX_SCROLL_STEP_PX = 48
    }
}
