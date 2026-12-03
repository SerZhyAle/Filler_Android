package com.sza.filler.core.ui

import android.app.Dialog
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo

// Ported from FastMediaSorter (core/ui/DialogAccessibilityHelper.kt, S0230; FILLER-0082).
// Deliberate differences:
// - uses android.util.Log instead of Timber.

/**
 * Moves the TalkBack cursor onto the first interactive element of a dialog
 * [DEFAULT_DELAY_MS] after `show()`, so TalkBack lands on a meaningful control
 * rather than on the dialog window root.
 */
object DialogAccessibilityHelper {

    /** Default focus-post delay. Matches Microsoft Mobile Engineering accessibility-guide recipe. */
    const val DEFAULT_DELAY_MS = 100L

    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Schedule TalkBack initial focus on [dialog]'s most-meaningful button.
     */
    fun applyInitialFocus(
        dialog: Dialog,
        postDelayMs: Long = DEFAULT_DELAY_MS,
    ) {
        mainHandler.postDelayed({
            if (!dialog.isShowing) return@postDelayed
            val target = pickTarget(dialog) ?: run {
                Log.d(TAG, "no a11y target on ${dialog::class.simpleName}")
                return@postDelayed
            }
            target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }, postDelayMs)
    }

    private fun pickTarget(dialog: Dialog): View? {
        when (dialog) {
            is androidx.appcompat.app.AlertDialog -> {
                listOf(
                    androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE,
                    androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL,
                    androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE,
                ).forEach { which ->
                    val btn = runCatching { dialog.getButton(which) }.getOrNull()
                    if (btn != null && btn.visibility == View.VISIBLE) return btn
                }
            }
            is android.app.AlertDialog -> {
                listOf(
                    android.app.AlertDialog.BUTTON_POSITIVE,
                    android.app.AlertDialog.BUTTON_NEUTRAL,
                    android.app.AlertDialog.BUTTON_NEGATIVE,
                ).forEach { which ->
                    val btn = runCatching { dialog.getButton(which) }.getOrNull()
                    if (btn != null && btn.visibility == View.VISIBLE) return btn
                }
            }
        }
        val root = dialog.window?.decorView ?: return null
        return firstFocusableLeaf(root)
    }

    private fun firstFocusableLeaf(view: View): View? {
        if (view.isImportantForAccessibility && view.isFocusable && view.visibility == View.VISIBLE) {
            return view
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val candidate = firstFocusableLeaf(view.getChildAt(i)) ?: continue
                return candidate
            }
        }
        return null
    }

    private const val TAG = "DialogA11yHelper"
}
