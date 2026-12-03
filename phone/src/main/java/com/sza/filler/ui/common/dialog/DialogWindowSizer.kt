package com.sza.filler.ui.common.dialog

import android.app.Dialog
import android.content.res.Resources
import android.view.ViewGroup
import com.sza.filler.R

// Ported from FastMediaSorter (ui/common/dialog/DialogWindowSizer.kt, S3242, S4846; FILLER-0085).

/**
 * Single source of truth for a floating dialog's window width, clamped between
 * `@dimen/dialog_min_width` and `@dimen/dialog_max_width`.
 */
object DialogWindowSizer {

    /**
     * Resolves the dialog window width in pixels for the current screen width, clamped to the
     * shared min/max bounds so a phone in landscape does not stretch a dialog edge to edge and a
     * narrow screen does not shrink it below a usable minimum.
     */
    fun resolveWidthPx(resources: Resources, wide: Boolean = false): Int {
        val minWidth = resources.getDimensionPixelSize(R.dimen.dialog_min_width)
        val sharedMaxWidth = resources.getDimensionPixelSize(R.dimen.dialog_max_width)
        val maxWidth = if (wide) {
            maxOf(sharedMaxWidth, resources.getDimensionPixelSize(R.dimen.dialog_wide_max_width))
        } else {
            sharedMaxWidth
        }
        val screenWidth = resources.displayMetrics.widthPixels
        return screenWidth.coerceIn(minWidth, maxWidth)
    }

    /** Applies the shared width; callers may supply a height already bounded by system insets. */
    fun applyTo(dialog: Dialog, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT, wide: Boolean = false) {
        val window = dialog.window ?: return
        window.setLayout(resolveWidthPx(dialog.context.resources, wide), height)
    }
}
