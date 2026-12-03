package com.sza.filler.core.util

import android.content.Context
import android.content.res.Resources
import android.content.res.XmlResourceParser
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.util.Locale

// Ported from FastMediaSorter (core/util/UiLanguageCatalog.kt, S1190; FILLER-0084).
// Deliberate differences:
// - uses AppLog instead of Timber;
// - adds internal test hooks (resetForTesting, setTagsForTesting) for unit tests.

/**
 * Interface languages declared in `res/xml/locales_config.xml`.
 *
 * Reading that XML once keeps the app, Android 13+ per-app language picker, and locale gates on a
 * single list.
 */
object UiLanguageCatalog {

    private const val TAG = "UiLanguageCatalog"

    /** Tag used when the requested language is not supported - matches base `values/` resources. */
    const val DEFAULT_TAG = "en"

    @Volatile
    private var cachedTags: List<String>? = null

    /** Parses `locales_config.xml` once; safe to call repeatedly from `attachBaseContext`. */
    fun ensureInitialized(context: Context) {
        if (cachedTags != null) return
        synchronized(this) {
            if (cachedTags == null) {
                cachedTags = parseLocalesConfig(context)
            }
        }
    }

    /** Declared language tags in declaration order; falls back to `[DEFAULT_TAG]` if uninitialized. */
    val supportedTags: List<String>
        get() = cachedTags ?: run {
            AppLog.w(TAG, "Read before initialization, falling back to $DEFAULT_TAG")
            listOf(DEFAULT_TAG)
        }

    /** True when [languageTag] is declared. Compares the language subtag, so `zh-Hans` matches `zh`. */
    fun isSupported(languageTag: String?): Boolean {
        val normalized = normalize(languageTag) ?: return false
        return supportedTags.any { normalize(it) == normalized }
    }

    /** The declared tag whose language subtag matches [languageTag], or null when unsupported. */
    fun resolveTag(languageTag: String?): String? {
        val normalized = normalize(languageTag) ?: return null
        return supportedTags.firstOrNull { normalize(it) == normalized }
    }

    /** The language's own name for its row in the picker - e.g. "Deutsch", not "German". */
    fun displayName(languageTag: String): String {
        val locale = Locale.forLanguageTag(languageTag)
        val name = locale.getDisplayLanguage(locale)
        return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    internal fun resetForTesting() {
        cachedTags = null
    }

    internal fun setTagsForTesting(tags: List<String>) {
        cachedTags = tags
    }

    private fun normalize(languageTag: String?): String? =
        languageTag?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.takeIf { it.isNotEmpty() }

    private fun parseLocalesConfig(context: Context): List<String> {
        val tags = mutableListOf<String>()
        var parser: XmlResourceParser? = null
        try {
            parser = context.resources.getXml(R.xml.locales_config)
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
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
        AppLog.e(TAG, "Failed to parse locales_config, falling back to $DEFAULT_TAG", cause)
    }

    private const val LOCALE_TAG = "locale"
    private const val NAME_ATTRIBUTE = "name"
    private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
}
