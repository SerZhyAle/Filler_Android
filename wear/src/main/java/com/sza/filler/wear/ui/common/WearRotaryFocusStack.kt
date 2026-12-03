package com.sza.filler.wear.ui.common

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearRotaryFocusStack.kt, S2763).
// Deliberate differences: package name only.

/**
 * Tracks which rotary consumer currently owns the watch crown/bezel, ordered by composition entry (S2763).
 * Opening a dialog takes focus on top of the stack; closing it restores focus to the list beneath.
 */
class WearRotaryFocusStack {

    private val owners = mutableStateListOf<Any>()

    fun push(token: Any) {
        if (owners.none { it === token }) {
            owners.add(token)
        }
    }

    fun remove(token: Any) {
        val index = owners.indexOfLast { it === token }
        if (index >= 0) {
            owners.removeAt(index)
        }
    }

    fun isTop(token: Any): Boolean = owners.lastOrNull() === token
}

val LocalWearRotaryFocusStack = staticCompositionLocalOf<WearRotaryFocusStack?> { null }
