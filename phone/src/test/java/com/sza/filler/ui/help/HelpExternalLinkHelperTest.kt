package com.sza.filler.ui.help

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpExternalLinkHelperTest {

    @Test
    fun `formatDestination returns null for blank input`() {
        assertNull(HelpExternalLinkHelper.formatDestination(""))
        assertNull(HelpExternalLinkHelper.formatDestination("   "))
    }

    @Test
    fun `formatDestination shows host and trimmed path without query or fragment`() {
        assertEquals(
            "github.com/SerZhyAle/Filler_Android/issues",
            HelpExternalLinkHelper.formatDestination("https://github.com/SerZhyAle/Filler_Android/issues"),
        )
        assertEquals(
            "serzhyale.github.io/Filler_Android/index-ru.html",
            HelpExternalLinkHelper.formatDestination("https://serzhyale.github.io/Filler_Android/index-ru.html"),
        )
        assertEquals(
            "serzhyale.github.io/Filler_Android",
            HelpExternalLinkHelper.formatDestination("https://serzhyale.github.io/Filler_Android/"),
        )
        assertEquals(
            "play.google.com/store/apps/details",
            HelpExternalLinkHelper.formatDestination("https://play.google.com/store/apps/details?id=com.sza.filler#reviews"),
        )
    }

    @Test
    fun `formatDestination shows domain alone for root urls and lowercases host`() {
        assertEquals("example.com", HelpExternalLinkHelper.formatDestination("https://Example.COM/"))
        assertEquals("example.com", HelpExternalLinkHelper.formatDestination("https://EXAMPLE.COM?a=1#b"))
    }

    @Test
    fun `formatDestination omits default ports and keeps custom ports`() {
        assertEquals("example.com/docs", HelpExternalLinkHelper.formatDestination("http://example.com:80/docs"))
        assertEquals("example.com/docs", HelpExternalLinkHelper.formatDestination("https://example.com:443/docs"))
        assertEquals("example.com:8443/docs", HelpExternalLinkHelper.formatDestination("https://example.com:8443/docs"))
    }

    @Test
    fun `formatDestination uses real host when url carries user info`() {
        assertEquals(
            "evil.example/phish",
            HelpExternalLinkHelper.formatDestination("https://github.com@evil.example/phish"),
        )
    }

    @Test
    fun `formatDestination truncates long paths with house-style double dot`() {
        val longUrl = "https://example.com/a/very/long/path/that/goes/on/and/on/and/on/and/on/forever.html"
        val formatted = HelpExternalLinkHelper.formatDestination(longUrl)!!
        assertEquals(64, formatted.length)
        assertTrue(formatted.startsWith("example.com/"))
        assertTrue(formatted.endsWith(".."))
    }

    @Test
    fun `formatDestination keeps full host when host alone exceeds display limit`() {
        val longHost = "very-long-subdomain-one.very-long-subdomain-two.very-long-domain.example.com"
        val formatted = HelpExternalLinkHelper.formatDestination("https://$longHost/secret/page")
        assertEquals(longHost, formatted)
    }

    @Test
    fun `formatDestination formats opaque mailto and malformed urls safely`() {
        assertEquals(
            "mailto:support@example.com",
            HelpExternalLinkHelper.formatDestination("mailto:support@example.com?subject=Help"),
        )
        assertEquals(
            "bad host/page",
            HelpExternalLinkHelper.formatDestination("https://bad host/page"),
        )
    }
}
