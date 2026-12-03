package com.sza.filler.wear.domain.model

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/domain/model/WearColorScheme.kt, S2522).
// Deliberate differences: package name only.

/**
 * The colour scheme the watch interface is drawn in (S2522).
 *
 * Eight members: a plain light and dark pair, and three accent families in both. Wear OS gives the
 * user no system light/dark switch and reports night on current devices, so AUTO is deliberately absent.
 */
enum class WearColorScheme(val isLight: Boolean) {
    DARK(isLight = false),
    LIGHT(isLight = true),
    DARK_GREEN(isLight = false),
    DARK_BLUE(isLight = false),
    DARK_RED(isLight = false),
    LIGHT_GREEN(isLight = true),
    LIGHT_BLUE(isLight = true),
    LIGHT_RED(isLight = true);

    companion object {
        /** Reproduces the dark appearance the watch defaults to before a scheme is chosen. */
        val DEFAULT = DARK

        /** Resolves a persisted or phone-synced name, falling back to [DEFAULT] for unknown values (such as AUTO). */
        fun fromNameOrDefault(name: String?): WearColorScheme =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
