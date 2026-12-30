package com.sza.filler.wear.complication

import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.text.format.Formatter
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import com.sza.filler.wear.R

/**
 * Snapshot of watch storage and run state rendered by [FillerComplicationService] (FILLER-0117).
 */
data class FillerComplicationContent(
    val availableBytes: Long?,
    val totalBytes: Long?,
    val running: Boolean,
    val percentDone: Int,
    val pendingCleanup: Boolean,
)

/**
 * Formatted short-text and ranged-value fields produced from [FillerComplicationContent].
 */
data class FillerComplicationPresentation(
    val shortText: String,
    val title: String,
    val contentDescription: String,
    val rangedValue: Float,
)

/**
 * Pure formatting and [ComplicationData] construction for [FillerComplicationService] so every
 * complication state can be unit-tested without binding a watch face host.
 */
object FillerComplicationFormatter {

    const val RANGE_MIN = 0f
    const val RANGE_MAX = 100f
    const val UNAVAILABLE_SHORT_TEXT = "--"

    private const val PREVIEW_FREE_BYTES = 1_800_000_000L
    private const val PREVIEW_TOTAL_BYTES = 8_000_000_000L

    private val LATIN_BYTE_UNIT = Regex("""(\d)([kKMGTP])B""")

    /**
     * Shortens a formatted size for a curved or narrow slot (FILLER-0253): no space before the unit, and no "B"
     * after a Latin prefix ("4.9 GB" becomes "4.9G"). Localized units keep their letters.
     */
    fun compactSize(formatted: String): String =
        formatted.filterNot { it.category == CharCategory.SPACE_SEPARATOR }
            .replace(LATIN_BYTE_UNIT, "$1$2")

    fun previewContent(): FillerComplicationContent = FillerComplicationContent(
        availableBytes = PREVIEW_FREE_BYTES,
        totalBytes = PREVIEW_TOTAL_BYTES,
        running = false,
        percentDone = 0,
        pendingCleanup = false,
    )

    fun format(context: Context, content: FillerComplicationContent): FillerComplicationPresentation {
        val available = content.availableBytes
        val formattedFree = available?.let { Formatter.formatShortFileSize(context, it) }
        val shortText = when {
            content.running -> "${content.percentDone.coerceIn(0, 100)}%"
            formattedFree != null -> compactSize(formattedFree)
            else -> UNAVAILABLE_SHORT_TEXT
        }
        val title = when {
            content.running -> context.getString(R.string.wear_complication_filling_title)
            content.pendingCleanup -> context.getString(R.string.wear_complication_cleanup_title)
            formattedFree != null -> context.getString(R.string.wear_complication_free_title)
            else -> context.getString(R.string.app_name)
        }
        val description = when {
            content.running -> context.getString(
                R.string.wear_complication_cd_running,
                content.percentDone.coerceIn(0, 100),
            )
            content.pendingCleanup -> context.getString(R.string.wear_complication_cd_cleanup)
            formattedFree != null -> context.getString(R.string.wear_complication_cd_free, formattedFree)
            else -> context.getString(R.string.wear_complication_cd_unavailable)
        }
        return FillerComplicationPresentation(
            shortText = shortText,
            title = title,
            contentDescription = description,
            rangedValue = rangedValueOf(content),
        )
    }

    fun rangedValueOf(content: FillerComplicationContent): Float {
        if (content.running) {
            return content.percentDone.coerceIn(0, 100).toFloat()
        }
        val available = content.availableBytes ?: return RANGE_MIN
        val total = content.totalBytes ?: return RANGE_MIN
        if (total <= 0L) return RANGE_MIN
        val percent = (available.toDouble() / total.toDouble()) * RANGE_MAX
        return percent.toFloat().coerceIn(RANGE_MIN, RANGE_MAX)
    }

    fun buildComplicationData(
        context: Context,
        type: ComplicationType,
        content: FillerComplicationContent,
        tapAction: PendingIntent?,
    ): ComplicationData? {
        val presentation = format(context, content)
        val icon = Icon.createWithResource(context, R.drawable.ic_stat_filler)
        val monochromaticImage = MonochromaticImage.Builder(icon)
            .setAmbientImage(icon)
            .build()
        val text = PlainComplicationText.Builder(presentation.shortText).build()
        val title = PlainComplicationText.Builder(presentation.title).build()
        val description = PlainComplicationText.Builder(presentation.contentDescription).build()

        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = text,
                contentDescription = description,
            )
                .setTitle(title)
                .setMonochromaticImage(monochromaticImage)
                .setTapAction(tapAction)
                .build()

            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(
                value = presentation.rangedValue,
                min = RANGE_MIN,
                max = RANGE_MAX,
                contentDescription = description,
            )
                .setText(text)
                .setTitle(title)
                .setMonochromaticImage(monochromaticImage)
                .setTapAction(tapAction)
                .build()

            else -> null
        }
    }
}
