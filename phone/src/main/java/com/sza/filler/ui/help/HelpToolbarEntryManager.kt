package com.sza.filler.ui.help

import android.content.res.Configuration
import android.os.SystemClock
import android.view.MenuItem
import androidx.core.view.MenuItemCompat
import androidx.fragment.app.FragmentActivity
import com.sza.filler.R
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.ui.common.widget.StandardToolbar

// Ported from FastMediaSorter (ui/common/help/HelpToolbarEntryManager.kt, S4328; FILLER-0087).

/**
 * Installs the `?` action on a [StandardToolbar] screen whose host has no options menu of its own,
 * sets a keyboard-aware tooltip (`Help (F1)` vs `Help`), and debounces opens through [HelpOpenManager].
 */
object HelpToolbarEntryManager {

    fun install(
        toolbar: StandardToolbar,
        activity: FragmentActivity,
        surfaceId: String?,
        uiSurface: UiSurface?,
    ) {
        if (surfaceId == null || !HelpOpenManager.hasHelp(activity, surfaceId)) return
        toolbar.inflateMenu(R.menu.menu_filler_help)
        tintHelpAction(toolbar)
        val hasKeyboard = activity.resources.configuration.keyboard != Configuration.KEYBOARD_NOKEYS
        toolbar.menu.findItem(R.id.action_help)?.let { item ->
            val tooltip = activity.getString(if (hasKeyboard) R.string.help_with_key else R.string.help)
            MenuItemCompat.setTooltipText(item, tooltip)
        }
        var lastOpenAt = 0L
        toolbar.setOnMenuItemClickListener { item: MenuItem ->
            if (item.itemId != R.id.action_help) return@setOnMenuItemClickListener false
            val now = SystemClock.uptimeMillis()
            if (now - lastOpenAt < DOUBLE_TAP_WINDOW_MS) return@setOnMenuItemClickListener true
            lastOpenAt = now
            HelpOpenManager.open(activity, surfaceId, uiSurface)
            true
        }
    }

    fun tintHelpAction(toolbar: StandardToolbar) {
        val tint = toolbar.barIconTint ?: return
        val item = toolbar.menu.findItem(R.id.action_help) ?: return
        MenuItemCompat.setIconTintList(item, tint)
    }

    private const val DOUBLE_TAP_WINDOW_MS = 600L
}
