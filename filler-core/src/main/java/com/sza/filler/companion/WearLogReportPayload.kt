package com.sza.filler.companion

import org.json.JSONException
import org.json.JSONObject

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/data/wear/WearLogReportPayload.kt and
// app_v2/src/main/java/com/sza/fastmediasorter/domain/model/WearLogReportPayload.kt, S1802; FILLER-0089).
// Deliberate differences:
// - hosted in :filler-core so phone and watch share one wire contract without duplicating DTOs;
// - uses Android's built-in org.json.JSONObject instead of Gson (never escapes '=', '&', '<', '>' and avoids adding Gson).

/**
 * Watch diagnostic log report sent over the Wear Data Layer (`MessageClient`).
 */
data class WearLogReportPayload(
    val requestId: String,
    val formatVersion: Int = FORMAT_VERSION,
    val appVersionName: String,
    val appVersionCode: Long,
    val deviceModel: String,
    val androidRelease: String,
    val capturedAtEpochMillis: Long,
    val logText: String,
) {
    companion object {
        const val FORMAT_VERSION: Int = 1
    }
}

/** Phone's acknowledgement or refusal sent back to the watch after handling [WearLogReportPayload]. */
data class WearLogReportAck(
    val requestId: String,
    val accepted: Boolean,
    val reason: String? = null,
)

/** Refusal reason literals shared across `:phone` and `:wear`. */
object WearLogReportRefusalReasons {
    const val NOTIFICATIONS_DISABLED = "notifications_disabled"
    const val MALFORMED = "malformed"
    const val UNSUPPORTED_VERSION = "unsupported_version"
    const val NOT_STORED = "not_stored"
}

/** Result of decoding a received [WearLogReportPayload]. */
sealed interface WearLogReportParseResult {
    data class Parsed(val payload: WearLogReportPayload) : WearLogReportParseResult
    data class UnsupportedVersion(val version: Int) : WearLogReportParseResult
    data object Malformed : WearLogReportParseResult
}

/** Encodes and decodes watch log reports and acknowledgements using UTF-8 JSON without HTML escaping. */
object WearLogReportCodec {

    private const val KEY_REQUEST_ID = "requestId"
    private const val KEY_FORMAT_VERSION = "formatVersion"
    private const val KEY_APP_VERSION_NAME = "appVersionName"
    private const val KEY_APP_VERSION_CODE = "appVersionCode"
    private const val KEY_DEVICE_MODEL = "deviceModel"
    private const val KEY_ANDROID_RELEASE = "androidRelease"
    private const val KEY_CAPTURED_AT = "capturedAtEpochMillis"
    private const val KEY_LOG_TEXT = "logText"

    private const val KEY_ACCEPTED = "accepted"
    private const val KEY_REASON = "reason"

    fun serialize(payload: WearLogReportPayload): ByteArray {
        val json = JSONObject().apply {
            put(KEY_REQUEST_ID, payload.requestId)
            put(KEY_FORMAT_VERSION, WearLogReportPayload.FORMAT_VERSION)
            put(KEY_APP_VERSION_NAME, payload.appVersionName)
            put(KEY_APP_VERSION_CODE, payload.appVersionCode)
            put(KEY_DEVICE_MODEL, payload.deviceModel)
            put(KEY_ANDROID_RELEASE, payload.androidRelease)
            put(KEY_CAPTURED_AT, payload.capturedAtEpochMillis)
            put(KEY_LOG_TEXT, payload.logText)
        }
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    fun parse(bytes: ByteArray): WearLogReportParseResult {
        val json = try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (_: JSONException) {
            return WearLogReportParseResult.Malformed
        }

        val requestId = json.stringOrNull(KEY_REQUEST_ID)
        val logText = json.stringOrNull(KEY_LOG_TEXT)
        if (requestId == null || logText == null) {
            return WearLogReportParseResult.Malformed
        }

        val formatVersion = if (json.has(KEY_FORMAT_VERSION) && !json.isNull(KEY_FORMAT_VERSION)) {
            try {
                json.getInt(KEY_FORMAT_VERSION)
            } catch (_: JSONException) {
                return WearLogReportParseResult.Malformed
            }
        } else {
            0
        }

        if (formatVersion != WearLogReportPayload.FORMAT_VERSION) {
            return WearLogReportParseResult.UnsupportedVersion(formatVersion)
        }

        val payload = WearLogReportPayload(
            requestId = requestId,
            formatVersion = formatVersion,
            appVersionName = json.stringOrNull(KEY_APP_VERSION_NAME).orEmpty(),
            appVersionCode = json.optLong(KEY_APP_VERSION_CODE, 0L),
            deviceModel = json.stringOrNull(KEY_DEVICE_MODEL).orEmpty(),
            androidRelease = json.stringOrNull(KEY_ANDROID_RELEASE).orEmpty(),
            capturedAtEpochMillis = json.optLong(KEY_CAPTURED_AT, 0L),
            logText = logText,
        )
        return WearLogReportParseResult.Parsed(payload)
    }

    fun serializeAck(ack: WearLogReportAck): ByteArray {
        val json = JSONObject().apply {
            put(KEY_REQUEST_ID, ack.requestId)
            put(KEY_ACCEPTED, ack.accepted)
            if (ack.reason != null) {
                put(KEY_REASON, ack.reason)
            }
        }
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    fun parseAck(bytes: ByteArray): WearLogReportAck? {
        val json = try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (_: JSONException) {
            return null
        }
        val requestId = json.stringOrNull(KEY_REQUEST_ID) ?: return null
        if (!json.has(KEY_ACCEPTED) || json.isNull(KEY_ACCEPTED)) return null
        val accepted = try {
            json.getBoolean(KEY_ACCEPTED)
        } catch (_: JSONException) {
            return null
        }
        val reason = json.stringOrNull(KEY_REASON)
        return WearLogReportAck(
            requestId = requestId,
            accepted = accepted,
            reason = reason,
        )
    }

    private fun JSONObject.stringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key)
        return value as? String
    }
}
