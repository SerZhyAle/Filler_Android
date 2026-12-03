package com.sza.filler.companion

import org.json.JSONException
import org.json.JSONObject

/**
 * Bidirectional Phone-Watch theme and interface-language sync payload stored on `/filler/settings` DataItem
 * (FILLER-0089).
 */
data class WearSettingsSyncPayload(
    val formatVersion: Int = FORMAT_VERSION,
    val colorScheme: String? = null,
    val languageTag: String? = null,
    val updatedAtEpochMillis: Long,
    val sourceDevice: String,
) {
    companion object {
        const val FORMAT_VERSION: Int = 1

        /** Sentinel stored inside [languageTag] when the source device uses "Follow system". */
        const val SYSTEM_LANGUAGE_TAG: String = ""
    }
}

/** Encodes and decodes [WearSettingsSyncPayload] as UTF-8 JSON. */
object WearSettingsSyncCodec {

    private const val KEY_FORMAT_VERSION = "formatVersion"
    private const val KEY_COLOR_SCHEME = "colorScheme"
    private const val KEY_LANGUAGE_TAG = "languageTag"
    private const val KEY_UPDATED_AT = "updatedAtEpochMillis"
    private const val KEY_SOURCE_DEVICE = "sourceDevice"

    fun encode(payload: WearSettingsSyncPayload): ByteArray {
        val json = JSONObject().apply {
            put(KEY_FORMAT_VERSION, WearSettingsSyncPayload.FORMAT_VERSION)
            if (payload.colorScheme != null) {
                put(KEY_COLOR_SCHEME, payload.colorScheme)
            }
            if (payload.languageTag != null) {
                put(KEY_LANGUAGE_TAG, payload.languageTag)
            }
            put(KEY_UPDATED_AT, payload.updatedAtEpochMillis)
            put(KEY_SOURCE_DEVICE, payload.sourceDevice)
        }
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    fun decode(bytes: ByteArray): WearSettingsSyncPayload? {
        val json = try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (_: JSONException) {
            return null
        }
        if (!json.has(KEY_FORMAT_VERSION) || json.isNull(KEY_FORMAT_VERSION)) return null
        val version = try {
            json.getInt(KEY_FORMAT_VERSION)
        } catch (_: JSONException) {
            return null
        }
        if (version != WearSettingsSyncPayload.FORMAT_VERSION) return null
        val sourceDevice = json.stringOrNull(KEY_SOURCE_DEVICE) ?: return null
        if (!json.has(KEY_UPDATED_AT) || json.isNull(KEY_UPDATED_AT)) return null
        val updatedAt = try {
            json.getLong(KEY_UPDATED_AT)
        } catch (_: JSONException) {
            return null
        }
        return WearSettingsSyncPayload(
            formatVersion = version,
            colorScheme = json.stringOrNull(KEY_COLOR_SCHEME),
            languageTag = json.stringOrNull(KEY_LANGUAGE_TAG),
            updatedAtEpochMillis = updatedAt,
            sourceDevice = sourceDevice,
        )
    }

    private fun JSONObject.stringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return opt(key) as? String
    }
}

/**
 * Maps colour theme identifiers between `:phone` (`ColorThemePrefs`) and `:wear` (`WearColorScheme`).
 * Phone `AUTO` has no watch counterpart and therefore maps to `null` when pushing to watch.
 */
object WearThemeMapper {

    val WATCH_SCHEME_NAMES: Set<String> = setOf(
        "DARK",
        "LIGHT",
        "DARK_GREEN",
        "DARK_BLUE",
        "DARK_RED",
        "LIGHT_GREEN",
        "LIGHT_BLUE",
        "LIGHT_RED",
    )

    fun phoneModeToWatchSchemeName(phoneMode: String?): String? {
        val normalized = phoneMode?.trim()?.uppercase() ?: return null
        return normalized.takeIf { it in WATCH_SCHEME_NAMES }
    }

    fun watchSchemeNameToPhoneMode(watchSchemeName: String?): String? {
        val normalized = watchSchemeName?.trim()?.uppercase() ?: return null
        return normalized.takeIf { it in WATCH_SCHEME_NAMES }
    }
}
