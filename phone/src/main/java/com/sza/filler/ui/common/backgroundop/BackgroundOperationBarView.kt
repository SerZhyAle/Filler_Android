package com.sza.filler.ui.common.backgroundop

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.google.android.material.R as MaterialR
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.sza.filler.R
import kotlin.math.roundToInt

// Ported from FastMediaSorter (ui/common/backgroundop/BackgroundOperationBarView.kt, S1398; FILLER-0082).
// Deliberate differences:
// - extends MaterialCardView wrapping the LinearProgressIndicator, written/planned byte counter,
//   % / ETA line, and a Stop action button so phone screens display live progress and cancellation
//   whenever ScheduledFillWorker (scheduled slot or Run now) is actively running.

/**
 * Bottom progress strip for an active background scheduled fill operation, laid over the bottom of
 * a phone screen via [BackgroundOperationBarAttachManager].
 */
class BackgroundOperationBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MaterialCardView(context, attrs) {

    val progressIndicator: LinearProgressIndicator
    val txtProgress: TextView
    val txtEstimate: TextView
    val btnStop: MaterialButton

    var onStopClick: (() -> Unit)? = null

    init {
        radius = dp(CORNER_RADIUS_DP).toFloat()
        cardElevation = dp(ELEVATION_DP).toFloat()
        val pad = dp(PADDING_DP)
        setContentPadding(pad, pad, pad, pad)
        contentDescription = context.getString(R.string.background_operation_bar_description)

        val rootColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        progressIndicator = LinearProgressIndicator(context).apply {
            trackThickness = resources.getDimensionPixelSize(R.dimen.background_operation_bar_height)
            trackCornerRadius = 0
            setIndicatorColor(
                MaterialColors.getColor(
                    this,
                    androidx.appcompat.R.attr.colorPrimary,
                    0,
                ),
            )
            max = PERCENT_MAX
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        rootColumn.addView(
            progressIndicator,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(ROW_TOP_GAP_DP), 0, 0)
        }

        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        txtProgress = TextView(context).apply {
            setTextAppearance(themeRes(MaterialR.attr.textAppearanceBodyMedium))
        }
        txtEstimate = TextView(context).apply {
            setTextAppearance(themeRes(MaterialR.attr.textAppearanceBodySmall))
        }
        textColumn.addView(
            txtProgress,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        textColumn.addView(
            txtEstimate,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        row.addView(
            textColumn,
            LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            ),
        )

        btnStop = MaterialButton(context, null, MaterialR.attr.materialButtonOutlinedStyle).apply {
            text = context.getString(R.string.filler_cancel)
            setOnClickListener { onStopClick?.invoke() }
        }
        row.addView(
            btnStop,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(BUTTON_GAP_DP)
            },
        )

        rootColumn.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        addView(
            rootColumn,
            LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT,
            ),
        )
        isVisible = false
    }

    fun render(state: BackgroundOperationBarState) {
        when (state) {
            BackgroundOperationBarState.Hidden -> isVisible = false

            BackgroundOperationBarState.Indeterminate -> {
                progressIndicator.isIndeterminate = true
                txtProgress.text = context.getString(R.string.schedule_notification_title)
                txtEstimate.isVisible = false
                isVisible = true
            }

            is BackgroundOperationBarState.Determinate -> {
                progressIndicator.isIndeterminate = false
                progressIndicator.setProgressCompat(state.percent, true)
                txtProgress.text = if (state.plannedBytes > 0L) {
                    context.getString(
                        R.string.filler_progress,
                        size(state.writtenBytes),
                        size(state.plannedBytes),
                    )
                } else {
                    context.getString(R.string.schedule_notification_title)
                }
                txtEstimate.text = state.remainingMillis?.let {
                    context.getString(
                        R.string.filler_estimate,
                        state.percent,
                        DateUtils.formatElapsedTime(secondsFor(it)),
                    )
                } ?: context.getString(R.string.filler_estimate_calculating, state.percent)
                txtEstimate.isVisible = true
                isVisible = true
            }
        }
    }

    private fun secondsFor(millis: Long): Long = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND

    private fun size(bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

    private fun themeRes(attr: Int): Int {
        val value = TypedValue()
        context.theme.resolveAttribute(attr, value, true)
        return value.resourceId
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val PERCENT_MAX = 100
        const val MILLIS_PER_SECOND = 1000L
        const val CORNER_RADIUS_DP = 8
        const val ELEVATION_DP = 6
        const val PADDING_DP = 12
        const val ROW_TOP_GAP_DP = 6
        const val BUTTON_GAP_DP = 8
    }
}
