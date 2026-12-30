package com.sza.filler.utils

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

// Ported from FastMediaSorter (utils/HelpPageBodyLoader.kt, S4288; FILLER-0087).
// Deliberate differences:
// - auto-expands the targeted `<details id="<anchor>">` card when a `#anchor` fragment is present,
//   for both LTR and RTL pages, because WebView JavaScript stays disabled (FILLER-0268).

/**
 * Main-safe read of a bundled help page with its body direction and targeted card state patched
 * for the offline WebView.
 *
 * A WebView never calls `shouldInterceptRequest` for `file:///android_asset/` URLs, and JavaScript
 * stays disabled, so an RTL locale (`ar`, `ur`) or an anchor-targeted open reads the asset
 * (stripping any `#anchor` fragment first), rewrites `<html ...>` to `dir="rtl"` when requested,
 * and adds `open` to the matching `<details id="<anchor>">` card before handing the HTML to
 * `loadDataWithBaseURL`.
 */
object HelpPageBodyLoader {

    /**
     * Page text for [assetUrl], with `<html dir="rtl">` forced when [mirrorBody] is true and the
     * matching `<details id="<anchor>">` card expanded when [assetUrl] carries a `#anchor`.
     * Null when the asset cannot be read so the caller can fall back to `loadUrl`.
     */
    suspend fun load(context: Context, assetUrl: String, mirrorBody: Boolean): String? =
        withContext(Dispatchers.IO) {
            val assetPath = assetPathFromUrl(assetUrl)
            val html = try {
                context.assets.open(assetPath).bufferedReader().use { it.readText() }
            } catch (_: IOException) {
                return@withContext null
            }
            transform(html, anchorFromUrl(assetUrl), mirrorBody)
        }

    internal fun transform(html: String, anchor: String?, mirrorBody: Boolean): String {
        val directional = if (mirrorBody) mirrored(html) else html
        return expandAnchor(directional, anchor)
    }

    internal fun assetPathFromUrl(assetUrl: String): String =
        assetUrl.substringBefore('#').removePrefix(ASSET_PATH_PREFIX)

    internal fun anchorFromUrl(assetUrl: String): String? {
        val hashIndex = assetUrl.indexOf('#')
        if (hashIndex == -1) return null
        return assetUrl.substring(hashIndex + 1).trim().takeIf { it.isNotEmpty() }
    }

    internal fun mirrored(html: String): String {
        val tag = HTML_OPEN_TAG.find(html) ?: return html
        val attrs = tag.groupValues[1]
        val patched = if (DIR_ATTRIBUTE.containsMatchIn(attrs)) {
            DIR_ATTRIBUTE.replace(attrs, RTL_DIR_ATTRIBUTE)
        } else {
            "$attrs $RTL_DIR_ATTRIBUTE"
        }
        return html.replaceFirst(tag.value, "<html$patched>")
    }

    internal fun expandAnchor(html: String, anchor: String?): String {
        val target = anchor?.trim()?.takeIf { it.isNotEmpty() } ?: return html
        val escaped = Regex.escape(target)
        val idPattern = Regex("""(?:^|\s)id\s*=\s*(["'])$escaped\1""")
        val match = DETAILS_OPEN_TAG.findAll(html).firstOrNull { candidate ->
            idPattern.containsMatchIn(candidate.groupValues[1])
        } ?: return html
        val attrs = match.groupValues[1]
        if (OPEN_ATTRIBUTE.containsMatchIn(attrs)) return html
        return html.replaceRange(match.range, "<details$attrs open>")
    }

    private const val ASSET_PATH_PREFIX = "file:///android_asset/"
    private const val RTL_DIR_ATTRIBUTE = "dir=\"rtl\""
    private val HTML_OPEN_TAG = Regex("<html\\b([^>]*)>")
    private val DIR_ATTRIBUTE = Regex("\\bdir\\s*=\\s*([\"'])[^\"']*\\1")
    private val DETAILS_OPEN_TAG = Regex("<details\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val OPEN_ATTRIBUTE = Regex("""(?:^|\s)open(?:\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+))?(?=\s|$)""", RegexOption.IGNORE_CASE)
}
