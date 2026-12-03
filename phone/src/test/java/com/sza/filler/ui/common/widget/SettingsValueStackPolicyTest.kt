package com.sza.filler.ui.common.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Unit tests for SettingsValueStackPolicy (FILLER-0084).
class SettingsValueStackPolicyTest {

    @Test
    fun `keeps value beside caption when full value fits`() {
        assertFalse(
            SettingsValueStackPolicy.shouldStack(
                contentPx = 600,
                besideRoomPx = 220,
                valueNaturalPx = 180,
                valueWordPx = 120,
            ),
        )
    }

    @Test
    fun `stacks value when beside room splits widest unbreakable word`() {
        assertTrue(
            SettingsValueStackPolicy.shouldStack(
                contentPx = 600,
                besideRoomPx = 210,
                valueNaturalPx = 240,
                valueWordPx = 220,
            ),
        )
    }

    @Test
    fun `stacks value when beside room is under one third of row content`() {
        assertTrue(
            SettingsValueStackPolicy.shouldStack(
                contentPx = 600,
                besideRoomPx = 150,
                valueNaturalPx = 240,
                valueWordPx = 90,
            ),
        )
    }
}
