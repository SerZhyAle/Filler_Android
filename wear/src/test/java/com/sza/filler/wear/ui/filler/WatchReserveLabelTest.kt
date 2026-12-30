package com.sza.filler.wear.ui.filler

import android.content.Context
import android.content.res.Configuration
import android.text.format.Formatter
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.wear.R
import com.sza.filler.wear.ui.WatchFillerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchReserveLabelTest {

    private val enContext: Context
        get() {
            val base = RuntimeEnvironment.getApplication()
            val config = Configuration(base.resources.configuration).apply {
                setLocale(Locale.US)
            }
            return base.createConfigurationContext(config)
        }

    @Test
    fun `formatReserveSize renders clean decimal labels for all seven stops and delegates others`() {
        val context = enContext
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
            WatchFillerState.RESERVE_CHOICES_BYTES.map { formatReserveSize(context, it) },
        )

        val nonPreset = 1_500_000_000L
        assertEquals(
            keepUnitsTogether(Formatter.formatShortFileSize(context, nonPreset)),
            formatReserveSize(context, nonPreset),
        )
    }

    @Test
    fun `confirmationText uses clean reserve labels for default and lowered reserves`() {
        val context = enContext
        val available = 6_200_000_000L
        val defaultState = WatchFillerState(
            accessible = true,
            availableBytes = available,
            reserveBytes = FILLER_RESERVE_BYTES,
            measured = true,
        )
        val defaultPlanned = keepUnitsTogether(Formatter.formatShortFileSize(context, available - FILLER_RESERVE_BYTES))
        val defaultText = confirmationText(context, defaultState)
        assertTrue(defaultText.contains(defaultPlanned))
        assertTrue(defaultText.contains("1\u00A0GB"))
        assertFalse(defaultText.contains("1.1"))
        assertFalse(defaultText.contains("1.0"))
        assertFalse(defaultText.contains(context.getString(R.string.filler_confirm_reserve_lowered, "1\u00A0GB")))

        val loweredReserve = 25L shl 20
        val loweredState = defaultState.copy(reserveBytes = loweredReserve)
        val loweredPlanned = keepUnitsTogether(Formatter.formatShortFileSize(context, available - loweredReserve))
        val loweredText = confirmationText(context, loweredState)
        assertTrue(loweredText.contains(loweredPlanned))
        assertTrue(loweredText.contains("25\u00A0MB"))
        assertTrue(loweredText.contains(context.getString(R.string.filler_confirm_reserve_lowered, "1\u00A0GB")))
        assertFalse(loweredText.contains("26\u00A0MB"))
        assertFalse(loweredText.contains("1.1"))
        assertFalse(loweredText.contains("1.0"))
    }
}
