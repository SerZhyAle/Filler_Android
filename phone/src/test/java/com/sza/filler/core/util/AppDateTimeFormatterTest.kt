package com.sza.filler.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone

/** Pure-JVM tests for [AppDateTimeFormatter] clock-mode resolution and locale-consistent formatting. */
class AppDateTimeFormatterTest {

    @Test
    fun `resolveUse24HourClock honors 24h device setting across all locales`() {
        assertTrue(AppDateTimeFormatter.resolveUse24HourClock(true, Locale.US, arrayOf("AM", "PM")))
        assertTrue(AppDateTimeFormatter.resolveUse24HourClock(true, Locale.forLanguageTag("ru"), arrayOf("AM", "PM")))
        assertTrue(AppDateTimeFormatter.resolveUse24HourClock(true, Locale.forLanguageTag("ar"), arrayOf("ص", "م")))
    }

    @Test
    fun `resolveUse24HourClock avoids English AM PM leak into Russian and non-English locales`() {
        assertFalse(AppDateTimeFormatter.resolveUse24HourClock(false, Locale.ENGLISH, arrayOf("AM", "PM")))
        assertFalse(AppDateTimeFormatter.resolveUse24HourClock(false, Locale.US, arrayOf("AM", "PM")))

        assertTrue(AppDateTimeFormatter.resolveUse24HourClock(false, Locale.forLanguageTag("ru"), arrayOf("AM", "PM")))
        assertTrue(AppDateTimeFormatter.resolveUse24HourClock(false, Locale.forLanguageTag("de"), arrayOf("AM", "PM")))

        assertFalse(AppDateTimeFormatter.resolveUse24HourClock(false, Locale.forLanguageTag("ar"), arrayOf("ص", "م")))
        assertFalse(AppDateTimeFormatter.resolveUse24HourClock(false, Locale.forLanguageTag("zh-Hans"), arrayOf("上午", "下午")))
        assertFalse(AppDateTimeFormatter.resolveUse24HourClock(false, Locale.forLanguageTag("es"), arrayOf("a. m.", "p. m.")))
    }

    @Test
    fun `formatClockTime formats 24h Russian without AM PM and 12h English with AM`() {
        val ru = Locale.forLanguageTag("ru")
        val ruTime = AppDateTimeFormatter.formatClockTime(
            hour = 9,
            minute = 8,
            locale = ru,
            use24Hour = true,
            patternProvider = { _, skeleton -> if (skeleton == AppDateTimeFormatter.SKELETON_TIME_24) "HH:mm" else "h:mm a" },
        )
        assertEquals("09:08", ruTime)
        assertFalse(ruTime.contains("AM"))

        val enTime = AppDateTimeFormatter.formatClockTime(
            hour = 9,
            minute = 8,
            locale = Locale.US,
            use24Hour = false,
            patternProvider = { _, skeleton -> if (skeleton == AppDateTimeFormatter.SKELETON_TIME_24) "HH:mm" else "h:mm a" },
        )
        assertEquals("9:08 AM", enTime)

        val dstWallClock = AppDateTimeFormatter.formatClockTime(
            hour = 2,
            minute = 30,
            locale = ru,
            use24Hour = true,
            patternProvider = { _, _ -> "HH:mm" },
        )
        assertEquals("02:30", dstWallClock)
    }

    @Test
    fun `formatInstant formats Russian date-time without English AM or PM`() {
        val ru = Locale.forLanguageTag("ru")
        val epochMillis = LocalDateTime.of(2026, 12, 26, 9, 23).toInstant(ZoneOffset.UTC).toEpochMilli()
        val formatted = AppDateTimeFormatter.formatInstant(
            epochMillis = epochMillis,
            locale = ru,
            skeleton = AppDateTimeFormatter.SKELETON_DATE_WEEKDAY_24,
            timeZone = TimeZone.getTimeZone("UTC"),
            patternProvider = { _, _ -> "EEE, d MMMM, HH:mm" },
        )
        assertTrue(formatted.contains("09:23"))
        assertFalse(formatted.contains("AM"))
        assertFalse(formatted.contains("PM"))
    }
}
