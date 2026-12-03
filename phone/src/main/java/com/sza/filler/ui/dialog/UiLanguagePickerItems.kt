package com.sza.filler.ui.dialog

import android.content.Context
import com.sza.filler.R
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.core.util.UiLanguageCatalog
import java.text.Collator
import java.util.Locale

// Ported from FastMediaSorter (ui/dialog/UiLanguagePickerItems.kt, S1190; FILLER-0084).
// Deliberate differences:
// - defines self-contained UiLanguageItem without OCR/translation capabilities (Filler has no OCR/translation).

data class UiLanguageItem(
    val code: String,
    val localizedName: String,
    val nativeName: String,
    val glyph: String = "",
)

/**
 * Turns the declared interface languages in [UiLanguageCatalog] into rows for [SearchableLanguagePickerDialog].
 */
object UiLanguagePickerItems {

    fun build(context: Context, displayLocale: Locale = Locale.getDefault()): List<UiLanguageItem> {
        val languages = sortedLanguageItems(UiLanguageCatalog.supportedTags, displayLocale)
        return listOf(followSystemItem(context)) + languages
    }

    internal fun sortedLanguageItems(tags: List<String>, displayLocale: Locale): List<UiLanguageItem> {
        val collator = Collator.getInstance(displayLocale)
        return tags.map { tag -> item(tag, displayLocale) }
            .sortedWith { left, right -> collator.compare(left.localizedName, right.localizedName) }
    }

    fun item(languageTag: String, displayLocale: Locale = Locale.getDefault()): UiLanguageItem {
        val locale = Locale.forLanguageTag(languageTag)
        return UiLanguageItem(
            code = languageTag,
            localizedName = locale.getDisplayLanguage(displayLocale).capitalized(displayLocale),
            nativeName = UiLanguageCatalog.displayName(languageTag),
            glyph = "",
        )
    }

    fun followSystemItem(context: Context): UiLanguageItem {
        val label = context.getString(R.string.settings_language_default)
        return UiLanguageItem(
            code = LocaleHelper.FOLLOW_SYSTEM_LANGUAGE,
            localizedName = label,
            nativeName = label,
            glyph = FOLLOW_SYSTEM_GLYPH,
        )
    }

    fun selectionCode(context: Context): String =
        if (LocaleHelper.isFollowingSystemLanguage(context)) {
            LocaleHelper.FOLLOW_SYSTEM_LANGUAGE
        } else {
            LocaleHelper.getLanguage(context)
        }

    fun label(context: Context, languageCode: String?): String {
        if (LocaleHelper.isFollowSystemLanguage(languageCode)) {
            return context.getString(R.string.settings_language_default)
        }
        return item(LocaleHelper.resolveSupportedLanguageCode(languageCode)).nativeName
    }

    private fun String.capitalized(locale: Locale): String =
        replaceFirstChar { char -> if (char.isLowerCase()) char.titlecase(locale) else char.toString() }

    private const val FOLLOW_SYSTEM_GLYPH = "\uD83C\uDF10"
}
