package com.sza.filler.ui.schedule

import com.sza.filler.data.schedule.FillHistoryEntry
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.data.schedule.ScheduledRunNote
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.domain.filler.ScheduledFillReason
import com.sza.filler.run.stoppedFillResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure-JVM tests for stop outcome classification and localized run details formatting (FILLER-0228). */
class ScheduledRunDetailsFormatterTest {

    @Test
    fun `stoppedFillResult separates clean stop from pending cleanup`() {
        val clean = stoppedFillResult(hasPendingCleanup = false)
        assertEquals(ScheduledFillOutcome.STOPPED, clean.outcome)
        assertEquals(ScheduledFillReason.FILL_STOPPED, clean.reason)
        assertNull(clean.message)

        val pending = stoppedFillResult(hasPendingCleanup = true)
        assertEquals(ScheduledFillOutcome.ERROR, pending.outcome)
        assertEquals(ScheduledFillReason.FILL_CLEANUP_PENDING, pending.reason)
        assertNull(pending.message)
    }

    @Test
    fun `suppresses legacy built-in English detail messages when structured reason is present`() {
        val legacyMessages = listOf(
            "Stopped before the end; the engine deleted what it wrote" to ScheduledFillReason.FILL_STOPPED,
            "Skipped: the phone reported a low battery" to ScheduledFillReason.FILL_BATTERY_LOW,
            "Storage filler is already running" to ScheduledFillReason.FILL_BUSY,
            "No free space above the reserve" to ScheduledFillReason.FILL_NO_FREE_SPACE,
            "Free space could not be measured" to ScheduledFillReason.FILL_MEASUREMENT_UNAVAILABLE,
            "Temporary files from a fill are still on the storage" to ScheduledFillReason.FILL_CLEANUP_PENDING,
            "Writing failed; temporary files deleted" to ScheduledFillReason.FILL_WRITE_FAILED,
            "'Download' is not on a local storage device" to ScheduledFillReason.FILL_NOT_LOCAL,
            "'Card' is not connected or not writable" to ScheduledFillReason.FILL_STORAGE_UNAVAILABLE,
        )

        legacyMessages.forEach { (english, reason) ->
            val withReason = format(entry(reason = reason, detailMessage = english))
            assertNull("Expected legacy English '$english' to be suppressed when reason=$reason", withReason)

            val withoutReason = format(entry(reason = null, detailMessage = english))
            assertEquals("REASON:${reason.name}", withoutReason)
        }
    }

    @Test
    fun `localizes both structured and legacy foreground-refused notes and combines with late start`() {
        val due = 1_000_000L
        val lateStart = due + FillScheduleSlots.LATE_AFTER_MILLIS + 5L * 60_000L

        val structured = format(
            entry(
                dueAt = due,
                startedAt = lateStart,
                note = ScheduledRunNote.foregroundRefused("ForegroundServiceStartNotAllowedException"),
            ),
        )
        assertEquals(
            "LATE:20\n\nFG:ForegroundServiceStartNotAllowedException",
            structured,
        )

        val legacy = format(
            entry(
                note = "Foreground service could not start: Background start denied",
            ),
        )
        assertEquals("FG:Background start denied", legacy)
    }

    @Test
    fun `preserves custom unstructured detail messages and omits blank details`() {
        assertNull(format(entry(reason = ScheduledFillReason.FILL_STOPPED, detailMessage = null, note = null)))
        assertEquals(
            "Custom diagnostic text",
            format(entry(reason = ScheduledFillReason.FILL_WRITE_FAILED, detailMessage = "Custom diagnostic text")),
        )
    }

    private fun format(entry: FillHistoryEntry): String? = ScheduledRunDetailsFormatter.format(
        entry = entry,
        formatLate = { minutes -> "LATE:$minutes" },
        formatForegroundRefused = { cause -> "FG:$cause" },
        formatReason = { reason -> "REASON:${reason.name}" },
    )

    private fun entry(
        dueAt: Long = 0L,
        startedAt: Long = 10_000L,
        outcome: ScheduledFillOutcome = ScheduledFillOutcome.STOPPED,
        reason: ScheduledFillReason? = ScheduledFillReason.FILL_STOPPED,
        detailMessage: String? = null,
        note: String? = null,
    ) = FillHistoryEntry(
        scheduleId = "s1",
        folderName = "Download",
        volumeName = "Internal storage",
        dueAt = dueAt,
        startedAt = startedAt,
        finishedAt = startedAt + 1_000L,
        outcome = outcome,
        reason = reason,
        writtenBytes = 0L,
        detailMessage = detailMessage,
        note = note,
    )
}
