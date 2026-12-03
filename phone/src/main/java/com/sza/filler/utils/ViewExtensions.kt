package com.sza.filler.utils

import android.app.Activity
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Rect
import android.text.TextPaint
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.color.MaterialColors
import com.sza.filler.R
import java.text.BreakIterator
import kotlin.math.ceil

// Ported from FastMediaSorter (utils/ViewExtensions.kt, S1087, S1766, S2667, S4703, S4788; FILLER-0082, FILLER-0084).
// Deliberate differences:
// - carries system-bar inset padding/margin, system-bar icon shade extensions, and widestUnbreakableRunPx();
//   FastMediaSorter's feedback form IME and System Info hint-fitting helpers have no callers here.

/**
 * Returns the status bar height in pixels with a three-tier fallback for OEM Android 8.x (API 26/27)
 * devices where [WindowInsetsCompat.Type.statusBars] may report 0 despite a visible status bar.
 */
@Suppress("DEPRECATION")
fun WindowInsetsCompat.getStatusBarHeightSafe(resources: Resources): Int {
    val fromType = getInsets(WindowInsetsCompat.Type.statusBars()).top
    if (fromType > 0) return fromType
    val fromSystemWindow = systemWindowInsetTop
    if (fromSystemWindow > 0) return fromSystemWindow
    val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
    return if (resourceId > 0) resources.getDimensionPixelSize(resourceId) else 0
}

/**
 * Keep important content and action targets inside system-bar safe bounds while preserving the
 * view's declared XML padding across repeated inset dispatches and configuration changes (S1766).
 */
fun View.applySystemBarInsetPadding(
    applyLeft: Boolean = true,
    applyTop: Boolean = true,
    applyRight: Boolean = true,
    applyBottom: Boolean = true,
    useStatusBarHeightFallback: Boolean = true,
    suspendWhile: (() -> Boolean)? = null,
    onApplied: ((left: Int, top: Int, right: Int, bottom: Int) -> Unit)? = null,
) {
    val base = systemBarInsetBasePadding()
    val baseLeft = base.left
    val baseTop = base.top
    val baseRight = base.right
    val baseBottom = base.bottom

    fun apply(insets: WindowInsetsCompat) {
        val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
        val left = if (applyLeft) maxOf(systemBars.left, cutout.left) else 0
        val top = if (applyTop) {
            val statusBarTop = if (useStatusBarHeightFallback) {
                insets.getStatusBarHeightSafe(resources)
            } else {
                systemBars.top
            }
            maxOf(systemBars.top, cutout.top, statusBarTop)
        } else {
            0
        }
        val right = if (applyRight) maxOf(systemBars.right, cutout.right) else 0
        val bottom = if (applyBottom) maxOf(systemBars.bottom, cutout.bottom) else 0
        updatePadding(
            left = baseLeft + left,
            top = baseTop + top,
            right = baseRight + right,
            bottom = baseBottom + bottom,
        )
        onApplied?.invoke(left, top, right, bottom)
    }

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        if (suspendWhile?.invoke() != true) apply(insets)
        insets
    }
    ViewCompat.getRootWindowInsets(this)?.let(::apply) ?: ViewCompat.requestApplyInsets(this)
}

/**
 * Sets the status and navigation bar icon shade for a screen that does NOT draw behind the bars (S4703).
 */
fun Activity.matchSystemBarIconsToBackground() {
    val background = MaterialColors.getColor(this, android.R.attr.colorBackground, Color.WHITE)
    val darkIcons = MaterialColors.isColorLight(background)
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = darkIcons
        isAppearanceLightNavigationBars = darkIcons
    }
}

/** Sets the status bar icon shade against the primary header drawn behind it. */
fun Activity.matchStatusBarIconsToHeader() {
    val header = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, Color.WHITE)
    WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
        MaterialColors.isColorLight(header)
}

/**
 * Keeps a top-anchored overlay clear of the status bar and the display cutout by growing its top margin.
 */
fun View.applyTopSystemBarInsetMargin() {
    val base = topInsetBaseMargin() ?: return

    fun apply(insets: WindowInsetsCompat) {
        val inset = maxOf(
            insets.getInsets(WindowInsetsCompat.Type.systemBars()).top,
            insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top,
        )
        val params = layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (params.topMargin == base + inset) return
        params.topMargin = base + inset
        layoutParams = params
    }

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        apply(insets)
        insets
    }
    ViewCompat.getRootWindowInsets(this)?.let(::apply) ?: ViewCompat.requestApplyInsets(this)
}

private fun View.topInsetBaseMargin(): Int? {
    val remembered = getTag(R.id.topInsetBaseMargin) as? Int
    val params = layoutParams as? ViewGroup.MarginLayoutParams
    return remembered ?: params?.topMargin?.also { setTag(R.id.topInsetBaseMargin, it) }
}

private fun View.systemBarInsetBasePadding(): Rect {
    val remembered = getTag(R.id.systemBarInsetBasePadding) as? Rect
    if (remembered != null) {
        return remembered
    }
    return Rect(paddingLeft, paddingTop, paddingRight, paddingBottom)
        .also { setTag(R.id.systemBarInsetBasePadding, it) }
}

private fun TextPaint.widestUnbreakableRun(text: CharSequence): Float {
    val source = text.toString()
    val breaker = BreakIterator.getLineInstance().apply { setText(source) }
    var widest = 0f
    var start = breaker.first()
    var end = breaker.next()
    while (end != BreakIterator.DONE) {
        widest = maxOf(widest, measureText(source.substring(start, end).trimEnd()))
        start = end
        end = breaker.next()
    }
    return widest
}

/**
 * The narrowest width the text can wrap into without a word being split, padding included (`S4788`).
 */
fun TextView.widestUnbreakableRunPx(): Int =
    ceil(paint.widestUnbreakableRun(text)).toInt() + compoundPaddingLeft + compoundPaddingRight
