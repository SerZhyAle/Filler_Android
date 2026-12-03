package com.sza.filler.ui.common.widget

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

// Ported from FastMediaSorter (ui/common/widget/MaxHeightLinearLayout.kt; FILLER-0084).

/**
 * A [LinearLayout] that caps its measured height at [maxHeightPx] and/or [maxHeightFraction] of the
 * offered height. Below the cap it shrinks to content; above it, scrollable children scroll inside.
 */
class MaxHeightLinearLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    var maxHeightPx: Int = 0
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    var maxHeightFraction: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var heightSpec = heightMeasureSpec
        if (maxHeightPx > 0 || maxHeightFraction > 0f) {
            val mode = MeasureSpec.getMode(heightMeasureSpec)
            val size = MeasureSpec.getSize(heightMeasureSpec)
            var cap = if (mode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else size
            if (maxHeightPx > 0) cap = minOf(cap, maxHeightPx)
            if (maxHeightFraction > 0f && mode != MeasureSpec.UNSPECIFIED) {
                cap = minOf(cap, (size * maxHeightFraction).toInt())
            }
            if (cap != Int.MAX_VALUE) {
                heightSpec = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST)
            }
        }
        super.onMeasure(widthMeasureSpec, heightSpec)
    }
}
