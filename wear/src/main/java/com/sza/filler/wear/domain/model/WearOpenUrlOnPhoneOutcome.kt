package com.sza.filler.wear.domain.model

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/domain/model/WearOpenUrlOnPhoneOutcome.kt,
// S2496; FILLER-0089). Deliberate differences: package name only.

/** Outcome of asking the paired phone to open an external URL or companion action via `RemoteActivityHelper`. */
enum class WearOpenUrlOnPhoneOutcome {
    OPENED,
    NO_CONNECTED_PHONE,
    FAILED,
}
