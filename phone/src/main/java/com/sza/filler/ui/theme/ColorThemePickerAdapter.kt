package com.sza.filler.ui.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import com.sza.filler.R
import kotlin.math.roundToInt

/**
 * Rows of the colour theme picker (FILLER-0256): a preview swatch, the theme name and the radio mark.
 * [labels] follow the order of [ColorThemePrefs.ALL_MODES].
 */
class ColorThemePickerAdapter(context: Context, labels: Array<String>) :
    ArrayAdapter<String>(context, R.layout.item_color_theme, labels) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = super.getView(position, convertView, parent) as TextView
        val mode = ColorThemePrefs.ALL_MODES.getOrElse(position) { ColorThemePrefs.DEFAULT }
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(swatchFor(mode), null, null, null)
        return view
    }

    private fun swatchFor(mode: String): Drawable {
        val (start, end) = when (mode) {
            "LIGHT" -> LIGHT to LIGHT
            "DARK" -> DARK to DARK
            "DARK_GREEN" -> pair(R.color.theme_dark_green_background, R.color.theme_dark_green_primary)
            "DARK_BLUE" -> pair(R.color.theme_dark_blue_background, R.color.theme_dark_blue_primary)
            "DARK_RED" -> pair(R.color.theme_dark_red_background, R.color.theme_dark_red_primary)
            "LIGHT_GREEN" -> pair(R.color.theme_light_green_background, R.color.theme_light_green_primary)
            "LIGHT_BLUE" -> pair(R.color.theme_light_blue_background, R.color.theme_light_blue_primary)
            "LIGHT_RED" -> pair(R.color.theme_light_red_background, R.color.theme_light_red_primary)
            else -> LIGHT to DARK
        }
        val metrics = context.resources.displayMetrics
        fun px(dp: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, metrics)
        return SwatchDrawable(
            start = color(start.background) to color(start.accent),
            end = color(end.background) to color(end.accent),
            outline = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutline, 0),
            sizePx = px(SWATCH_DP).roundToInt(),
            strokePx = px(STROKE_DP),
        )
    }

    private fun color(@ColorRes id: Int): Int = ContextCompat.getColor(context, id)

    private data class Swatch(@ColorRes val background: Int, @ColorRes val accent: Int)

    private fun pair(@ColorRes background: Int, @ColorRes accent: Int): Pair<Swatch, Swatch> =
        Swatch(background, accent).let { it to it }

    /** A disc of the theme background with an accent dot; the two halves differ for the automatic theme. */
    private class SwatchDrawable(
        private val start: Pair<Int, Int>,
        private val end: Pair<Int, Int>,
        private val outline: Int,
        private val sizePx: Int,
        private val strokePx: Float,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun draw(canvas: Canvas) {
            val disc = RectF(bounds).apply { inset(strokePx / 2, strokePx / 2) }
            val dot = RectF(disc).apply { inset(disc.width() / 4, disc.height() / 4) }
            paint.style = Paint.Style.FILL
            paint.color = start.first
            canvas.drawArc(disc, 90f, 180f, true, paint)
            paint.color = end.first
            canvas.drawArc(disc, 270f, 180f, true, paint)
            paint.color = start.second
            canvas.drawArc(dot, 90f, 180f, true, paint)
            paint.color = end.second
            canvas.drawArc(dot, 270f, 180f, true, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokePx
            paint.color = outline
            canvas.drawOval(disc, paint)
        }

        override fun getIntrinsicWidth(): Int = sizePx

        override fun getIntrinsicHeight(): Int = sizePx

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private companion object {
        val LIGHT = Swatch(R.color.theme_swatch_light_background, R.color.theme_swatch_light_primary)
        val DARK = Swatch(R.color.theme_swatch_dark_background, R.color.theme_swatch_dark_primary)
        const val SWATCH_DP = 24f
        const val STROKE_DP = 1f
    }
}
