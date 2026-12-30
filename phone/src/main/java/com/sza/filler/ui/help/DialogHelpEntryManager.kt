package com.sza.filler.ui.help

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.annotation.IdRes
import androidx.appcompat.widget.TooltipCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import com.sza.filler.R
import com.sza.filler.databinding.ViewDialogHelpButtonBinding
import com.sza.filler.ui.common.input.UiSurface

// Ported from FastMediaSorter (ui/common/help/DialogHelpEntryManager.kt, CONTEXT-HELP 0.2 items A & E; FILLER-0087).
// Deliberate difference (FILLER-0266): omits "(F1)" from the dialog help accessibility label and tooltip unless a
// hardware keyboard (QWERTY or 12-key) is attached.

/**
 * The help of a dialog (`CONTEXT-HELP` 0.2 items A and E): F1 and the `?` of the title row
 * open the help the map gives the dialog's own surface id - the parent's page + `#anchor`
 * for an `inherit` row.
 */
object DialogHelpEntryManager {

    /** [explicitId] when given, else the class name of the [DialogFragment] that owns [dialog], else null. */
    fun surfaceIdOf(dialog: Dialog, explicitId: String?): String? =
        explicitId ?: activityOf(dialog.context)?.supportFragmentManager
            ?.let { ownerOf(dialog, it) }?.javaClass?.simpleName

    /** Opens the help of [surfaceId] and returns true, or returns false and opens nothing. */
    fun openHelp(dialog: Dialog, surfaceId: String?): Boolean {
        val activity = activityOf(dialog.context)
        if (surfaceId == null || activity == null) return false
        return HelpOpenManager.openIfPresent(activity, surfaceId, UiSurface.DIALOG)
    }

    /**
     * Shows the `?` of a shown [dialog] when [surfaceId] has a page: the `btnDialogHelp` slot of the
     * dialog's own layout, else a button appended to the platform title row of a titled builder dialog.
     */
    fun installButton(dialog: Dialog, surfaceId: String?) {
        val decor = dialog.window?.peekDecorView() ?: return
        val available = surfaceId != null && HelpOpenManager.hasHelp(dialog.context, surfaceId)
        val button = decor.findHostView(R.id.btnDialogHelp) ?: if (available) appendToTitleRow(decor) else null
        button ?: return
        applyHelpAccessibilityLabel(button, dialog.context)
        button.visibility = if (available) View.VISIBLE else View.GONE
        val open = debouncedOpener(dialog, surfaceId)
        button.setOnClickListener { open() }
    }

    /** Returns `Help (F1)` only when a hardware keyboard is attached; plain `Help` otherwise (FILLER-0266). */
    internal fun resolveHelpLabel(context: Context): String {
        val keyboard = context.resources.configuration.keyboard
        val hasHardwareKeyboard = keyboard == Configuration.KEYBOARD_QWERTY || keyboard == Configuration.KEYBOARD_12KEY
        return context.getString(if (hasHardwareKeyboard) R.string.help_with_key else R.string.help)
    }

    /** Sets both contentDescription and API-24-compatible tooltip on a dialog help button (FILLER-0266). */
    internal fun applyHelpAccessibilityLabel(button: View, context: Context) {
        val label = resolveHelpLabel(context)
        button.contentDescription = label
        TooltipCompat.setTooltipText(button, label)
    }

    /** [openHelp] behind a short double-tap guard so rapid taps cannot launch two viewer instances. */
    fun debouncedOpener(dialog: Dialog, surfaceId: String?): () -> Unit {
        var lastOpenAt = 0L
        return {
            val now = SystemClock.uptimeMillis()
            if (now - lastOpenAt >= DOUBLE_TAP_WINDOW_MS) {
                lastOpenAt = now
                openHelp(dialog, surfaceId)
            }
        }
    }

    /**
     * For a shown dialog that does not use its own key listener: installs the `?` button plus an
     * F1 key listener.
     */
    fun attach(dialog: Dialog, surfaceId: String?) {
        installButton(dialog, surfaceId)
        if (surfaceId == null || !HelpOpenManager.hasHelp(dialog.context, surfaceId)) return
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_F1 && event.action == KeyEvent.ACTION_UP) openHelp(dialog, surfaceId)
            keyCode == KeyEvent.KEYCODE_F1
        }
    }

    /** Dialog contexts are usually theme wrappers around the activity, never the activity itself. */
    fun activityOf(context: Context): FragmentActivity? {
        var current: Context? = context
        while (current != null && current !is FragmentActivity) {
            current = (current as? ContextWrapper)?.baseContext
        }
        return current as? FragmentActivity
    }

    private fun ownerOf(dialog: Dialog, manager: FragmentManager): DialogFragment? =
        manager.fragments.firstNotNullOfOrNull { fragment ->
            (fragment as? DialogFragment)?.takeIf { it.dialog === dialog }
                ?: ownerOf(dialog, fragment.childFragmentManager)
        }

    // The platform title row is a horizontal LinearLayout whose title is match_parent: without a weight
    // the appended button would get no width.
    private fun appendToTitleRow(decor: View): View? {
        val row = decor.findHostView(androidx.appcompat.R.id.title_template) as? LinearLayout
        val usable = row != null && row.orientation == LinearLayout.HORIZONTAL && row.isTitleShown()
        if (!usable) return null
        row.findHostView(androidx.appcompat.R.id.alertTitle)?.let { title ->
            title.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
        }
        return ViewDialogHelpButtonBinding.inflate(LayoutInflater.from(row.context), row, true).root
    }

    private fun View.findHostView(@IdRes id: Int): View? = findViewById(id)

    private fun View.isTitleShown(): Boolean =
        visibility == View.VISIBLE && (parent as? View)?.visibility == View.VISIBLE

    private const val DOUBLE_TAP_WINDOW_MS = 600L
}
