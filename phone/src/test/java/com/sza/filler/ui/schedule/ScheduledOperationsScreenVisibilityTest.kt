package com.sza.filler.ui.schedule

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for [computeScheduleContentVisibility] (FILLER-0230). */
class ScheduledOperationsScreenVisibilityTest {

    @Test
    fun `disabled with recorded history keeps History button reachable while hiding schedule actions`() {
        val state = computeScheduleContentVisibility(
            masterEnabled = false,
            hasSchedules = false,
            hasHistory = true,
            historyOpen = false,
        )

        assertEquals(
            ScheduleContentVisibility(
                actionsVisible = true,
                scheduleControlsVisible = false,
                historyButtonVisible = true,
                historyPanelVisible = false,
                emptyMessageVisible = false,
                listVisible = false,
            ),
            state,
        )
    }

    @Test
    fun `disabled with open history panel keeps panel visible while history rows exist`() {
        val state = computeScheduleContentVisibility(
            masterEnabled = false,
            hasSchedules = false,
            hasHistory = true,
            historyOpen = true,
        )

        assertEquals(
            ScheduleContentVisibility(
                actionsVisible = true,
                scheduleControlsVisible = false,
                historyButtonVisible = true,
                historyPanelVisible = true,
                emptyMessageVisible = false,
                listVisible = false,
            ),
            state,
        )
    }

    @Test
    fun `disabled with no history hides action strip and closes history panel`() {
        val state = computeScheduleContentVisibility(
            masterEnabled = false,
            hasSchedules = false,
            hasHistory = false,
            historyOpen = true,
        )

        assertEquals(
            ScheduleContentVisibility(
                actionsVisible = false,
                scheduleControlsVisible = false,
                historyButtonVisible = false,
                historyPanelVisible = false,
                emptyMessageVisible = false,
                listVisible = false,
            ),
            state,
        )
    }

    @Test
    fun `enabled with empty schedules shows all controls and empty message`() {
        val state = computeScheduleContentVisibility(
            masterEnabled = true,
            hasSchedules = false,
            hasHistory = false,
            historyOpen = false,
        )

        assertEquals(
            ScheduleContentVisibility(
                actionsVisible = true,
                scheduleControlsVisible = true,
                historyButtonVisible = true,
                historyPanelVisible = false,
                emptyMessageVisible = true,
                listVisible = true,
            ),
            state,
        )
    }

    @Test
    fun `enabled with schedules hides empty message and shows list`() {
        val state = computeScheduleContentVisibility(
            masterEnabled = true,
            hasSchedules = true,
            hasHistory = true,
            historyOpen = true,
        )

        assertEquals(
            ScheduleContentVisibility(
                actionsVisible = true,
                scheduleControlsVisible = true,
                historyButtonVisible = true,
                historyPanelVisible = true,
                emptyMessageVisible = false,
                listVisible = true,
            ),
            state,
        )
    }

    @Test
    fun `master toggle right focus targets Add button when schedule actions are visible`() {
        val nextId = resolveMasterToggleNextFocusRightId(
            selfId = 1,
            addButtonVisible = true,
            addButtonId = 2,
            historyButtonVisible = true,
            historyButtonEnabled = true,
            historyButtonId = 3,
            notificationButtonVisible = true,
            notificationButtonId = 4,
        )

        assertEquals(2, nextId)
    }

    @Test
    fun `master toggle right focus targets History button when master is off and history is reachable`() {
        val nextId = resolveMasterToggleNextFocusRightId(
            selfId = 1,
            addButtonVisible = false,
            addButtonId = 2,
            historyButtonVisible = true,
            historyButtonEnabled = true,
            historyButtonId = 3,
            notificationButtonVisible = true,
            notificationButtonId = 4,
        )

        assertEquals(3, nextId)
    }

    @Test
    fun `master toggle right focus targets notification permission button when action strip has no reachable button`() {
        val nextId = resolveMasterToggleNextFocusRightId(
            selfId = 1,
            addButtonVisible = false,
            addButtonId = 2,
            historyButtonVisible = false,
            historyButtonEnabled = false,
            historyButtonId = 3,
            notificationButtonVisible = true,
            notificationButtonId = 4,
        )

        assertEquals(4, nextId)
    }

    @Test
    fun `master toggle right focus stays on self when no action or notification button is visible`() {
        val nextId = resolveMasterToggleNextFocusRightId(
            selfId = 1,
            addButtonVisible = false,
            addButtonId = 2,
            historyButtonVisible = false,
            historyButtonEnabled = false,
            historyButtonId = 3,
            notificationButtonVisible = false,
            notificationButtonId = 4,
        )

        assertEquals(1, nextId)
    }
}
