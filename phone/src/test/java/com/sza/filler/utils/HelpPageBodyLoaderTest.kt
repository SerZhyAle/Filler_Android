package com.sza.filler.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HelpPageBodyLoaderTest {

    @Test
    fun `assetPathFromUrl strips asset prefix and anchor fragment`() {
        assertEquals(
            "help/en/filler.html",
            HelpPageBodyLoader.assetPathFromUrl("file:///android_asset/help/en/filler.html#choose-folder"),
        )
        assertEquals(
            "help/ar/settings.html",
            HelpPageBodyLoader.assetPathFromUrl("file:///android_asset/help/ar/settings.html"),
        )
    }

    @Test
    fun `anchorFromUrl extracts trimmed fragment or null`() {
        assertEquals(
            "editor",
            HelpPageBodyLoader.anchorFromUrl("file:///android_asset/help/en/scheduled-operations.html#editor"),
        )
        assertNull(HelpPageBodyLoader.anchorFromUrl("file:///android_asset/help/en/filler.html"))
        assertNull(HelpPageBodyLoader.anchorFromUrl("file:///android_asset/help/en/filler.html#   "))
    }

    @Test
    fun `mirrored rewrites existing dir attribute to rtl`() {
        val html = "<!doctype html>\n<html lang=\"ar\" dir=\"ltr\">\n<head></head>\n<body></body>\n</html>"
        val out = HelpPageBodyLoader.mirrored(html)
        assertEquals("<!doctype html>\n<html lang=\"ar\" dir=\"rtl\">\n<head></head>\n<body></body>\n</html>", out)
    }

    @Test
    fun `mirrored inserts dir rtl when html tag has no dir attribute`() {
        val html = "<html lang=\"ur\">\n<body>text</body></html>"
        val out = HelpPageBodyLoader.mirrored(html)
        assertEquals("<html lang=\"ur\" dir=\"rtl\">\n<body>text</body></html>", out)
    }

    @Test
    fun `mirrored leaves html without opening html tag unchanged`() {
        val fragment = "<div>no root html tag</div>"
        assertEquals(fragment, HelpPageBodyLoader.mirrored(fragment))
    }

    @Test
    fun `expandAnchor adds open attribute to matching details card in ltr`() {
        val html = """
            <html lang="en" dir="ltr"><body>
            <details class="el" id="editor"><summary>Editor</summary></details>
            <details class="el" id="editor-extra"><summary>Extra</summary></details>
            </body></html>
        """.trimIndent()
        val expected = """
            <html lang="en" dir="ltr"><body>
            <details class="el" id="editor" open><summary>Editor</summary></details>
            <details class="el" id="editor-extra"><summary>Extra</summary></details>
            </body></html>
        """.trimIndent()
        assertEquals(expected, HelpPageBodyLoader.transform(html, anchor = "editor", mirrorBody = false))
    }

    @Test
    fun `expandAnchor mirrors body and expands target card in rtl`() {
        val html = """
            <html lang="ar" dir="ltr"><body>
            <details class="el" id="language"><summary>Language</summary></details>
            </body></html>
        """.trimIndent()
        val expected = """
            <html lang="ar" dir="rtl"><body>
            <details class="el" id="language" open><summary>Language</summary></details>
            </body></html>
        """.trimIndent()
        assertEquals(expected, HelpPageBodyLoader.transform(html, anchor = "language", mirrorBody = true))
    }

    @Test
    fun `expandAnchor leaves html unchanged when anchor is missing or does not match`() {
        val html = """<details class="el" id="reserve" data-id="editor"><summary>Reserve</summary></details>"""
        assertEquals(html, HelpPageBodyLoader.expandAnchor(html, anchor = null))
        assertEquals(html, HelpPageBodyLoader.expandAnchor(html, anchor = "   "))
        assertEquals(html, HelpPageBodyLoader.expandAnchor(html, anchor = "editor"))
        assertEquals(html, HelpPageBodyLoader.expandAnchor(html, anchor = "reserve-extra"))
    }

    @Test
    fun `expandAnchor does not duplicate open attribute on already open card`() {
        val booleanOpen = """<details class="el" id="editor" open><summary>Editor</summary></details>"""
        val valuedOpen = """<details class="el" id="editor" open="open"><summary>Editor</summary></details>"""
        val emptyValuedOpen = """<details open="" id="editor"><summary>Editor</summary></details>"""
        val upperOpen = """<details class="el" id="editor" OPEN><summary>Editor</summary></details>"""
        assertEquals(booleanOpen, HelpPageBodyLoader.expandAnchor(booleanOpen, anchor = "editor"))
        assertEquals(valuedOpen, HelpPageBodyLoader.expandAnchor(valuedOpen, anchor = "editor"))
        assertEquals(emptyValuedOpen, HelpPageBodyLoader.expandAnchor(emptyValuedOpen, anchor = "editor"))
        assertEquals(upperOpen, HelpPageBodyLoader.expandAnchor(upperOpen, anchor = "editor"))
    }

    @Test
    fun `expandAnchor expands card whose id contains open substring`() {
        val html = """<details class="el" id="open-folder"><summary>Open</summary></details>"""
        val expected = """<details class="el" id="open-folder" open><summary>Open</summary></details>"""
        assertEquals(expected, HelpPageBodyLoader.expandAnchor(html, anchor = "open-folder"))
    }
}
