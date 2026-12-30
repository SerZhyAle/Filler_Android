package com.sza.filler.ui.common

import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.sign

// Ported from FastMediaSorter (ui/common/ActivityMouseDispatchHelper.kt, S0289; FILLER-0082, FILLER-0118).
// Deliberate difference: omits the ViewPager2 branch in findBoundedScrollTarget/takesBoundedScroll because
// Filler's phone module does not depend on androidx.viewpager2 and has no pager screens.

/**
 * Activity-level bridge around [MouseEventHandler].
 *
 * Keeps the default mouse contract small and conservative:
 * - wheel is routed only when the Activity provides an explicit scroll target,
 *   or when the currently-focused view or one of its ancestors is scrollable;
 * - right-click / back / forward fall back to Activity hooks;
 * - screen-specific surfaces can override the hooks in BaseActivity descendants
 *   without re-implementing mouse parsing.
 */
class ActivityMouseDispatchHelper(
    private val rootViewProvider: () -> View?,
    private val focusedViewProvider: () -> View?,
    private val scrollTargetProvider: () -> View?,
    private val onContextClick: (View, Float, Float) -> Unit,
    private val onMiddleClick: (View) -> Unit,
    private val onNavigateBack: (View) -> Unit,
    private val onNavigateForward: (View) -> Unit,
) {

    private val mouseHandler = MouseEventHandler(
        consumePrimaryClick = false,
        callbacks = object : MouseEventHandler.MouseEventCallbacks {
            override fun onRightClick(view: View, x: Float, y: Float) {
                resolveInteractionTarget()?.let { onContextClick(it, x, y) }
            }

            override fun onMiddleClick(view: View) {
                resolveInteractionTarget()?.let(onMiddleClick)
            }

            override fun onScrollWheel(
                view: View,
                deltaY: Float,
                deltaX: Float,
                withShift: Boolean,
                withCtrl: Boolean,
            ) {
                val scrollFactor = view.context.resources.displayMetrics.density * 64f
                val dx = (-deltaX * scrollFactor).toInt()
                val dy = (-deltaY * scrollFactor).toInt()
                resolveScrollTarget(dx, dy)?.scrollBy(dx, dy)
            }

            override fun onNavigateBack(view: View) {
                resolveInteractionTarget()?.let(onNavigateBack)
            }

            override fun onNavigateForward(view: View) {
                resolveInteractionTarget()?.let(onNavigateForward)
            }
        },
    )

    fun handleTouchEvent(event: MotionEvent?): Boolean {
        val root = rootViewProvider() ?: return false
        val inputEvent = event ?: return false
        return mouseHandler.handleMotionEvent(root, inputEvent)
    }

    fun handleGenericMotionEvent(event: MotionEvent?): Boolean {
        val root = rootViewProvider() ?: return false
        val inputEvent = event ?: return false
        return mouseHandler.handleGenericMotionEvent(root, inputEvent)
    }

    private fun resolveInteractionTarget(): View? = focusedViewProvider() ?: rootViewProvider()

    private fun resolveScrollTarget(dx: Int, dy: Int): View? {
        val explicitTarget = scrollTargetProvider()?.let { findBoundedScrollTarget(it, dx, dy) }
        // No usable explicit target: take the focused view, else its nearest ancestor that can
        // scroll. Without this, a mouse-only user on a long form cannot wheel-scroll to a field or
        // the Save button when focus sits on a non-scrollable child. S0289.
        return explicitTarget ?: generateSequence(focusedViewProvider()) { it.parent as? View }
            .firstOrNull { takesBoundedScroll(it, dx, dy) }
    }
}

/**
 * The view at or under [view] that can take this delta and stop at its own content bounds, or null.
 * `View.scrollBy` is clamped only by containers that override it; on any other view it shifts the
 * whole content off screen.
 */
fun findBoundedScrollTarget(view: View, dx: Int, dy: Int): View? {
    if (takesBoundedScroll(view, dx, dy)) return view
    val candidates = if (view is ViewGroup) view.children.filter { it.isVisible } else emptySequence()
    return candidates.firstNotNullOfOrNull { findBoundedScrollTarget(it, dx, dy) }
}

private fun takesBoundedScroll(view: View, dx: Int, dy: Int): Boolean {
    val clampsOwnScroll = when (view) {
        is ScrollView, is NestedScrollView, is HorizontalScrollView, is WebView, is RecyclerView -> true
        else -> false
    }
    val vertical = dy != 0 && view.canScrollVertically(dy.sign)
    val horizontal = dx != 0 && view.canScrollHorizontally(dx.sign)
    return clampsOwnScroll && (vertical || horizontal)
}
