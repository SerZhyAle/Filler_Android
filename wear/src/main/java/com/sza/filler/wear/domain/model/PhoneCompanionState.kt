package com.sza.filler.wear.domain.model

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/domain/model/PhoneCompanionState.kt,
// S4011; FILLER-0089). Deliberate differences: package name and PhoneCompanionHint omitted (About handles
// Open/Install directly).

/**
 * Whether a paired phone currently carries the `Filler` companion app (`S4011`).
 */
enum class PhoneCompanionState {
    /** Not resolved yet in this process. */
    UNKNOWN,

    /** A connected phone advertises `filler_phone_companion`. */
    PRESENT,

    /** A phone is connected, but none of its nodes carries the capability. */
    ABSENT,

    /** No phone is connected or Play Services Wearable API is unavailable. */
    PHONE_UNREACHABLE,
}

/**
 * Pure state resolution from connected Data Layer nodes and nodes advertising `filler_phone_companion`.
 */
fun resolvePhoneCompanionState(
    connectedNodeIds: Set<String>,
    capableNodeIds: Set<String>,
): PhoneCompanionState = when {
    connectedNodeIds.isEmpty() -> PhoneCompanionState.PHONE_UNREACHABLE
    connectedNodeIds.any { it in capableNodeIds } -> PhoneCompanionState.PRESENT
    else -> PhoneCompanionState.ABSENT
}
