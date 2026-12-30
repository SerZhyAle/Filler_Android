package com.sza.filler.ui.help

import android.content.Context
import android.content.res.Configuration
import android.view.LayoutInflater
import androidx.appcompat.view.ContextThemeWrapper
import com.sza.filler.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Unit tests for keyboard-aware dialog help accessibility labels and tooltips (FILLER-0266).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DialogHelpEntryManagerTest {

    private fun contextWithKeyboard(keyboard: Int): Context {
        val base = RuntimeEnvironment.getApplication()
        val config = Configuration(base.resources.configuration).apply {
            this.keyboard = keyboard
        }
        return ContextThemeWrapper(base.createConfigurationContext(config), R.style.Theme_Filler)
    }

    @Test
    fun resolveHelpLabelOmitsShortcutWithoutPhysicalKeyboard() {
        val noKeys = contextWithKeyboard(Configuration.KEYBOARD_NOKEYS)
        val undefined = contextWithKeyboard(Configuration.KEYBOARD_UNDEFINED)
        assertEquals(noKeys.getString(R.string.help), DialogHelpEntryManager.resolveHelpLabel(noKeys))
        assertEquals(undefined.getString(R.string.help), DialogHelpEntryManager.resolveHelpLabel(undefined))
    }

    @Test
    fun resolveHelpLabelIncludesShortcutWithPhysicalKeyboard() {
        val qwerty = contextWithKeyboard(Configuration.KEYBOARD_QWERTY)
        val twelveKey = contextWithKeyboard(Configuration.KEYBOARD_12KEY)
        assertEquals(qwerty.getString(R.string.help_with_key), DialogHelpEntryManager.resolveHelpLabel(qwerty))
        assertEquals(twelveKey.getString(R.string.help_with_key), DialogHelpEntryManager.resolveHelpLabel(twelveKey))
    }

    @Test
    fun helpButtonLayoutDefaultsToPlainHelpAndUpdatesDynamically() {
        val touchContext = contextWithKeyboard(Configuration.KEYBOARD_NOKEYS)
        val button = LayoutInflater.from(touchContext).inflate(R.layout.view_dialog_help_button, null)
        assertEquals(touchContext.getString(R.string.help), button.contentDescription.toString())
        assertEquals(touchContext.getString(R.string.help), button.tooltipText.toString())

        val keyboardContext = contextWithKeyboard(Configuration.KEYBOARD_QWERTY)
        DialogHelpEntryManager.applyHelpAccessibilityLabel(button, keyboardContext)
        assertEquals(keyboardContext.getString(R.string.help_with_key), button.contentDescription.toString())
        assertEquals(keyboardContext.getString(R.string.help_with_key), button.tooltipText.toString())

        DialogHelpEntryManager.applyHelpAccessibilityLabel(button, touchContext)
        assertEquals(touchContext.getString(R.string.help), button.contentDescription.toString())
        assertEquals(touchContext.getString(R.string.help), button.tooltipText.toString())
    }
}
