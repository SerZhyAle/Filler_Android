package com.sza.filler.ui.filler

import com.sza.filler.data.filler.ManualRunHistoryStore
import com.sza.filler.data.filler.ManualRunOutcome
import com.sza.filler.data.filler.ManualRunRecord
import com.sza.filler.data.filler.averageSpeed
import com.sza.filler.ui.settings.formatAboutVersionSubtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

// New in this app (FILLER-0114): the arithmetic behind the storage bar, the live write speed and the manual run history.
// Robolectric: the about subtitle goes through BidiFormatter, which builds an android.text.SpannableStringBuilder.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageGaugeAndSpeedTest {
    @Test
    fun `gauge splits capacity into used, fill and kept`() {
        val parts = GaugeSegments.of(totalBytes = 1_000, availableBytes = 600, reserveBytes = 100)
        assertEquals(GaugeSegments(total = 1_000, used = 400, fill = 500, kept = 100), parts)
    }

    @Test
    fun `gauge leaves nothing to fill when the reserve covers the free space`() {
        val parts = GaugeSegments.of(totalBytes = 1_000, availableBytes = 80, reserveBytes = 100)
        assertEquals(GaugeSegments(total = 1_000, used = 920, fill = 0, kept = 80), parts)
    }

    @Test
    fun `gauge clamps free space above the capacity`() {
        val parts = GaugeSegments.of(totalBytes = 1_000, availableBytes = 1_500, reserveBytes = 100)
        assertEquals(GaugeSegments(total = 1_000, used = 0, fill = 900, kept = 100), parts)
    }

    @Test
    fun `gauge is hidden when a size was not measured`() {
        assertNull(GaugeSegments.of(totalBytes = null, availableBytes = 600, reserveBytes = 100))
        assertNull(GaugeSegments.of(totalBytes = 1_000, availableBytes = null, reserveBytes = 100))
        assertNull(GaugeSegments.of(totalBytes = 0, availableBytes = 0, reserveBytes = 100))
    }

    @Test
    fun `gauge reflects a smaller custom fill limit and keeps the rest free`() {
        val parts = GaugeSegments.of(
            totalBytes = 1_000,
            availableBytes = 600,
            reserveBytes = 100,
            fillLimitBytes = 50,
        )
        assertEquals(GaugeSegments(total = 1_000, used = 400, fill = 50, kept = 550), parts)
    }

    @Test
    fun `gauge caps an oversized fill limit at free minus reserve`() {
        val parts = GaugeSegments.of(
            totalBytes = 1_000,
            availableBytes = 600,
            reserveBytes = 100,
            fillLimitBytes = 900,
        )
        assertEquals(GaugeSegments(total = 1_000, used = 400, fill = 500, kept = 100), parts)
    }

    @Test
    fun `gauge shows zero to fill when custom amount is empty or zero`() {
        val parts = GaugeSegments.of(
            totalBytes = 1_000,
            availableBytes = 600,
            reserveBytes = 100,
            fillLimitBytes = 0,
        )
        assertEquals(GaugeSegments(total = 1_000, used = 400, fill = 0, kept = 600), parts)
    }

    @Test
    fun `confirmation remaining free space matches reserve on full fill and available minus plan on capped fill`() {
        val full = FillerUiState(availableBytes = 89_100, reserveBytes = 1_100, fillLimitBytes = null)
        assertEquals(1_100L, full.passRemainingFreeBytes)

        val capped = full.copy(fillLimitBytes = 100)
        assertEquals(89_000L, capped.passRemainingFreeBytes)

        val oversized = full.copy(fillLimitBytes = 100_000)
        assertEquals(1_100L, oversized.passRemainingFreeBytes)

        val resumeCapped = FillerUiState(
            pendingAvailableBytes = 3_200,
            pendingWrittenBytes = 25,
            pendingReserveBytes = 250,
            pendingLimitBytes = 150,
        )
        assertEquals(125L, resumeCapped.resumeRemainingBytes)
        assertEquals(3_075L, resumeCapped.resumeRemainingFreeBytes)
    }

    @Test
    fun `gauge segment edges run left-to-right in LTR and right-to-left in RTL`() {
        val parts = GaugeSegments(total = 1_000, used = 700, fill = 200, kept = 100)
        val ltr = FloatArray(6)
        computeGaugeSegmentEdges(parts, width = 1_000f, isRtl = false, out = ltr)
        assertEquals(0f, ltr[0], 0.01f)
        assertEquals(700f, ltr[1], 0.01f)
        assertEquals(700f, ltr[2], 0.01f)
        assertEquals(900f, ltr[3], 0.01f)
        assertEquals(900f, ltr[4], 0.01f)
        assertEquals(1_000f, ltr[5], 0.01f)

        val rtl = FloatArray(6)
        computeGaugeSegmentEdges(parts, width = 1_000f, isRtl = true, out = rtl)
        assertEquals(300f, rtl[0], 0.01f)
        assertEquals(1_000f, rtl[1], 0.01f)
        assertEquals(100f, rtl[2], 0.01f)
        assertEquals(300f, rtl[3], 0.01f)
        assertEquals(0f, rtl[4], 0.01f)
        assertEquals(100f, rtl[5], 0.01f)
    }

    @Test
    fun `about version subtitle keeps Western digits and isolates LTR in RTL context`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            val ltr = formatAboutVersionSubtitle("v%1\$s (%2\$d)", "2.61.2260.720-DEBUG", 261226072L, isRtl = false)
            assertEquals("v2.61.2260.720-DEBUG (261226072)", ltr)

            val rtl = formatAboutVersionSubtitle("v%1\$s (%2\$d)", "2.61.2260.720-DEBUG", 261226072L, isRtl = true)
            assertTrue(rtl.contains("v2.61.2260.720-DEBUG (261226072)"))
            assertTrue(rtl.startsWith("\u200F\u202A"))
            assertTrue(rtl.endsWith("\u202C\u200F"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `speed is unknown until a second of samples exists`() {
        val window = WriteSpeedWindow()
        window.record(0, 0)
        window.record(500, 500)
        assertNull(window.bytesPerSecond())
        window.record(2_000, 1_000)
        assertEquals(2_000L, window.bytesPerSecond())
    }

    @Test
    fun `speed follows the last window only`() {
        val window = WriteSpeedWindow(windowMillis = 10_000)
        window.record(0, 0)
        window.record(1_000, 1_000)
        window.record(1_000, 11_000)
        window.record(1_000, 21_000)
        assertNull(window.bytesPerSecond())
    }

    @Test
    fun `average speed needs a second and some bytes`() {
        assertNull(averageSpeed(writtenBytes = 5_000, durationMillis = 900))
        assertNull(averageSpeed(writtenBytes = 0, durationMillis = 5_000))
        assertEquals(1_000L, averageSpeed(writtenBytes = 5_000, durationMillis = 5_000))
    }

    @Test
    fun `history keeps the newest fifty records`() {
        var list = emptyList<ManualRunRecord>()
        for (i in 1..(ManualRunHistoryStore.LIMIT + 5)) {
            list = ManualRunHistoryStore.newest(list, record(i.toLong()))
        }
        assertEquals(ManualRunHistoryStore.LIMIT, list.size)
        assertEquals((ManualRunHistoryStore.LIMIT + 5).toLong(), list.first().startedAt)
        assertEquals(6L, list.last().startedAt)
    }

    @Test
    fun `formatted file sizes keep number and unit on one line with non-breaking spaces`() {
        assertEquals("88\u00A0ГБ", formatNonBreakingFileSize("88 ГБ"))
        assertEquals("512\u00A0MB", formatNonBreakingFileSize("512 MB"))
        assertEquals("88\u00A0ГБ", formatNonBreakingFileSize("88\u00A0ГБ"))
    }

    @Test
    fun `storage legend separator has no trailing space before the swatch gap`() {
        assertEquals(" \u00B7", FillerScreenManager.LEGEND_SEPARATOR)
        assertTrue(!FillerScreenManager.LEGEND_SEPARATOR.endsWith(" "))
    }

    private fun record(startedAt: Long) = ManualRunRecord(
        startedAt = startedAt,
        folderName = "Download",
        volumeName = "Card",
        writtenBytes = 1_000,
        durationMillis = 2_000,
        outcome = ManualRunOutcome.DONE,
    )
}
