package com.sza.filler.companion

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/data/wear/WearDataLayerPaths.kt,
// S1802, S2093, S4011; FILLER-0089). Deliberate differences:
// - scoped solely to Filler's shared paths, capabilities, and companion URIs;
// - lives in :filler-core so :phone and :wear share one single source of truth without duplicating wire constants.

/**
 * Shared Wear OS Data Layer paths, capabilities, and companion launch URIs for `:phone` and `:wear`.
 */
object WearDataLayerPaths {

    /** Capability advertised by `phone/src/main/res/values/wear.xml`. */
    const val CAPABILITY_PHONE_COMPANION = "filler_phone_companion"

    /** Capability advertised by `wear/src/main/res/values/wear.xml`. */
    const val CAPABILITY_WATCH_APP = "filler_watch_app"

    /** Data Item path (bidirectional phone <-> watch) carrying colour scheme and language tag sync state. */
    const val SETTINGS_SYNC = "/filler/settings"

    /** DataMap byte-array key storing the JSON-encoded [WearSettingsSyncPayload]. */
    const val SETTINGS_SYNC_PAYLOAD_KEY = "payload"

    /** Message path (watch -> phone) carrying one watch diagnostic log report. */
    const val LOG_REPORT_REQUEST = "/filler/watch/log_report"

    /** Message path (phone -> watch) carrying the phone's delivery acknowledgement or refusal. */
    const val LOG_REPORT_ACK = "/filler/phone/log_report_ack"

    /** Deep-link URI handled by phone `FillerActivity` when launched from watch `Open on phone`. */
    const val PHONE_LAUNCH_URI = "filler://open"

    /** Play Store URI opened on the paired phone when `Filler` is not installed there yet. */
    const val MARKET_PLAY_URI = "market://details?id=com.sza.filler"

    /** Bounded wait for the phone's acknowledgement after sending a watch log report. */
    const val WEAR_MESSAGE_ACK_TIMEOUT_MS = 10_000L

    /** Origin tag for payloads authored on the phone. */
    const val SOURCE_PHONE = "phone"

    /** Origin tag for payloads authored on the watch. */
    const val SOURCE_WATCH = "watch"
}
