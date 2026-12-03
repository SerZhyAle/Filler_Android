package com.sza.filler.ui.common

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.sza.filler.ui.common.input.InputAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Ported from FastMediaSorter (ui/common/MouseEventHandlerTest.kt, S0289, S0333; FILLER-0082).
// Deliberate differences:
// - builds real MotionEvent and View instances under Robolectric instead of MockK so no extra test library is added,
//   and sets the pressed button as the event's action button reflectively where the upstream test stubbed it;
// - adds ActivityMouseDispatchHelper coverage for mouse Back navigation.

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MouseEventHandlerTest {

    private val view = View(RuntimeEnvironment.getApplication())

    @Test
    fun `right click forwards coordinates and context-menu action`() {
        val callbacks = RecordingCallbacks()
        val handler = MouseEventHandler(callbacks)

        val event = mouseEvent(
            action = MotionEvent.ACTION_DOWN,
            buttonState = MotionEvent.BUTTON_SECONDARY,
            x = 12.5f,
            y = 48.25f,
        )

        assertTrue(handler.handleMotionEvent(view, event))
        assertEquals(12.5f, callbacks.rightClickX, 0.001f)
        assertEquals(48.25f, callbacks.rightClickY, 0.001f)
        assertEquals(InputAction.ShowContextMenuAt(12.5f, 48.25f), callbacks.lastAction)
    }

    @Test
    fun `middle click toggles favourite`() {
        val callbacks = RecordingCallbacks()
        val handler = MouseEventHandler(callbacks)

        val event = mouseEvent(
            action = MotionEvent.ACTION_DOWN,
            buttonState = MotionEvent.BUTTON_TERTIARY,
        )

        assertTrue(handler.handleMotionEvent(view, event))
        assertEquals(1, callbacks.middleClickCount)
        assertEquals(InputAction.ToggleFavourite, callbacks.lastAction)
    }

    @Test
    fun `wheel action preserves shift and ctrl modifiers`() {
        val callbacks = RecordingCallbacks()
        val handler = MouseEventHandler(callbacks)
        val meta = KeyEvent.META_SHIFT_ON or KeyEvent.META_CTRL_ON

        val event = mouseEvent(
            action = MotionEvent.ACTION_SCROLL,
            metaState = meta,
            verticalScroll = 3.5f,
            horizontalScroll = -1.25f,
        )

        assertTrue(handler.handleGenericMotionEvent(view, event))
        assertNotNull(callbacks.lastWheelAction)
        assertEquals(3.5f, callbacks.lastWheelAction?.deltaY ?: 0f, 0.001f)
        assertEquals(-1.25f, callbacks.lastWheelAction?.deltaX ?: 0f, 0.001f)
        assertTrue(callbacks.lastWheelAction?.withShift == true)
        assertTrue(callbacks.lastWheelAction?.withCtrl == true)
    }

    @Test
    fun `primary click is not consumed when consumePrimaryClick is false`() {
        val handler = MouseEventHandler(RecordingCallbacks(), consumePrimaryClick = false)
        val up = mouseEvent(action = MotionEvent.ACTION_UP, buttonState = 0)
        assertFalse(handler.handleMotionEvent(view, up))
    }

    @Test
    fun `primary click is consumed when consumePrimaryClick is true`() {
        val callbacks = RecordingCallbacks()
        val handler = MouseEventHandler(callbacks, consumePrimaryClick = true)
        val up = mouseEvent(action = MotionEvent.ACTION_UP, buttonState = 0)
        assertTrue(handler.handleMotionEvent(view, up))
        assertEquals(1, callbacks.singleClickCount)
    }

    @Test
    fun `finger tap is never treated as a mouse event`() {
        val handler = MouseEventHandler(RecordingCallbacks(), consumePrimaryClick = false)
        val up = mouseEvent(
            action = MotionEvent.ACTION_UP,
            tool = MotionEvent.TOOL_TYPE_FINGER,
            buttonState = MotionEvent.BUTTON_PRIMARY,
        )
        assertFalse(handler.handleMotionEvent(view, up))
    }

    @Test
    fun `activity mouse helper routes back button to onNavigateBack`() {
        var backCalled = false
        val helper = ActivityMouseDispatchHelper(
            rootViewProvider = { view },
            focusedViewProvider = { view },
            scrollTargetProvider = { null },
            onContextClick = { _, _, _ -> },
            onMiddleClick = {},
            onNavigateBack = { backCalled = true },
            onNavigateForward = {},
        )
        val event = mouseEvent(
            action = MotionEvent.ACTION_DOWN,
            buttonState = MotionEvent.BUTTON_BACK,
        )
        assertTrue(helper.handleTouchEvent(event))
        assertTrue(backCalled)
    }

    private fun mouseEvent(
        action: Int,
        buttonState: Int = 0,
        tool: Int = MotionEvent.TOOL_TYPE_MOUSE,
        x: Float = 0f,
        y: Float = 0f,
        metaState: Int = 0,
        verticalScroll: Float = 0f,
        horizontalScroll: Float = 0f,
    ): MotionEvent {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool })
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                setAxisValue(MotionEvent.AXIS_VSCROLL, verticalScroll)
                setAxisValue(MotionEvent.AXIS_HSCROLL, horizontalScroll)
            },
        )
        val event = MotionEvent.obtain(0L, 0L, action, 1, props, coords, metaState, buttonState, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        // MotionEvent.obtain leaves actionButton at 0; a real press reports the pressed button there, and the
        // handler reads it (the upstream test stubbed it with MockK). setActionButton is hidden, so set it reflectively.
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_BUTTON_PRESS) {
            if (buttonState != 0) {
                MotionEvent::class.java.getMethod("setActionButton", Int::class.javaPrimitiveType).invoke(event, buttonState)
            }
        }
        return event
    }

    private class RecordingCallbacks : MouseEventHandler.MouseEventCallbacks {
        var rightClickX = 0f
        var rightClickY = 0f
        var middleClickCount = 0
        var singleClickCount = 0
        var lastAction: InputAction? = null
        var lastWheelAction: InputAction.ScrollWheel? = null

        override fun onSingleClick(view: View) {
            singleClickCount += 1
        }

        override fun onRightClick(view: View, x: Float, y: Float) {
            rightClickX = x
            rightClickY = y
        }

        override fun onMiddleClick(view: View) {
            middleClickCount += 1
        }

        override fun onInputAction(view: View, action: InputAction): Boolean {
            lastAction = action
            if (action is InputAction.ScrollWheel) {
                lastWheelAction = action
            }
            return true
        }
    }
}
