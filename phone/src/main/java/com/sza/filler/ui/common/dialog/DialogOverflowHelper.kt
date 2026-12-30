package com.sza.filler.ui.common.dialog

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import com.sza.filler.R

/**
 * Ensures overflowing alert dialogs show persistent vertical scroll cues and prevents
 * `AlertDialogLayout` from clamping stacked action bars when body content overflows at
 * compact widths or large font scales (FILLER-0274).
 */
object DialogOverflowHelper {

    private const val MAX_BUTTON_PANEL_ADJUSTMENTS = 2

    fun applyTo(dialog: AlertDialog) {
        val fadeLengthPx = dialog.context.resources.getDimensionPixelSize(R.dimen.scroll_fade_length)
        enablePersistentScrollCue(dialog.listView, fadeLengthPx)
        enablePersistentScrollCue(dialog.findViewById(androidx.appcompat.R.id.scrollView), fadeLengthPx)
        enablePersistentScrollCue(dialog.findViewById(androidx.appcompat.R.id.buttonPanel), fadeLengthPx)
        preserveButtonPanelHeight(dialog)
    }

    fun enablePersistentScrollCue(view: View?, fadeLengthPx: Int) {
        if (view == null) return
        // Only a view inflated with scrollbars owns a scrollbar drawable. Asking any other view for a persistent
        // bar makes the framework draw a null one and crash (FILLER-0145): such a view keeps the fading edge and
        // the scroll indicators alone.
        if (view.isVerticalScrollBarEnabled) view.isScrollbarFadingEnabled = false
        view.isVerticalFadingEdgeEnabled = true
        view.setFadingEdgeLength(fadeLengthPx)
        view.scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        view.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        ViewCompat.setScrollIndicators(
            view,
            ViewCompat.SCROLL_INDICATOR_TOP or ViewCompat.SCROLL_INDICATOR_BOTTOM,
            ViewCompat.SCROLL_INDICATOR_TOP or ViewCompat.SCROLL_INDICATOR_BOTTOM,
        )
    }

    private fun preserveButtonPanelHeight(dialog: AlertDialog) {
        val parentPanel = dialog.findViewById<ViewGroup>(androidx.appcompat.R.id.parentPanel) ?: return
        val buttonPanel = dialog.findViewById<ViewGroup>(androidx.appcompat.R.id.buttonPanel) ?: return
        val topPanel = dialog.findViewById<View>(androidx.appcompat.R.id.topPanel)
        val baseMinHeight = buttonPanel.minimumHeight
        val minMiddleHeightPx = dialog.context.resources.getDimensionPixelSize(R.dimen.token_touch_target_min) * 2
        var adjustments = 0

        val preDrawListener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val buttonBar = buttonPanel.getChildAt(0) ?: return true
                if (parentPanel.height <= 0 || buttonPanel.visibility != View.VISIBLE) return true
                val neededHeight = buttonBar.measuredHeight + buttonPanel.paddingTop + buttonPanel.paddingBottom
                if (neededHeight <= buttonPanel.height) return true
                val topHeight = if (topPanel != null && topPanel.visibility == View.VISIBLE) topPanel.height else 0
                val hasMiddle = hasVisibleMiddlePanel(parentPanel)
                val maxAllowed = (parentPanel.height - topHeight - if (hasMiddle) minMiddleHeightPx else 0)
                    .coerceAtLeast(baseMinHeight)
                val targetMinHeight = minOf(neededHeight, maxAllowed)
                if (targetMinHeight > buttonPanel.minimumHeight && adjustments < MAX_BUTTON_PANEL_ADJUSTMENTS) {
                    adjustments++
                    buttonPanel.minimumHeight = targetMinHeight
                    parentPanel.requestLayout()
                    return false
                }
                return true
            }
        }

        parentPanel.viewTreeObserver.addOnPreDrawListener(preDrawListener)
        parentPanel.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit

                override fun onViewDetachedFromWindow(v: View) {
                    if (v.viewTreeObserver.isAlive) {
                        v.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
                    }
                    v.removeOnAttachStateChangeListener(this)
                }
            },
        )
    }

    private fun hasVisibleMiddlePanel(parentPanel: ViewGroup): Boolean {
        val contentPanel = parentPanel.findViewById<View>(androidx.appcompat.R.id.contentPanel)
        val customPanel = parentPanel.findViewById<View>(androidx.appcompat.R.id.customPanel)
        return (contentPanel != null && contentPanel.visibility == View.VISIBLE) ||
            (customPanel != null && customPanel.visibility == View.VISIBLE)
    }
}
