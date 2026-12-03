package com.sza.filler.wear.core.util

import android.content.Context
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.util.Log
import com.sza.filler.wear.R
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.util.Locale

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/core/util/WearLanguageCatalog.kt,
// S2054). Deliberate differences:
// - android.util.Log instead of Timber (this app does not carry Timber);
// - adds endonymFor(tag) so the standalone watch LanguageSettingsScreen displays each portfolio locale in its
//   own script without duplicating the tag list outside res/xml/locales_config.xml.

/**
 * The watch interface languages, read from `res/xml/locales_config.xml` rather than restated in code (S2054).
 */
object WearLanguageCatalog {

    const val DEFAULT_TAG = "en"

    @Volatile
    private var cachedTags: List<String>? = null

    /** The declared language tags, in declaration order. Parsed once per process. */
    fun supportedTags(context: Context): List<String> =
        cachedTags ?: synchronized(this) {
            cachedTags ?: parseLocalesConfig(context).also { cachedTags = it }
        }

    /** The declared tag whose language subtag matches [languageTag], or null when undeclared. */
    fun resolveTag(context: Context, languageTag: String?): String? =
        resolveTagIn(supportedTags(context), languageTag)

    /** Pure resolution over an explicit list so JVM tests can exercise mapping without XML resources. */
    fun resolveTagIn(declaredTags: List<String>, languageTag: String?): String? {
        val normalized = normalize(languageTag) ?: return null
        return declaredTags.firstOrNull { normalize(it) == normalized }
    }

    /** Native display name for a portfolio tag, matching `tools/locale/locales.json`. */
    fun endonymFor(tag: String): String = when (tag) {
        "en" -> "English"
        "ru" -> "Русский"
        "uk" -> "Українська"
        "de" -> "Deutsch"
        "it" -> "Italiano"
        "es" -> "Español"
        "fr" -> "Français"
        "pt" -> "Português"
        "ar" -> "العربية"
        "hi" -> "हिन्दी"
        "bn" -> "বাংলা"
        "ur" -> "اردو"
        "zh-Hans" -> "简体中文"
        else -> {
            val locale = Locale.forLanguageTag(tag)
            locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
        }
    }

    private fun normalize(languageTag: String?): String? =
        languageTag?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.takeIf { it.isNotEmpty() }

    internal fun overrideDeclarationForTest(tags: List<String>?) {
        cachedTags = tags
    }

    private fun parseLocalesConfig(context: Context): List<String> {
        val tags = mutableListOf<String>()
        var parser: XmlResourceParser? = null
        try {
            parser = context.resources.getXml(R.xml.locales_config)
            var events = 0
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (++events > MAX_PARSE_EVENTS) {
                    Log.e(LOG_TAG, "locales_config exceeded $MAX_PARSE_EVENTS events, falling back to $DEFAULT_TAG")
                    return listOf(DEFAULT_TAG)
                }
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == LOCALE_TAG) {
                    parser.getAttributeValue(ANDROID_NAMESPACE, NAME_ATTRIBUTE)
                        ?.takeIf { it.isNotBlank() }
                        ?.let { tags += it }
                }
            }
        } catch (e: XmlPullParserException) {
            logParseFailure(e)
        } catch (e: IOException) {
            logParseFailure(e)
        } catch (e: Resources.NotFoundException) {
            logParseFailure(e)
        } finally {
            parser?.close()
        }
        return tags.ifEmpty { listOf(DEFAULT_TAG) }
    }

    private fun logParseFailure(cause: Throwable) {
        Log.e(LOG_TAG, "Failed to parse locales_config, falling back to $DEFAULT_TAG", cause)
    }

    private const val LOG_TAG = "WearLanguageCatalog"
    private const val MAX_PARSE_EVENTS = 512
    private const val LOCALE_TAG = "locale"
    private const val NAME_ATTRIBUTE = "name"
    private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
}
