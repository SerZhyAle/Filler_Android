package com.sza.filler.ui.common.backgroundop

import android.view.Gravity
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.sza.filler.R
import com.sza.filler.utils.applySystemBarInsetPadding
import com.sza.filler.utils.collectOnLifecycle

// Ported from FastMediaSorter (ui/common/backgroundop/BackgroundOperationBarAttachManager.kt, S1398; FILLER-0082).
// Deliberate differences:
// - wraps BackgroundOperationBarView in a bottom-aligned FrameLayout container with system-bar bottom
//   inset padding and horizontal spacing so its interactive Stop button clears the navigation bar.

/**
 * Lays the background-operation bar over a screen's content root and feeds it from
 * [BackgroundOperationTrackManager].
 */
class BackgroundOperationBarAttachManager(
    private val activity: AppCompatActivity,
    private val trackManager: BackgroundOperationTrackManager,
) {

    fun attach(): BackgroundOperationBarView? {
        val contentRoot = activity.findViewById<FrameLayout>(android.R.id.content) ?: return null
        val margin = activity.resources.getDimensionPixelSize(R.dimen.filler_spacing_12)
        val host = FrameLayout(activity).apply {
            setPadding(margin, 0, margin, margin)
            applySystemBarInsetPadding(
                applyLeft = true,
                applyTop = false,
                applyRight = true,
                applyBottom = true,
                useStatusBarHeightFallback = false,
            )
        }
        val barView = BackgroundOperationBarView(activity).apply {
            onStopClick = { trackManager.stopActiveRun() }
            render(BackgroundOperationBarState.Hidden)
        }
        host.addView(
            barView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        contentRoot.addView(
            host,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        activity.collectOnLifecycle(trackManager.barState()) { barView.render(it) }
        return barView
    }
}
