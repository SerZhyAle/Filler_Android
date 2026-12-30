package com.sza.filler.ui.common.input

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputHelpRegistryTest {

    private val disallowedKeyChars = Regex("[\u2191\u2193\u2190\u2192\u21B5\u23CE\u2026\u2013\u2014]")

    @Test
    fun `every UiSurface has non-empty sections and entries including F1`() {
        for (surface in UiSurface.entries) {
            val sections = InputHelpRegistry.get(surface)
            assertTrue("Expected sections for $surface", sections.isNotEmpty())
            for (section in sections) {
                assertTrue("Expected non-empty entries in section ${section.titleRes} for $surface", section.entries.isNotEmpty())
            }
            val keys = sections.flatMap { section -> section.entries.map { it.keys } }
            assertTrue("Expected F1 shortcut entry for $surface", keys.any { it.contains("F1") })
        }
    }

    @Test
    fun `sections have no duplicate keys and follow INPUT-CHORD rule 5 key labels`() {
        for (surface in UiSurface.entries) {
            val sections = InputHelpRegistry.get(surface)
            for (section in sections) {
                val sectionKeys = section.entries.map { it.keys }
                assertEqualsOrUnique(surface, section.titleRes, sectionKeys)
                for (keyLabel in sectionKeys) {
                    assertTrue("Expected non-blank key label for $surface", keyLabel.isNotBlank())
                    assertFalse(
                        "Key label '$keyLabel' in $surface violates INPUT-CHORD rule 5 canonical Latin labels",
                        disallowedKeyChars.containsMatchIn(keyLabel),
                    )
                }
            }
        }
    }

    @Test
    fun `mouse section uses plain Side Back label instead of technical XButton1`() {
        for (surface in UiSurface.entries) {
            val keys = InputHelpRegistry.get(surface).flatMap { section -> section.entries.map { it.keys } }
            assertFalse("Technical label XButton1 must not appear in $surface", keys.contains("XButton1"))
            assertTrue("Expected plain Side Back label in $surface", keys.contains("Side Back"))
        }
    }

    private fun assertEqualsOrUnique(surface: UiSurface, titleRes: Int, keys: List<String>) {
        assertTrue(
            "Duplicate key label in section $titleRes of $surface: $keys",
            keys.toSet().size == keys.size,
        )
    }
}
