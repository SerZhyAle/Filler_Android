package com.sza.filler.core.input

import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Ported from FastMediaSorter (core/input/GamepadNavigationTranslatorTest.kt, S0508; FILLER-0082).
// Deliberate differences:
// - builds real MotionEvent instances under Robolectric instead of MockK so no extra test library is added.

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GamepadNavigationTranslatorTest {

    private var clock = 0L
    private val translator = GamepadNavigationTranslator(now = { clock })

    private fun joystickMoveEvent(
        axisValues: Map<Int, Float>,
        source: Int = InputDevice.SOURCE_JOYSTICK,
        action: Int = MotionEvent.ACTION_MOVE,
    ): MotionEvent {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_UNKNOWN })
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                axisValues.forEach { (axis, value) -> setAxisValue(axis, value) }
            },
        )
        return MotionEvent.obtain(0L, clock, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, source, 0)
    }

    @Test
    fun `non-gamepad source yields nothing`() {
        val e = joystickMoveEvent(
            mapOf(MotionEvent.AXIS_X to 0.9f),
            source = InputDevice.SOURCE_TOUCHSCREEN,
        )
        assertNull(translator.translate(e))
    }

    @Test
    fun `left stick inside deadzone yields nothing`() {
        assertNull(translator.translate(joystickMoveEvent(mapOf(MotionEvent.AXIS_X to 0.1f))))
    }

    @Test
    fun `left stick right resolves to FOCUS_RIGHT`() {
        val intent = translator.translate(joystickMoveEvent(mapOf(MotionEvent.AXIS_X to 0.8f)))
        assertEquals(GamepadNavIntent.FocusMove(View.FOCUS_RIGHT), intent)
    }

    @Test
    fun `left stick left resolves to FOCUS_LEFT`() {
        val intent = translator.translate(joystickMoveEvent(mapOf(MotionEvent.AXIS_X to -0.8f)))
        assertEquals(GamepadNavIntent.FocusMove(View.FOCUS_LEFT), intent)
    }

    @Test
    fun `raw AXIS_Y positive is stick-down and resolves to FOCUS_DOWN`() {
        val intent = translator.translate(joystickMoveEvent(mapOf(MotionEvent.AXIS_Y to 0.8f)))
        assertEquals(GamepadNavIntent.FocusMove(View.FOCUS_DOWN), intent)
    }

    @Test
    fun `raw AXIS_Y negative is stick-up and resolves to FOCUS_UP`() {
        val intent = translator.translate(joystickMoveEvent(mapOf(MotionEvent.AXIS_Y to -0.8f)))
        assertEquals(GamepadNavIntent.FocusMove(View.FOCUS_UP), intent)
    }

    @Test
    fun `right stick beyond deadzone resolves to non-zero scroll`() {
        val intent = translator.translate(
            joystickMoveEvent(mapOf(MotionEvent.AXIS_Z to 0.8f, MotionEvent.AXIS_RZ to 0.8f)),
        )
        assertTrue("Expected Scroll", intent is GamepadNavIntent.Scroll)
        intent as GamepadNavIntent.Scroll
        assertTrue("dx should be positive for AXIS_Z>0", intent.dx > 0)
        assertTrue("dy should be positive for AXIS_RZ>0", intent.dy > 0)
    }

    @Test
    fun `held direction accelerates after the repeat threshold`() {
        val right = mapOf(MotionEvent.AXIS_X to 0.8f)
        clock = 0
        assertEquals(GamepadNavIntent.FocusMove(View.FOCUS_RIGHT), translator.translate(joystickMoveEvent(right)))
        clock = 60
        assertNull(translator.translate(joystickMoveEvent(right)))
        for (i in 1..GamepadNavigationTranslator.ACCEL_REPEAT_THRESHOLD) {
            clock += GamepadNavigationTranslator.BASE_REPEAT_MS
            assertEquals(
                GamepadNavIntent.FocusMove(View.FOCUS_RIGHT),
                translator.translate(joystickMoveEvent(right)),
            )
        }
        clock += GamepadNavigationTranslator.FAST_REPEAT_MS
        assertEquals(
            GamepadNavIntent.FocusMove(View.FOCUS_RIGHT),
            translator.translate(joystickMoveEvent(right)),
        )
    }

    @Test
    fun `returning to deadzone resets acceleration`() {
        val right = mapOf(MotionEvent.AXIS_X to 0.8f)
        clock = 0
        translator.translate(joystickMoveEvent(right))
        for (i in 1..GamepadNavigationTranslator.ACCEL_REPEAT_THRESHOLD) {
            clock += GamepadNavigationTranslator.BASE_REPEAT_MS
            translator.translate(joystickMoveEvent(right))
        }
        clock += 10
        assertNull(translator.translate(joystickMoveEvent(mapOf(MotionEvent.AXIS_X to 0.0f))))
        clock += 10
        assertEquals(
            GamepadNavIntent.FocusMove(View.FOCUS_RIGHT),
            translator.translate(joystickMoveEvent(right)),
        )
    }
}
