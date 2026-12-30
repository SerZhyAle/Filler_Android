package com.sza.filler.wear.tile

import android.content.Intent

/**
 * Direct quick actions routed from the Wear OS tile into [com.sza.filler.wear.MainActivity] (FILLER-0117).
 * Every write or delete action opens the existing confirmation dialog rather than executing unconfirmed.
 */
enum class WatchTileQuickAction(val wireValue: String) {
    CONFIRM_FILL("confirm_fill"),
    CONFIRM_CLEANUP("confirm_cleanup"),
    ;

    companion object {
        const val EXTRA_TILE_QUICK_ACTION = "com.sza.filler.wear.extra.TILE_QUICK_ACTION"

        fun fromIntent(intent: Intent?): WatchTileQuickAction? =
            fromWireValue(intent?.getStringExtra(EXTRA_TILE_QUICK_ACTION))

        fun fromWireValue(value: String?): WatchTileQuickAction? =
            entries.firstOrNull { it.wireValue == value }
    }
}
