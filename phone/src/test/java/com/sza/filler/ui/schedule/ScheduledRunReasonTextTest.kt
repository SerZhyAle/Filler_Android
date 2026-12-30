package com.sza.filler.ui.schedule

import com.sza.filler.R
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.domain.filler.ScheduledFillReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

// Tests for ScheduledRunReasonText mapping every ScheduledFillReason and null fallback (FILLER-0085).
class ScheduledRunReasonTextTest {

    @Test
    fun `every ScheduledFillReason maps to its localized string resource`() {
        ScheduledFillReason.entries.forEach { reason ->
            val resId = ScheduledRunReasonText.of(reason, ScheduledFillOutcome.ERROR)
            assertNotEquals(0, resId)
        }
        assertEquals(
            R.string.scheduled_op_reason_fill_busy,
            ScheduledRunReasonText.of(ScheduledFillReason.FILL_BUSY, ScheduledFillOutcome.SKIPPED),
        )
        assertEquals(
            R.string.scheduled_op_reason_fill_no_free_space,
            ScheduledRunReasonText.of(ScheduledFillReason.FILL_NO_FREE_SPACE, ScheduledFillOutcome.SKIPPED),
        )
        assertEquals(
            R.string.scheduled_op_reason_fill_stopped,
            ScheduledRunReasonText.of(ScheduledFillReason.FILL_STOPPED, ScheduledFillOutcome.STOPPED),
        )
    }

    @Test
    fun `null reason falls back to neutral localized outcome sentence`() {
        assertEquals(
            R.string.scheduled_op_reason_skipped_other,
            ScheduledRunReasonText.of(null, ScheduledFillOutcome.SKIPPED),
        )
        assertEquals(
            R.string.scheduled_op_reason_fill_stopped,
            ScheduledRunReasonText.of(null, ScheduledFillOutcome.STOPPED),
        )
        assertEquals(
            R.string.scheduled_op_reason_error_other,
            ScheduledRunReasonText.of(null, ScheduledFillOutcome.ERROR),
        )
    }
}
