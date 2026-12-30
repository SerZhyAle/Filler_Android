package com.sza.filler.domain.filler

import android.content.Context
import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReserveLabelFormatterTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val binaryStops = listOf(
        10L shl 20,
        25L shl 20,
        50L shl 20,
        100L shl 20,
        250L shl 20,
        500L shl 20,
        1L shl 30,
    )

    @Test
    fun `binary reserve constants and preset table stay unchanged`() {
        assertEquals(10L shl 20, FILLER_MIN_RESERVE_BYTES)
        assertEquals(1L shl 30, FILLER_RESERVE_BYTES)
        assertEquals(binaryStops, ReserveLabelFormatter.PRESET_LABELS.keys.toList())
        assertEquals(
            listOf(
                ReserveDisplayValue(10, ReserveDisplayUnit.MEGABYTE),
                ReserveDisplayValue(25, ReserveDisplayUnit.MEGABYTE),
                ReserveDisplayValue(50, ReserveDisplayUnit.MEGABYTE),
                ReserveDisplayValue(100, ReserveDisplayUnit.MEGABYTE),
                ReserveDisplayValue(250, ReserveDisplayUnit.MEGABYTE),
                ReserveDisplayValue(500, ReserveDisplayUnit.MEGABYTE),
                ReserveDisplayValue(1, ReserveDisplayUnit.GIGABYTE),
            ),
            ReserveLabelFormatter.PRESET_LABELS.values.toList(),
        )
    }

    @Test
    fun `english presets render clean decimal labels with non-breaking spaces`() {
        assertEquals(
            listOf(
                "10\u00A0MB",
                "25\u00A0MB",
                "50\u00A0MB",
                "100\u00A0MB",
                "250\u00A0MB",
                "500\u00A0MB",
                "1\u00A0GB",
            ),
            binaryStops.map { ReserveLabelFormatter.formatOrNull(Locale.US, it) },
        )
    }

    @Test
    fun `non-preset values return null and delegate to fallback with non-breaking spaces`() {
        for (value in listOf(0L, FILLER_MIN_RESERVE_BYTES - 1, 10_000_000L, 1_000_000_000L, 2L shl 30, 5_000_000_000L)) {
            assertNull("Unexpected preset match for $value", ReserveLabelFormatter.presetValueFor(value))
            assertNull("Unexpected formatted match for $value", ReserveLabelFormatter.formatOrNull(Locale.US, value))
        }

        var fallbackCalled = false
        val presetLabel = ReserveLabelFormatter.format(localizedContext("en-US"), 25L shl 20) {
            fallbackCalled = true
            "26 MB"
        }
        assertFalse(fallbackCalled)
        assertEquals("25\u00A0MB", presetLabel)

        val fallbackLabel = ReserveLabelFormatter.format(localizedContext("en-US"), 1_500_000_000L) {
            fallbackCalled = true
            "1.5 GB"
        }
        assertTrue(fallbackCalled)
        assertEquals("1.5\u00A0GB", fallbackLabel)
    }

    @Test
    fun `localized presets avoid binary rounding drift and keep units together`() {
        val ruContext = localizedContext("ru")
        val ruLabels = binaryStops.map { ReserveLabelFormatter.format(ruContext, it) { "fallback" } }
        val expectedDigits = listOf("10", "25", "50", "100", "250", "500", "1")
        ruLabels.zip(expectedDigits).forEach { (label, digits) ->
            assertFalse("ASCII space found in '$label'", label.contains(' '))
            assertTrue("Expected digits '$digits' in '$label'", label.startsWith(digits))
            assertFalse("Unexpected decimal drift in '$label'", label.contains("1.1") || label.contains("1,1") || label.contains("1.0") || label.contains("1,0"))
        }

        val frLabel = ReserveLabelFormatter.format(localizedContext("fr"), FILLER_RESERVE_BYTES) { "fallback" }
        assertFalse("ASCII space found in '$frLabel'", frLabel.contains(' '))
        assertTrue("Expected leading '1' in '$frLabel'", frLabel.startsWith("1"))
        assertFalse("Unexpected decimal drift in '$frLabel'", frLabel.contains("1.1") || frLabel.contains("1,1") || frLabel.contains("1.0") || frLabel.contains("1,0"))
    }

    private fun localizedContext(tag: String): Context {
        val config = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(tag))
        }
        return context.createConfigurationContext(config)
    }
}
