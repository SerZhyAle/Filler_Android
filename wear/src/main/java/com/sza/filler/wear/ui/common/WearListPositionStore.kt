package com.sza.filler.wear.ui.common

import androidx.compose.runtime.staticCompositionLocalOf

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearListPositionStore.kt,
// S2543). Deliberate differences: no Hilt @Singleton/@Inject annotations (owned by FillerWearApplication).

data class WearListPosition(val index: Int, val offset: Int)

/**
 * Remembers where each watch list was left for the lifetime of the process (S2543).
 */
class WearListPositionStore {

    private val positions =
        object : LinkedHashMap<String, WearListPosition>(INITIAL_CAPACITY, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, WearListPosition>): Boolean =
                size > MAX_ENTRIES
        }

    @Synchronized
    fun save(key: String, index: Int, offset: Int) {
        positions[key] = WearListPosition(index, offset)
    }

    @Synchronized
    fun peek(key: String): WearListPosition? = positions[key]

    @Synchronized
    fun clear(key: String) {
        positions.remove(key)
    }

    private companion object {
        const val MAX_ENTRIES = 32
        const val INITIAL_CAPACITY = 16
        const val LOAD_FACTOR = 0.75f
    }
}

val LocalWearListPositions = staticCompositionLocalOf<WearListPositionStore?> { null }
