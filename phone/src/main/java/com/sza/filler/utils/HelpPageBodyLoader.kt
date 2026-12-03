package com.sza.filler.utils

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

// Ported from FastMediaSorter (utils/HelpPageBodyLoader.kt, S4288; FILLER-0087).

/**
 * Main-safe read of a bundled help page with its body direction set for the reading locale.
 *
 * A WebView never calls `shouldInterceptRequest` for `file:///android_asset/` URLs, so an RTL
 * app locale (`ar`, `ur`) reads the asset (stripping any `#anchor` fragment first) and rewrites
 * `<html ...>` to `dir="rtl"` before handing it to `loadDataWithBaseURL`.
 */
object HelpPageBodyLoader {

    /**
     * Page text for [assetUrl], with `<html dir="rtl">` forced when [mirrorBody] is true.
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
            if (mirrorBody) mirrored(html) else html
        }

    internal fun assetPathFromUrl(assetUrl: String): String =
        assetUrl.substringBefore('#').removePrefix(ASSET_PATH_PREFIX)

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

    private const val ASSET_PATH_PREFIX = "file:///android_asset/"
    private const val RTL_DIR_ATTRIBUTE = "dir=\"rtl\""
    private val HTML_OPEN_TAG = Regex("<html\\b([^>]*)>")
    private val DIR_ATTRIBUTE = Regex("\\bdir\\s*=\\s*([\"'])[^\"']*\\1")
}
