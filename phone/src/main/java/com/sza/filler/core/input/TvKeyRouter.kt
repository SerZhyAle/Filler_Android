package com.sza.filler.core.input

import android.view.InputDevice
import android.view.KeyEvent

// Ported from FastMediaSorter (core/input/TvKeyRouter.kt, S0230, S0289; FILLER-0082).
// Deliberate differences:
// - no javax.inject annotations (this app has no Hilt; FillerApplication holds the instance).

/**
 * Routes raw [KeyEvent]s from every non-gamepad input device into semantic
 * [TvNavAction]s so each Activity only declares *what* to do, not *how* the
 * raw key code maps to that action.
 */
class TvKeyRouter {

    /**
     * Translate [event] into a [TvNavAction], or `null` if the event is not
     * handled by this router (gamepad source, wrong action, unrecognised keycode).
     */
    fun route(event: KeyEvent): TvNavAction? {
        if (event.action != KeyEvent.ACTION_DOWN) return null
        if (event.isFromGamepad()) return null

        return when (event.keyCode) {
            // TAB is INTENTIONALLY not routed: it must remain the conventional
            // focus-traversal key (and SHIFT+TAB the reverse), which is what the
            // Android framework already does by default (S0230).
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvNavAction.Next
            KeyEvent.KEYCODE_DPAD_LEFT -> TvNavAction.Prev

            KeyEvent.KEYCODE_DPAD_UP -> TvNavAction.Up
            KeyEvent.KEYCODE_DPAD_DOWN -> TvNavAction.Down

            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> TvNavAction.Select

            KeyEvent.KEYCODE_BACK -> TvNavAction.Back

            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> TvNavAction.PlayPause

            KeyEvent.KEYCODE_MEDIA_PLAY -> TvNavAction.Play
            KeyEvent.KEYCODE_MEDIA_PAUSE -> TvNavAction.Pause
            KeyEvent.KEYCODE_MEDIA_STOP -> TvNavAction.Stop

            KeyEvent.KEYCODE_MEDIA_NEXT -> TvNavAction.MediaNext
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> TvNavAction.MediaPrev

            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> TvNavAction.FastForward
            KeyEvent.KEYCODE_MEDIA_REWIND -> TvNavAction.Rewind

            KeyEvent.KEYCODE_VOLUME_UP -> TvNavAction.VolumeUp
            KeyEvent.KEYCODE_VOLUME_DOWN -> TvNavAction.VolumeDown
            KeyEvent.KEYCODE_VOLUME_MUTE -> TvNavAction.VolumeMute
            KeyEvent.KEYCODE_MENU -> TvNavAction.Menu
            KeyEvent.KEYCODE_SEARCH -> TvNavAction.Search

            else -> null
        }
    }

    private fun KeyEvent.isFromGamepad(): Boolean {
        val src = source
        return (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }
}
