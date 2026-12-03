package com.sza.filler.ui.help

import com.sza.filler.about.FillerProductLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Tests for HelpTargetResolver: page, inherit walk (S0041), ask: "off", zh-Hans normalization,
// fallbackLocale resolution, siteUrl routing, and broken/cycle/none chains.
class HelpTargetResolverTest {

    private val defaultPages = setOf(
        "en/filler.html",
        "ru/filler.html",
        "zh/filler.html",
        "en/scheduled-operations.html",
        "en/settings.html",
    )

    private fun page(id: String, help: String = "filler", anchor: String? = null, askOff: Boolean = false) =
        HelpSurface(id, id, HelpForm.PAGE, help, anchor, null, null, askOff = askOff)

    private fun inherit(id: String, parent: String?, anchor: String? = null, askOff: Boolean = false) =
        HelpSurface(id, id, HelpForm.INHERIT, null, anchor, parent, "reason", askOff = askOff)

    private fun none(id: String) = HelpSurface(id, id, HelpForm.NONE, null, null, null, "reason")

    private fun resolver(
        vararg rows: HelpSurface,
        pages: Set<String> = defaultPages,
        fallbackLocale: String = HelpMap.DEFAULT_FALLBACK_LOCALE,
    ) = HelpTargetResolver(
        HelpMap(
            schemaVersion = 1,
            pageTemplate = HelpMap.DEFAULT_TEMPLATE,
            fallbackLocale = fallbackLocale,
            surfaces = rows.toList(),
        ),
        pages,
    )

    @Test
    fun `a page row resolves to localized asset url, anchor, and product page site url`() {
        val target = resolver(page("FillerActivity", help = "filler", anchor = "start")).resolve("FillerActivity", "ru")
        assertEquals(
            HelpTarget(
                helpId = "filler",
                form = HelpForm.PAGE,
                anchor = "start",
                assetUrl = "file:///android_asset/help/ru/filler.html#start",
                siteUrl = FillerProductLinks.productPage("ru"),
            ),
            target,
        )
    }

    @Test
    fun `chinese script tags normalize to zh help folder`() {
        val target = resolver(page("FillerActivity")).resolve("FillerActivity", "zh-Hans")
        assertEquals("file:///android_asset/help/zh/filler.html", target?.assetUrl)
        assertEquals(FillerProductLinks.productPage("zh"), target?.siteUrl)
    }

    @Test
    fun `missing locale asset falls back to fallbackLocale`() {
        val target = resolver(page("ScheduleActivity", help = "scheduled-operations")).resolve("ScheduleActivity", "de")
        assertEquals("file:///android_asset/help/en/scheduled-operations.html", target?.assetUrl)
        assertTrue(resolver(page("ScheduleActivity", help = "scheduled-operations")).hasPage("ScheduleActivity"))
    }

    @Test
    fun `returns null when neither target locale nor fallbackLocale asset is bundled`() {
        val r = resolver(page("FillerActivity", help = "missing"))
        assertNull(r.resolve("FillerActivity", "en"))
        assertFalse(r.hasPage("FillerActivity"))
    }

    @Test
    fun `an inherit row opens the anchor its own row names`() {
        val target = resolver(page("FillerActivity"), inherit("WearMainActivity", "FillerActivity", anchor = "watch"))
            .resolve("WearMainActivity", "en")
        assertEquals("file:///android_asset/help/en/filler.html#watch", target?.assetUrl)
        assertEquals("watch", target?.anchor)
    }

    @Test
    fun `an inherit row anchor wins over the parent row anchor`() {
        val target = resolver(
            page("FillerActivity", anchor = "start"),
            inherit("WearMainActivity", "FillerActivity", anchor = "watch"),
        ).resolve("WearMainActivity", "en")
        assertEquals("watch", target?.anchor)
    }

    @Test
    fun `the nearest inherit row that names an anchor wins along a chain`() {
        val rows = arrayOf(page("FillerActivity"), inherit("Mid", "FillerActivity", anchor = "mid"), inherit("Leaf", "Mid"))
        assertEquals("mid", resolver(*rows).resolve("Leaf", "en")?.anchor)
        val own = arrayOf(
            page("FillerActivity"),
            inherit("Mid", "FillerActivity", anchor = "mid"),
            inherit("Leaf", "Mid", anchor = "leaf"),
        )
        assertEquals("leaf", resolver(*own).resolve("Leaf", "en")?.anchor)
    }

    @Test
    fun `a blank anchor is treated as absent and element anchor wins over row anchor`() {
        val blank = resolver(page("FillerActivity", anchor = "start"), inherit("Watch", "FillerActivity", anchor = " "))
            .resolve("Watch", "en")
        assertEquals("start", blank?.anchor)

        val element = resolver(page("FillerActivity", anchor = "start"), inherit("Watch", "FillerActivity", anchor = "watch"))
            .resolve("Watch", "en", elementAnchor = "reserve")
        assertEquals("reserve", element?.anchor)
        assertEquals("file:///android_asset/help/en/filler.html#reserve", element?.assetUrl)
    }

    @Test
    fun `ask off suppresses resolution even on a valid page or inherit surface`() {
        val r = resolver(
            page("SuppressedPage", askOff = true),
            page("FillerActivity"),
            inherit("SuppressedDialog", "FillerActivity", anchor = "watch", askOff = true),
        )
        assertNull(r.resolve("SuppressedPage", "en"))
        assertNull(r.resolve("SuppressedDialog", "en"))
        assertFalse(r.hasPage("SuppressedPage"))
    }

    @Test
    fun `an inherit chain that ends in none has no help`() {
        val r = resolver(none("Dialog"), inherit("Watch", "Dialog", anchor = "watch"))
        assertNull(r.resolve("Watch", "en"))
        assertFalse(r.hasPage("Watch"))
    }

    @Test
    fun `an inherit cycle or missing parent has no help`() {
        val cycle = resolver(inherit("A", "B", anchor = "a"), inherit("B", "A", anchor = "b"))
        assertNull(cycle.resolve("A", "en"))
        assertNull(resolver(inherit("Watch", "Nowhere", anchor = "watch")).resolve("Watch", "en"))
        assertNull(resolver(inherit("Watch", null, anchor = "watch")).resolve("Watch", "en"))
    }

    @Test
    fun `an unknown surface has no help`() {
        assertNull(resolver(page("FillerActivity")).resolve("Other", "en"))
    }
}
