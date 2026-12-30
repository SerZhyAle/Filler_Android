package com.sza.filler.ui.common.input

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

// Ported from FastMediaSorter (ui/common/input/FocusTargetResolver.kt, S0504, S0506; FILLER-0082).

/**
 * Guards against the "D-pad / keyboard focus parks on a scrollable container" bug class
 * (S0504, generalising the S0289 WelcomeActivity fix).
 *
 * When initial focus is requested on a non-touch input device, a screen may hand back a paged or
 * scrollable container (`ViewPager2`, `ScrollView` / `NestedScrollView`, or a container `ViewGroup`).
 * This resolver redirects such a target to the first real focusable control inside it.
 *
 * Intentionally left alone: a `RecyclerView` that already delegates focus to its bound items
 * (`descendantFocusability == FOCUS_AFTER_DESCENDANTS` with at least one child).
 */
object FocusTargetResolver {

    /**
     * @return the first real focusable leaf inside [view] if [view] is a container that would
     * otherwise trap focus, [view] itself if it is already a valid target, or null if [view] is null.
     */
    fun resolveToLeafFocusable(view: View?): View? {
        if (view == null) return null
        if (view !is ViewGroup) return view
        if (view is RecyclerView &&
            view.descendantFocusability == ViewGroup.FOCUS_AFTER_DESCENDANTS &&
            view.childCount > 0
        ) {
            return view
        }
        // A clickable list row or card is a target of its own: redirecting to its child would put
        // D-pad focus on the overflow button, and OK would open the menu instead of the item. Limited
        // to list items so a clickable screen root or fragment host still gets redirected.
        if (view.parent is RecyclerView && view.isFocusable && view.isClickable) return view

        val candidates = ArrayList<View>()
        view.addFocusables(candidates, View.FOCUS_FORWARD, View.FOCUSABLES_ALL)
        val focusable = candidates.filter {
            it !== view && it.isFocusable && it.visibility == View.VISIBLE
        }

        return focusable.firstOrNull { !isScrollContainer(it) && it !is EditText }
            ?: focusable.firstOrNull { !isScrollContainer(it) }
            ?: focusable.firstOrNull()
            ?: view
    }

    /**
     * @return true when a directional key landing on [view] would be wasted because focus is parked
     * on a trapping container (or nowhere).
     */
    fun isFocusTrapContainer(view: View?): Boolean {
        if (view == null) return true
        val leaf = resolveToLeafFocusable(view)
        return leaf != null && leaf !== view
    }

    private fun isScrollContainer(view: View): Boolean =
        view is RecyclerView ||
            view is ViewPager2 ||
            view is ScrollView ||
            view is NestedScrollView
}
