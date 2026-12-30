package com.sza.filler.core.util

import android.content.Context
import android.text.format.DateFormat
import androidx.core.os.ConfigurationCompat
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Formats user-facing dates and times using the active app locale from [Context] and a single 24h/12h policy.
 *
 * Android's `DateUtils.formatDateTime` reads `Locale.getDefault()` (drifting in widgets with per-call
 * configuration contexts) and combines non-English dates with English ASCII `AM`/`PM` when the host device
 * is configured for 12-hour time and ICU has no localized day-period markers for that language (e.g. Russian).
 */
object AppDateTimeFormatter {

    internal const val SKELETON_DATE_WEEKDAY_24 = "EMMMMdHm"
    internal const val SKELETON_DATE_WEEKDAY_12 = "EMMMMdhm"
    internal const val SKELETON_COMPACT_DATE_24 = "MMMdHm"
    internal const val SKELETON_COMPACT_DATE_12 = "MMMdhm"
    internal const val SKELETON_TIME_24 = "Hm"
    internal const val SKELETON_TIME_12 = "hm"

    private val UTC_ZONE: TimeZone = TimeZone.getTimeZone("UTC")

    fun resolveLocale(context: Context): Locale =
        ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: Locale.getDefault()

    fun use24HourClock(context: Context, locale: Locale = resolveLocale(context)): Boolean =
        resolveUse24HourClock(
            systemIs24Hour = DateFormat.is24HourFormat(context),
            locale = locale,
        )

    /**
     * Honors the device 24-hour setting when enabled; when the device is in 12-hour mode, keeps 12-hour only
     * for English and locales whose ICU day-period markers are not bare ASCII `AM`/`PM`, falling back to
     * 24-hour otherwise so English `AM`/`PM` never leaks into Russian or other non-English prose.
     */
    internal fun resolveUse24HourClock(
        systemIs24Hour: Boolean,
        locale: Locale,
        amPmStrings: Array<String> = DateFormatSymbols.getInstance(locale).amPmStrings,
    ): Boolean {
        if (systemIs24Hour) return true
        if (locale.language.equals("en", ignoreCase = true)) return false
        return hasEnglishAsciiAmPmFallback(amPmStrings)
    }

    internal fun hasEnglishAsciiAmPmFallback(amPmStrings: Array<String>): Boolean =
        amPmStrings.any { marker ->
            val trimmed = marker.trim()
            trimmed.equals("AM", ignoreCase = true) || trimmed.equals("PM", ignoreCase = true)
        }

    /** Abbreviated weekday, full month, day, and localized time (editor preview, history, last success). */
    fun formatDateTimeWithWeekday(context: Context, epochMillis: Long): String {
        val locale = resolveLocale(context)
        val use24Hour = use24HourClock(context, locale)
        return formatWithSkeleton(
            epochMillis = epochMillis,
            locale = locale,
            skeleton = if (use24Hour) SKELETON_DATE_WEEKDAY_24 else SKELETON_DATE_WEEKDAY_12,
        )
    }

    /** Abbreviated month, day, and localized time (compact widget upcoming rows). */
    fun formatShortDateTime(context: Context, epochMillis: Long): String {
        val locale = resolveLocale(context)
        val use24Hour = use24HourClock(context, locale)
        return formatWithSkeleton(
            epochMillis = epochMillis,
            locale = locale,
            skeleton = if (use24Hour) SKELETON_COMPACT_DATE_24 else SKELETON_COMPACT_DATE_12,
        )
    }

    /** Localized time of day for an epoch instant (widget last-run status). */
    fun formatTime(context: Context, epochMillis: Long): String {
        val locale = resolveLocale(context)
        val use24Hour = use24HourClock(context, locale)
        return formatWithSkeleton(
            epochMillis = epochMillis,
            locale = locale,
            skeleton = if (use24Hour) SKELETON_TIME_24 else SKELETON_TIME_12,
        )
    }

    /** Localized wall-clock time for a configured `(hour, minute)` slot (schedule cards, confirm dialog). */
    fun formatClockTime(context: Context, hour: Int, minute: Int): String {
        val locale = resolveLocale(context)
        val use24Hour = use24HourClock(context, locale)
        return formatClockTime(
            hour = hour,
            minute = minute,
            locale = locale,
            use24Hour = use24Hour,
            patternProvider = DateFormat::getBestDateTimePattern,
        )
    }

    internal fun formatClockTime(
        hour: Int,
        minute: Int,
        locale: Locale,
        use24Hour: Boolean,
        patternProvider: (Locale, String) -> String,
    ): String {
        // Use UTC on a fixed date so wall-clock hour:minute never shifts across local DST spring-forward gaps.
        val calendar = Calendar.getInstance(UTC_ZONE, locale).apply {
            clear()
            set(2026, Calendar.JANUARY, 1, hour.coerceIn(0, 23), minute.coerceIn(0, 59), 0)
        }
        val skeleton = if (use24Hour) SKELETON_TIME_24 else SKELETON_TIME_12
        return formatInstant(calendar.timeInMillis, locale, skeleton, UTC_ZONE, patternProvider)
    }

    internal fun formatInstant(
        epochMillis: Long,
        locale: Locale,
        skeleton: String,
        timeZone: TimeZone = TimeZone.getDefault(),
        patternProvider: (Locale, String) -> String,
    ): String {
        val pattern = patternProvider(locale, skeleton)
        return SimpleDateFormat(pattern, locale).apply {
            this.timeZone = timeZone
        }.format(Date(epochMillis))
    }

    private fun formatWithSkeleton(
        epochMillis: Long,
        locale: Locale,
        skeleton: String,
    ): String = formatInstant(
        epochMillis = epochMillis,
        locale = locale,
        skeleton = skeleton,
        patternProvider = DateFormat::getBestDateTimePattern,
    )
}
