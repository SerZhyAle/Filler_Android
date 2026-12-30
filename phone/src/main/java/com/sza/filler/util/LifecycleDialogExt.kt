package com.sza.filler.util

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.sza.filler.R
import com.sza.filler.core.ui.DialogAccessibilityHelper
import com.sza.filler.ui.common.dialog.DialogOverflowHelper

// Ported from FastMediaSorter (util/LifecycleDialogExt.kt and util/DestructiveDialogFocus.kt, S1447, S1456, S2276,
// S4051; FILLER-0082). Deliberate differences:
// - no Fragment overloads (this app uses Activity hosts directly);
// - uses android.util.Log instead of Timber;
// - applies DialogAccessibilityHelper.applyInitialFocus alongside focusSafeButtonIfDestructive so every bound
//   dialog gets TalkBack button focus and safe-button default focus on destructive confirmations;
// - applies DialogOverflowHelper.applyTo on shown AlertDialogs so overflowing lists/messages show persistent
//   scroll cues and stacked button bars are not clipped (FILLER-0274).

private const val TAG = "LifecycleDialogExt"

/**
 * Show this builder's dialog and close it automatically when [owner] reaches `ON_DESTROY` (S1447).
 */
fun AlertDialog.Builder.showBoundTo(owner: LifecycleOwner): AlertDialog? {
    val lifecycle = owner.lifecycle
    if (lifecycle.currentState == Lifecycle.State.DESTROYED) return null
    return show().bindTo(owner)
}

/**
 * Show this already-created dialog and close it automatically when [owner] reaches `ON_DESTROY` (S1456).
 */
fun AlertDialog.showBoundTo(owner: LifecycleOwner): AlertDialog? {
    if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) return null
    show()
    return bindTo(owner)
}

/**
 * [showBoundTo] with the owner resolved from [context] by unwrapping the [ContextWrapper] chain.
 */
fun AlertDialog.Builder.showBoundToHost(context: Context): AlertDialog? {
    val owner = context.findLifecycleOwner()
    if (owner == null) {
        Log.w(TAG, "showBoundToHost: no LifecycleOwner behind ${context.javaClass.simpleName}, dialog stays unbound")
        return show().also {
            DialogOverflowHelper.applyTo(it)
            it.focusSafeButtonIfDestructive()
            DialogAccessibilityHelper.applyInitialFocus(it)
        }
    }
    return showBoundTo(owner)
}

/**
 * [showBoundToHost] for a dialog that was already created.
 */
fun AlertDialog.showBoundToHost(context: Context): AlertDialog? {
    val owner = context.findLifecycleOwner()
    if (owner == null) {
        Log.w(TAG, "showBoundToHost: no LifecycleOwner behind ${context.javaClass.simpleName}, dialog stays unbound")
        show()
        DialogOverflowHelper.applyTo(this)
        focusSafeButtonIfDestructive()
        DialogAccessibilityHelper.applyInitialFocus(this)
        return this
    }
    return showBoundTo(owner)
}

/**
 * [showBoundToHost] for a builder of the platform `android.app.AlertDialog`.
 */
fun android.app.AlertDialog.Builder.showBoundToHost(context: Context): android.app.AlertDialog? {
    val owner = context.findLifecycleOwner()
    if (owner == null) {
        Log.w(TAG, "showBoundToHost: no LifecycleOwner behind ${context.javaClass.simpleName}, dialog stays unbound")
        return show().also {
            it.focusSafeButtonIfDestructive()
            DialogAccessibilityHelper.applyInitialFocus(it)
        }
    }
    return if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) null else show().bindTo(owner)
}

/**
 * [showBoundToHost] for an already-created platform `android.app.AlertDialog`.
 */
fun android.app.AlertDialog.showBoundToHost(context: Context): android.app.AlertDialog? {
    val owner = context.findLifecycleOwner()
    if (owner == null) {
        Log.w(TAG, "showBoundToHost: no LifecycleOwner behind ${context.javaClass.simpleName}, dialog stays unbound")
        show()
        focusSafeButtonIfDestructive()
        DialogAccessibilityHelper.applyInitialFocus(this)
        return this
    }
    return if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) {
        null
    } else {
        show()
        bindTo(owner)
    }
}

/**
 * S2276: [showBoundTo] for a generic created [Dialog] (such as `TimePickerDialog`).
 */
fun <T : Dialog> T.showBoundTo(owner: LifecycleOwner): T? {
    if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) return null
    show()
    return bindTo(owner)
}

/**
 * S2276: [showBoundToHost] for a generic created [Dialog].
 */
fun <T : Dialog> T.showBoundToHost(context: Context): T? {
    val owner = context.findLifecycleOwner()
    if (owner == null) {
        Log.w(TAG, "showBoundToHost: no LifecycleOwner behind ${context.javaClass.simpleName}, dialog stays unbound")
        show()
        focusSafeButtonIfDestructive()
        DialogAccessibilityHelper.applyInitialFocus(this)
        return this
    }
    return showBoundTo(owner)
}

internal fun Context.findLifecycleOwner(): LifecycleOwner? {
    var current: Context? = this
    while (current != null) {
        if (current is LifecycleOwner) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

internal fun <T : Dialog> T.bindTo(owner: LifecycleOwner): T {
    if (this is AlertDialog) {
        DialogOverflowHelper.applyTo(this)
    }
    focusSafeButtonIfDestructive()
    DialogAccessibilityHelper.applyInitialFocus(this)
    val lifecycle = owner.lifecycle
    lifecycle.addObserver(
        object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (isShowing) dismiss()
                owner.lifecycle.removeObserver(this)
            }
        },
    )
    return this
}

/**
 * Owner rule (S4051): a destructive confirmation opens with its default focus on the safe button, so
 * a stray Enter or D-pad centre cancels instead of deleting.
 */
internal fun Dialog.focusSafeButtonIfDestructive() {
    if (!isDestructiveTheme()) return
    val safeButton = when (this) {
        is AlertDialog -> getButton(AlertDialog.BUTTON_NEGATIVE)
        is android.app.AlertDialog -> getButton(android.app.AlertDialog.BUTTON_NEGATIVE)
        else -> null
    }
    if (safeButton != null && safeButton.visibility == View.VISIBLE) {
        safeButton.makeDefaultFocus()
    }
}

/**
 * Non-destructive confirmation dialogs (such as permission explanations) open with default focus on
 * the positive CTA so TV and D-pad users see an immediate action without an initial arrow press.
 */
internal fun AlertDialog.focusPositiveButtonByDefault() {
    val positive = getButton(AlertDialog.BUTTON_POSITIVE)
    if (positive != null && positive.visibility == View.VISIBLE) {
        positive.makeDefaultFocus()
        positive.post {
            if (isShowing && positive.visibility == View.VISIBLE && !positive.isInTouchMode) {
                positive.requestFocus()
            }
        }
    }
}

private fun Dialog.isDestructiveTheme(): Boolean {
    val value = TypedValue()
    return context.theme.resolveAttribute(R.attr.dialogDestructive, value, true) &&
        value.type == TypedValue.TYPE_INT_BOOLEAN &&
        value.data != 0
}

private fun View.makeDefaultFocus() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        isFocusedByDefault = true
    }
    if (!isInTouchMode) {
        requestFocus()
    }
}
