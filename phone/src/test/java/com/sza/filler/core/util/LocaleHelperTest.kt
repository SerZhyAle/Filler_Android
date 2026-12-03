package com.sza.filler.core.util

import android.content.Context
import com.sza.filler.ui.dialog.UiLanguageItem
import com.sza.filler.ui.dialog.UiLanguagePickerItems
import com.sza.filler.ui.dialog.computeLanguagePickerDialogWidthPx
import com.sza.filler.ui.dialog.computeLanguagePickerMaxHeightPx
import com.sza.filler.ui.dialog.languageSearchKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

// Tests for UiLanguageCatalog, LocaleHelper, UiLanguagePickerItems, and SearchableLanguagePickerDialog helpers (FILLER-0084).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32, 34])
class LocaleHelperTest {

    private lateinit var context: Context
    private lateinit var originalDefaultLocale: Locale

    @Before
    fun setUp() {
        originalDefaultLocale = Locale.getDefault()
        context = RuntimeEnvironment.getApplication()
        UiLanguageCatalog.resetForTesting()
        LocaleHelper.clearCacheForTesting()
        LocaleHelper.resetLanguage(context)
    }

    @After
    fun tearDown() {
        LocaleHelper.resetLanguage(context)
        LocaleHelper.clearCacheForTesting()
        UiLanguageCatalog.resetForTesting()
        Locale.setDefault(originalDefaultLocale)
    }

    @Test
    fun `UiLanguageCatalog parses all 13 declared locales from locales_config`() {
        UiLanguageCatalog.ensureInitialized(context)
        assertEquals(
            listOf("en", "ru", "uk", "de", "it", "es", "fr", "pt", "ar", "hi", "bn", "ur", "zh-Hans"),
            UiLanguageCatalog.supportedTags,
        )
        assertTrue(UiLanguageCatalog.isSupported("zh-Hans"))
        assertTrue(UiLanguageCatalog.isSupported("zh"))
        assertEquals("zh-Hans", UiLanguageCatalog.resolveTag("zh"))
        assertNull(UiLanguageCatalog.resolveTag("ja"))
    }

    @Test
    fun `saveLanguage persists choice bumps revision and resets cleanly`() {
        UiLanguageCatalog.ensureInitialized(context)
        val initialRevision = LocaleHelper.languageRevision.value
        assertTrue(LocaleHelper.isFollowingSystemLanguage(context))

        LocaleHelper.saveLanguage(context, "uk")
        assertFalse(LocaleHelper.isFollowingSystemLanguage(context))
        assertEquals("uk", LocaleHelper.getLanguage(context))
        assertEquals(initialRevision + 1, LocaleHelper.languageRevision.value)

        LocaleHelper.saveLanguage(context, "zh")
        assertEquals("zh-Hans", LocaleHelper.getLanguage(context))

        LocaleHelper.resetLanguage(context)
        assertTrue(LocaleHelper.isFollowingSystemLanguage(context))
        assertEquals(initialRevision + 3, LocaleHelper.languageRevision.value)
    }

    @Test
    fun `localizedContext creates target configuration without mutating process default locale`() {
        UiLanguageCatalog.ensureInitialized(context)
        Locale.setDefault(Locale.ENGLISH)

        val localized = LocaleHelper.localizedContext(context, "de")
        assertEquals("de", localized.resources.configuration.locales[0].language)
        assertEquals(Locale.ENGLISH, Locale.getDefault())
    }

    @Test
    fun `UiLanguagePickerItems puts Follow system first and includes all 13 languages`() {
        UiLanguageCatalog.ensureInitialized(context)
        val items = UiLanguagePickerItems.build(context, Locale.ENGLISH)

        assertEquals(14, items.size)
        assertEquals(LocaleHelper.FOLLOW_SYSTEM_LANGUAGE, items.first().code)
        assertEquals(LocaleHelper.FOLLOW_SYSTEM_LANGUAGE, UiLanguagePickerItems.selectionCode(context))
        assertTrue(items.any { it.code == "zh-Hans" })
    }

    @Test
    fun `languageSearchKeys always includes English name for cross-language search`() {
        val item = UiLanguageItem(
            code = "ru",
            localizedName = "Russisch",
            nativeName = "Русский",
        )
        val keys = languageSearchKeys(item, Locale.GERMAN)
        assertTrue(keys.contains("russian"))
        assertTrue(keys.contains("russisch"))
        assertTrue(keys.contains("русский"))
        assertTrue(keys.contains("ru"))
    }

    @Test
    fun `dialog width and max height calculations clamp cleanly`() {
        assertEquals(400, computeLanguagePickerDialogWidthPx(screenWidthPx = 400, density = 2f))
        assertEquals(1160, computeLanguagePickerDialogWidthPx(screenWidthPx = 1920, density = 2f))
        assertEquals(700, computeLanguagePickerMaxHeightPx(visibleHeightPx = 760, verticalWindowInsetsPx = 60, maxScrollCapPx = 1000))
        assertEquals(500, computeLanguagePickerMaxHeightPx(visibleHeightPx = 900, verticalWindowInsetsPx = 40, maxScrollCapPx = 500))
    }
}
