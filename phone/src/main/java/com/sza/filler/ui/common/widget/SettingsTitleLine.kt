package com.sza.filler.ui.common.widget

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

// Ported from FastMediaSorter (ui/common/widget/SettingsTitleLine.kt, S4711; FILLER-0084).

/**
 * Horizontal line holding a settings row caption and fixed-size glyphs beside it.
 * Caps the caption's `LayoutParams.width` before `super.onMeasure` so long labels wrap instead of
 * pushing trailing icons off the row.
 */
class SettingsTitleLine @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val caption = firstCaption()
        if (caption != null && orientation == HORIZONTAL) {
            capCaption(caption, widthMeasureSpec)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun firstCaption(): TextView? {
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child is TextView && child.visibility != View.GONE) return child
        }
        return null
    }

    private fun capCaption(caption: TextView, widthMeasureSpec: Int) {
        val params = caption.layoutParams as LayoutParams
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            params.width = LayoutParams.WRAP_CONTENT
            return
        }
        val unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        var available = MeasureSpec.getSize(widthMeasureSpec) - paddingStart - paddingEnd -
            params.marginStart - params.marginEnd
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val childParams = child.layoutParams as LayoutParams
            val skip = child === caption || child.visibility == View.GONE || childParams.weight > 0f
            if (!skip) available -= fixedWidth(child, childParams, unbounded)
        }
        caption.measure(unbounded, unbounded)
        val natural = caption.measuredWidth
        params.width = LayoutParams.WRAP_CONTENT
        if (natural > available) {
            params.width = available.coerceAtLeast(0)
        }
    }

    private fun fixedWidth(child: View, params: LayoutParams, unbounded: Int): Int {
        val width = if (params.width >= 0) {
            params.width
        } else {
            child.measure(unbounded, unbounded)
            child.measuredWidth
        }
        return width + params.marginStart + params.marginEnd
    }
}
