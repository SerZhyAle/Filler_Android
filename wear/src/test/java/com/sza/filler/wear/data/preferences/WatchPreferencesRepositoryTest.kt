package com.sza.filler.wear.data.preferences

import android.content.Context
import com.sza.filler.wear.domain.model.WearBackgroundMode
import com.sza.ui.wear.WearColorScheme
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

/** Verifies synchronous watch preference persistence and StateFlow emission (FILLER-0088). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchPreferencesRepositoryTest {

    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        context.getSharedPreferences(WatchPreferencesRepository.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `defaults match Play-safe dark solid screen awake off and system language`() {
        val repo = WatchPreferencesRepository(context)

        assertEquals(WearColorScheme.DARK, repo.colorScheme.value)
        assertEquals(WearBackgroundMode.NONE, repo.backgroundMode.value)
        assertFalse(repo.keepScreenAwake.value)
        assertNull(repo.appLanguageTag.value)
        assertNull(WatchPreferencesRepository.readStoredLanguageTag(context))
    }

    @Test
    fun `persisted settings reload identically across repository instances`() {
        val writer = WatchPreferencesRepository(context)
        writer.setColorScheme(WearColorScheme.LIGHT_GREEN)
        writer.setBackgroundMode(WearBackgroundMode.BRANDED_ANIMATION)
        writer.setKeepScreenAwake(true)
        writer.setAppLanguageTag("uk")

        val reader = WatchPreferencesRepository(context)
        assertEquals(WearColorScheme.LIGHT_GREEN, reader.colorScheme.value)
        assertEquals(WearBackgroundMode.BRANDED_ANIMATION, reader.backgroundMode.value)
        assertTrue(reader.keepScreenAwake.value)
        assertEquals("uk", reader.appLanguageTag.value)
        assertEquals("uk", WatchPreferencesRepository.readStoredLanguageTag(context))

        reader.setAppLanguageTag(null)
        assertNull(reader.appLanguageTag.value)
        assertNull(WatchPreferencesRepository.readStoredLanguageTag(context))
    }

    @Test
    fun `preload warms shared preferences without altering fresh defaults`() {
        WatchPreferencesRepository.preload(context)
        val repo = WatchPreferencesRepository(context)

        assertEquals(WearColorScheme.DARK, repo.colorScheme.value)
        assertEquals(WearBackgroundMode.NONE, repo.backgroundMode.value)
        assertFalse(repo.keepScreenAwake.value)
        assertNull(repo.appLanguageTag.value)
    }
}
