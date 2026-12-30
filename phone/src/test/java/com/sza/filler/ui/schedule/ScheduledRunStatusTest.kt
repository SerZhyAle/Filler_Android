package com.sza.filler.ui.schedule

import com.sza.filler.data.schedule.ScheduledRunNote
import com.sza.filler.data.schedule.ScheduledRunStatus
import com.sza.filler.domain.filler.ScheduledFillOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Tests for ScheduledRunStatus badge attention/outcome classification and ScheduledRunNote parsing (S4479; FILLER-0085, FILLER-0228).
class ScheduledRunStatusTest {

    @Test
    fun `format produces OK, SKIPPED, STOPPED, and ERROR prefixes`() {
        assertEquals("OK", ScheduledRunStatus.format(ScheduledFillOutcome.OK, null))
        assertEquals("SKIPPED: busy", ScheduledRunStatus.format(ScheduledFillOutcome.SKIPPED, "busy"))
        assertEquals("STOPPED: FILL_STOPPED", ScheduledRunStatus.format(ScheduledFillOutcome.STOPPED, "FILL_STOPPED"))
        assertEquals("ERROR: io", ScheduledRunStatus.format(ScheduledFillOutcome.ERROR, "io"))
    }

    @Test
    fun `needsAttention, isSkipped, isStopped, and outcomeOf classify all status families`() {
        assertFalse(ScheduledRunStatus.needsAttention(null))
        assertFalse(ScheduledRunStatus.needsAttention(ScheduledRunStatus.OK))
        assertFalse(ScheduledRunStatus.isSkipped(ScheduledRunStatus.OK))
        assertFalse(ScheduledRunStatus.isStopped(ScheduledRunStatus.OK))
        assertEquals(ScheduledFillOutcome.OK, ScheduledRunStatus.outcomeOf(ScheduledRunStatus.OK))

        assertTrue(ScheduledRunStatus.needsAttention("SKIPPED: no space"))
        assertTrue(ScheduledRunStatus.isSkipped("SKIPPED: no space"))
        assertFalse(ScheduledRunStatus.isStopped("SKIPPED: no space"))
        assertEquals(ScheduledFillOutcome.SKIPPED, ScheduledRunStatus.outcomeOf("SKIPPED: no space"))

        assertTrue(ScheduledRunStatus.needsAttention("STOPPED: FILL_STOPPED"))
        assertFalse(ScheduledRunStatus.isSkipped("STOPPED: FILL_STOPPED"))
        assertTrue(ScheduledRunStatus.isStopped("STOPPED: FILL_STOPPED"))
        assertEquals(ScheduledFillOutcome.STOPPED, ScheduledRunStatus.outcomeOf("STOPPED: FILL_STOPPED"))

        assertTrue(ScheduledRunStatus.needsAttention("ERROR: write failed"))
        assertFalse(ScheduledRunStatus.isSkipped("ERROR: write failed"))
        assertFalse(ScheduledRunStatus.isStopped("ERROR: write failed"))
        assertEquals(ScheduledFillOutcome.ERROR, ScheduledRunStatus.outcomeOf("ERROR: write failed"))
        assertEquals(ScheduledFillOutcome.ERROR, ScheduledRunStatus.outcomeOf(null))
    }

    @Test
    fun `ScheduledRunNote parses structured and legacy foreground-refused notes`() {
        val structured = ScheduledRunNote.foregroundRefused("ForegroundServiceStartNotAllowedException")
        assertEquals(
            "ForegroundServiceStartNotAllowedException",
            ScheduledRunNote.foregroundRefusedCause(structured),
        )
        assertEquals(
            "Blocked from background",
            ScheduledRunNote.foregroundRefusedCause("Foreground service could not start: Blocked from background"),
        )
        assertNull(ScheduledRunNote.foregroundRefusedCause("Some other note"))
    }
}
