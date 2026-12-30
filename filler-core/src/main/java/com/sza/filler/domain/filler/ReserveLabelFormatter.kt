package com.sza.filler.domain.filler

import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import java.util.Locale

/** Unit used to format a binary reserve preset as a clean decimal label. */
enum class ReserveDisplayUnit {
    MEGABYTE,
    GIGABYTE,
}

/** Clean decimal display quantity paired with a binary reserve stop (`FILLER-RESERVE` rules 1-3). */
data class ReserveDisplayValue(
    val amount: Int,
    val unit: ReserveDisplayUnit,
)

/**
 * Formats the seven binary reserve stops (`10 MiB` .. `1 GiB`) as clean localized decimal labels
 * (`10 MB`, `25 MB`, `50 MB`, `100 MB`, `250 MB`, `500 MB`, `1 GB`) with non-breaking spaces,
 * without changing the underlying binary byte constants required by `FILLER-RESERVE`.
 */
object ReserveLabelFormatter {
    private const val MIB = 1L shl 20

    val PRESET_LABELS: Map<Long, ReserveDisplayValue> = linkedMapOf(
        FILLER_MIN_RESERVE_BYTES to ReserveDisplayValue(10, ReserveDisplayUnit.MEGABYTE),
        (25L * MIB) to ReserveDisplayValue(25, ReserveDisplayUnit.MEGABYTE),
        (50L * MIB) to ReserveDisplayValue(50, ReserveDisplayUnit.MEGABYTE),
        (100L * MIB) to ReserveDisplayValue(100, ReserveDisplayUnit.MEGABYTE),
        (250L * MIB) to ReserveDisplayValue(250, ReserveDisplayUnit.MEGABYTE),
        (500L * MIB) to ReserveDisplayValue(500, ReserveDisplayUnit.MEGABYTE),
        FILLER_RESERVE_BYTES to ReserveDisplayValue(1, ReserveDisplayUnit.GIGABYTE),
    )

    fun presetValueFor(bytes: Long): ReserveDisplayValue? = PRESET_LABELS[bytes]

    fun formatOrNull(locale: Locale, bytes: Long): String? {
        val preset = presetValueFor(bytes) ?: return null
        val unit = when (preset.unit) {
            ReserveDisplayUnit.MEGABYTE -> MeasureUnit.MEGABYTE
            ReserveDisplayUnit.GIGABYTE -> MeasureUnit.GIGABYTE
        }
        val formatted = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
            .format(Measure(preset.amount, unit))
        return formatted.replace(' ', '\u00A0')
    }

    fun format(
        context: Context,
        bytes: Long,
        fallback: (Long) -> String,
    ): String {
        val locales = context.resources.configuration.locales
        val locale = if (locales.isEmpty) Locale.getDefault() else (locales[0] ?: Locale.getDefault())
        return formatOrNull(locale, bytes) ?: fallback(bytes).replace(' ', '\u00A0')
    }
}
