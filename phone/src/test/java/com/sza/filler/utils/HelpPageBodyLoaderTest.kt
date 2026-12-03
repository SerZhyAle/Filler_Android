package com.sza.filler.utils

import org.junit.Assert.assertEquals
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
}
