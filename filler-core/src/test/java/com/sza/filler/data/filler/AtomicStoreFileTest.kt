package com.sza.filler.data.filler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * The rename that API 24 and 25 use in place of `Files.move` (FILLER-0138). Replacing an existing file is a property of
 * Android's file system, not of the host's, so it is checked on a device; the host proves that a refusal is reported.
 */
class AtomicStoreFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `the rename moves the new file into place`() {
        val source = folder.newFile("store.json.new").apply { writeText("saved") }
        val target = File(folder.root, "store.json")

        renameReplacing(source, target)

        assertEquals("saved", target.readText())
        assertFalse(source.exists())
    }

    @Test
    fun `a refused rename is an error and keeps the old file`() {
        val missing = File(folder.root, "store.json.new")
        val target = folder.newFile("store.json").apply { writeText("old") }

        assertThrows(IOException::class.java) { renameReplacing(missing, target) }

        assertEquals("old", target.readText())
    }
}
