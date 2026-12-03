package com.sza.filler.ui.common.widget

// Ported from FastMediaSorter (ui/common/widget/SettingsValueStackPolicy.kt, S3863, S4788; FILLER-0084).

/**
 * Decides when a settings selection row moves its value under the caption (`S3863`, `S4788`) so
 * narrow columns at large font scales never split words mid-letter.
 */
internal object SettingsValueStackPolicy {

    private const val ROOM_DIVISOR = 3

    fun shouldStack(contentPx: Int, besideRoomPx: Int, valueNaturalPx: Int, valueWordPx: Int): Boolean {
        if (besideRoomPx >= valueNaturalPx) return false
        return besideRoomPx < valueWordPx || besideRoomPx < contentPx / ROOM_DIVISOR
    }
}
