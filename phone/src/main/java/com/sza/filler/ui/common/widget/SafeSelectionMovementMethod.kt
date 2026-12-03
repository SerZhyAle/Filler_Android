package com.sza.filler.ui.common.widget

import android.text.Selection
import android.text.Spannable
import android.text.method.ArrowKeyMovementMethod
import android.view.MotionEvent
import android.widget.TextView
import com.sza.filler.core.logging.AppLog

// Ported from FastMediaSorter (ui/common/widget/SafeSelectionMovementMethod.kt, S2572; FILLER-0084).
// Deliberate differences:
// - logs via AppLog.w instead of Timber.w.

/**
 * Keeps a touch on a programmatically cleared `TextInputEditText` (via `clear_text` end icon) from
 * throwing `IndexOutOfBoundsException` when `ArrowKeyMovementMethod` reads an absent `LAST_TAP_DOWN` span.
 */
class SafeSelectionMovementMethod : ArrowKeyMovementMethod() {

    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean =
        try {
            super.onTouchEvent(widget, buffer, event)
        } catch (e: IndexOutOfBoundsException) {
            AppLog.w(TAG, "Caret restore rejected on a cleared field; collapsing selection to text end", e)
            Selection.setSelection(buffer, buffer.length)
            true
        }

    companion object {
        private const val TAG = "SafeSelectionMovement"
        val INSTANCE = SafeSelectionMovementMethod()
    }
}
