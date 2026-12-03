package com.sza.filler.ui.help

import org.json.JSONArray
import org.json.JSONObject

// Ported from FastMediaSorter (ui/common/help/HelpMap.kt, CONTEXT-HELP; S0028, FILLER-0087).
// Deliberate differences:
// - parsed with the platform's org.json (Filler has no Gson dependency).

/** Form of the help a surface offers (contract `CONTEXT-HELP` rule 4). */
enum class HelpForm {
    PAGE,
    LAYER,
    BOTH,
    INHERIT,
    NONE,
    ;

    companion object {
        fun parse(value: String?): HelpForm? = entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

/** A sub-page of a surface, such as a section or tab. */
data class HelpSubPage(
    val id: String,
    val name: String,
    val help: String?,
    val anchor: String?,
)

/** One row of the help map: one surface and what its help is. */
data class HelpSurface(
    val id: String,
    val name: String,
    val form: HelpForm,
    val help: String?,
    val anchor: String?,
    val parent: String?,
    val reason: String?,
    val pages: List<HelpSubPage> = emptyList(),
    /** `ask: "off"` (`CONTEXT-HELP` 0.2 item B): neither F1 nor a help button is wired on the surface. */
    val askOff: Boolean = false,
)

/**
 * The shipped help map (`assets/help/help-map.json`, contract `CONTEXT-HELP` rule 17).
 * The same file is read by `tools/help/check-help-map.ps1`, so the app and the gate never disagree.
 */
data class HelpMap(
    val schemaVersion: Int,
    val pageTemplate: String = DEFAULT_TEMPLATE,
    val fallbackLocale: String = DEFAULT_FALLBACK_LOCALE,
    val surfaces: List<HelpSurface>,
) {
    private val byId: Map<String, HelpSurface> = surfaces.associateBy { it.id }

    fun surface(id: String): HelpSurface? = byId[id]

    companion object {
        const val DEFAULT_TEMPLATE = "{locale}/{help}.html"
        const val DEFAULT_FALLBACK_LOCALE = "en"

        /**
         * Parses the map. Unknown members are ignored and a row with an unknown form is skipped,
         * so a map written against a later schema stays readable (contract section 3).
         */
        fun parse(json: String): HelpMap {
            val root = JSONObject(json)
            val rows = root.optJSONArray("surfaces") ?: JSONArray()
            val surfaces = (0 until rows.length()).mapNotNull { index ->
                rows.optJSONObject(index)?.let(::parseSurface)
            }
            return HelpMap(
                schemaVersion = root.optString("schemaVersion").toIntOrNull() ?: 1,
                pageTemplate = root.text("pageTemplate") ?: DEFAULT_TEMPLATE,
                fallbackLocale = root.text("fallbackLocale") ?: DEFAULT_FALLBACK_LOCALE,
                surfaces = surfaces,
            )
        }

        private fun parseSurface(obj: JSONObject): HelpSurface? {
            val id = obj.text("id")
            val form = HelpForm.parse(obj.text("form"))
            if (id.isNullOrBlank() || form == null) return null
            val pagesArray = obj.optJSONArray("pages") ?: JSONArray()
            val pages = (0 until pagesArray.length()).mapNotNull { index ->
                val page = pagesArray.optJSONObject(index)
                val pageId = page?.text("id")
                if (page == null || pageId.isNullOrBlank()) {
                    null
                } else {
                    HelpSubPage(
                        id = pageId,
                        name = page.text("name").orEmpty(),
                        help = page.text("help"),
                        anchor = page.text("anchor"),
                    )
                }
            }
            return HelpSurface(
                id = id,
                name = obj.text("name").orEmpty(),
                form = form,
                help = obj.text("help"),
                anchor = obj.text("anchor"),
                parent = obj.text("parent"),
                reason = obj.text("reason"),
                pages = pages,
                askOff = obj.text("ask").equals("off", ignoreCase = true),
            )
        }

        private fun JSONObject.text(name: String): String? =
            if (isNull(name)) null else opt(name)?.takeIf { it is String || it is Number }?.toString()
    }
}
