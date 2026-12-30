package com.sza.filler.ui.filler

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors

// New in this app (FILLER-0114). The slim bar of the main screen: the whole width is the storage's capacity, left to
// right it shows what is already used, what the fill would write, and what stays free for the system.

/** How a storage's capacity divides before a run; the three parts add up to [total] or less. */
data class GaugeSegments(val total: Long, val used: Long, val fill: Long, val kept: Long) {
    companion object {
        /**
         * Null when the bar cannot be drawn honestly: a capacity or free space that was not measured, or no capacity.
         * Free space above the capacity (a stale read) is clamped to it, and a reserve above the free space leaves
         * nothing to fill. When [fillLimitBytes] is set, [fill] reflects the capped amount (or 0 for an invalid
         * empty/zero custom amount) and [kept] covers all remaining free space (FILLER-0223).
         */
        fun of(
            totalBytes: Long?,
            availableBytes: Long?,
            reserveBytes: Long,
            fillLimitBytes: Long? = null,
        ): GaugeSegments? {
            if (totalBytes == null || availableBytes == null || totalBytes <= 0) return null
            val free = availableBytes.coerceIn(0, totalBytes)
            val minKept = reserveBytes.coerceIn(0, free)
            val maxFill = free - minKept
            val fill = when {
                fillLimitBytes == null -> maxFill
                fillLimitBytes <= 0L -> 0L
                else -> minOf(fillLimitBytes, maxFill)
            }
            return GaugeSegments(total = totalBytes, used = totalBytes - free, fill = fill, kept = free - fill)
        }
    }
}

/**
 * Computes `[usedLeft, usedRight, fillLeft, fillRight, keptLeft, keptRight]` for [parts] across [width].
 * In RTL layouts segments run right-to-left (`used` on the right, then `fill`, then `kept` on the left)
 * so the bar matches the RTL legend and reserve slider below it.
 */
internal fun computeGaugeSegmentEdges(
    parts: GaugeSegments,
    width: Float,
    isRtl: Boolean,
    out: FloatArray,
) {
    val usedWidth = width * parts.used / parts.total
    val fillWidth = width * parts.fill / parts.total
    val keptWidth = width * parts.kept / parts.total
    if (isRtl) {
        val usedLeft = width - usedWidth
        val fillLeft = usedLeft - fillWidth
        val keptLeft = fillLeft - keptWidth
        out[0] = usedLeft
        out[1] = width
        out[2] = fillLeft
        out[3] = usedLeft
        out[4] = keptLeft
        out[5] = fillLeft
    } else {
        val usedRight = usedWidth
        val fillRight = usedRight + fillWidth
        val keptRight = fillRight + keptWidth
        out[0] = 0f
        out[1] = usedRight
        out[2] = usedRight
        out[3] = fillRight
        out[4] = fillRight
        out[5] = keptRight
    }
}

/** Draws [GaugeSegments] as three coloured parts on a rounded track; draws nothing until segments are set. */
class StorageGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val bounds = RectF()
    private val segmentEdges = FloatArray(6)
    private var segments: GaugeSegments? = null

    private val trackColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceVariant, Color.GRAY)
    val usedColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutline, Color.GRAY)
    val fillColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, Color.GRAY)
    val keptColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiary, Color.GRAY)

    fun setSegments(value: GaugeSegments?) {
        if (segments == value) return
        segments = value
        invalidate()
    }

    override fun onRtlPropertiesChanged(layoutDirection: Int) {
        super.onRtlPropertiesChanged(layoutDirection)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val parts = segments ?: return
        val width = width.toFloat()
        val height = height.toFloat()
        if (width <= 0f || height <= 0f) return
        bounds.set(0f, 0f, width, height)
        clip.reset()
        clip.addRoundRect(bounds, height / 2, height / 2, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        paint.color = trackColor
        canvas.drawRect(bounds, paint)
        computeGaugeSegmentEdges(parts, width, layoutDirection == LAYOUT_DIRECTION_RTL, segmentEdges)
        drawPart(canvas, segmentEdges[0], segmentEdges[1], height, usedColor)
        drawPart(canvas, segmentEdges[2], segmentEdges[3], height, fillColor)
        drawPart(canvas, segmentEdges[4], segmentEdges[5], height, keptColor)
        canvas.restore()
    }

    private fun drawPart(canvas: Canvas, left: Float, right: Float, height: Float, color: Int) {
        if (right <= left) return
        paint.color = color
        canvas.drawRect(left, 0f, right, height, paint)
    }
}
