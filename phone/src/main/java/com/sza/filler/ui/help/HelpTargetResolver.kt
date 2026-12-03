package com.sza.filler.ui.help

import android.content.res.AssetManager
import com.sza.filler.about.FillerProductLinks

// Ported from FastMediaSorter (ui/common/help/HelpTargetResolver.kt, CONTEXT-HELP rule 17; S0028, S0041, FILLER-0087).
// Deliberate differences:
// - honours the nearest non-blank anchor along an `inherit` parent chain (S0041, CONTEXT-HELP items A & K);
// - normalizes `zh-Hans` to `zh` to match Filler's bundled `assets/help/zh/` folder and FillerProductLinks;
// - resolves siteUrl via FillerProductLinks.productPage(lang) rather than unhosted portal paths.

/** Where a help request lands: the bundled offline HTML asset and its published product site counterpart. */
data class HelpTarget(
    val helpId: String,
    val form: HelpForm,
    val anchor: String?,
    val assetUrl: String,
    val siteUrl: String,
)

/**
 * The one resolver every F1 handler and every `?` action calls (`CONTEXT-HELP` rule 17):
 * surface id, language, and optional element anchor in, [HelpTarget] out.
 *
 * @param availablePages asset paths relative to the help root (`en/filler.html`, `ru/settings.html`, ..);
 *   a page missing in the app language falls back to [HelpMap.fallbackLocale] (`CONTEXT-HELP` rule 13).
 */
class HelpTargetResolver(
    private val map: HelpMap,
    private val availablePages: Set<String>,
) {

    /**
     * The help target of [surfaceId] in [language], or null when the surface has no help of its own
     * or inherited, carries `ask: "off"`, or has no bundled asset page.
     */
    fun resolve(surfaceId: String, language: String, elementAnchor: String? = null): HelpTarget? {
        if (map.surface(surfaceId)?.askOff == true) return null
        val lang = normalizeLanguage(language)
        val ref = helpRefFor(surfaceId) ?: return null
        val page = bundledPage(ref.helpId, lang) ?: return null
        val anchor = elementAnchor?.takeIf { it.isNotBlank() } ?: ref.anchor
        val fragment = anchor?.let { "#$it" }.orEmpty()
        return HelpTarget(
            helpId = ref.helpId,
            form = ref.form,
            anchor = anchor,
            assetUrl = ASSET_ROOT + page + fragment,
            siteUrl = FillerProductLinks.productPage(lang),
        )
    }

    /** True when [surfaceId] reaches a bundled page in the fallback locale. */
    fun hasPage(surfaceId: String): Boolean = resolve(surfaceId, map.fallbackLocale) != null

    private fun bundledPage(helpId: String, lang: String): String? =
        pagePath(lang, helpId).takeIf { it in availablePages }
            ?: pagePath(map.fallbackLocale, helpId).takeIf { it in availablePages }

    private fun helpRefFor(surfaceId: String): ResolvedRef? = subPageRef(surfaceId) ?: rowRef(surfaceId)

    private fun subPageRef(surfaceId: String): ResolvedRef? =
        map.surfaces.firstNotNullOfOrNull { row ->
            row.pages.firstOrNull { it.id == surfaceId }?.let { sub ->
                sub.help?.let { helpId ->
                    ResolvedRef(helpId, row.form, sub.anchor?.takeIf { it.isNotBlank() })
                }
            }
        }

    private fun rowRef(surfaceId: String): ResolvedRef? {
        val walk = followInherit(map.surface(surfaceId)) ?: return null
        val row = walk.end
        val usable = row.form != HelpForm.NONE && row.form != HelpForm.INHERIT
        val helpId = row.help
        return if (usable && !helpId.isNullOrBlank()) ResolvedRef(helpId, row.form, walk.anchor) else null
    }

    /** Walks `inherit` rows up to the first row that is not one; a cycle or missing parent ends at null. */
    private fun followInherit(start: HelpSurface?): Walk? {
        val visited = mutableSetOf<String>()
        var row = start
        var anchor: String? = null
        while (row != null && row.form == HelpForm.INHERIT) {
            if (anchor == null) anchor = row.anchor?.takeIf { it.isNotBlank() }
            row = if (visited.add(row.id)) row.parent?.let(map::surface) else null
        }
        return row?.let { Walk(it, anchor ?: it.anchor?.takeIf { a -> a.isNotBlank() }) }
    }

    private fun pagePath(locale: String, helpId: String): String =
        map.pageTemplate.replace("{locale}", locale).replace("{help}", helpId)

    private fun normalizeLanguage(language: String): String {
        val lower = language.trim().lowercase()
        return if (lower.startsWith("zh")) "zh" else lower.substringBefore('-')
    }

    private class Walk(val end: HelpSurface, val anchor: String?)

    private data class ResolvedRef(val helpId: String, val form: HelpForm, val anchor: String?)

    companion object {
        const val HELP_ROOT = "help"
        const val MAP_ASSET = "$HELP_ROOT/help-map.json"
        const val ASSET_ROOT = "file:///android_asset/$HELP_ROOT/"

        /** Reads the shipped map and lists the bundled HTML pages of every locale folder. */
        fun fromAssets(assets: AssetManager): HelpTargetResolver {
            val json = assets.open(MAP_ASSET).bufferedReader().use { it.readText() }
            val map = HelpMap.parse(json)
            val pages = assets.list(HELP_ROOT).orEmpty().flatMap { locale ->
                assets.list("$HELP_ROOT/$locale").orEmpty()
                    .filter { it.endsWith(".html") }
                    .map { "$locale/$it" }
            }.toSet()
            return HelpTargetResolver(map, pages)
        }
    }
}
