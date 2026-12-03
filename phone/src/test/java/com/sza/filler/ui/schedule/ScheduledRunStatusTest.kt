package com.sza.filler.ui.schedule

import com.sza.filler.data.schedule.ScheduledRunStatus
import com.sza.filler.domain.filler.ScheduledFillOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Tests for ScheduledRunStatus badge attention and skipped classification (S4479; FILLER-0085).
class ScheduledRunStatusTest {

    @Test
    fun `format produces OK, SKIPPED, and ERROR prefixes`() {
        assertEquals("OK", ScheduledRunStatus.format(ScheduledFillOutcome.OK, null))
        assertEquals("SKIPPED: busy", ScheduledRunStatus.format(ScheduledFillOutcome.SKIPPED, "busy"))
        assertEquals("ERROR: io", ScheduledRunStatus.format(ScheduledFillOutcome.ERROR, "io"))
    }

    @Test
    fun `needsAttention and isSkipped classify null, OK, SKIPPED, and ERROR`() {
        assertFalse(ScheduledRunStatus.needsAttention(null))
        assertFalse(ScheduledRunStatus.needsAttention(ScheduledRunStatus.OK))
        assertFalse(ScheduledRunStatus.isSkipped(ScheduledRunStatus.OK))

        assertTrue(ScheduledRunStatus.needsAttention("SKIPPED: no space"))
        assertTrue(ScheduledRunStatus.isSkipped("SKIPPED: no space"))

        assertTrue(ScheduledRunStatus.needsAttention("ERROR: write failed"))
        assertFalse(ScheduledRunStatus.isSkipped("ERROR: write failed"))
    }
}
