package com.sza.filler.core.debug

import android.os.StrictMode
import com.sza.filler.BuildConfig

// Ported from FastMediaSorter (core/debug/StrictModeHelper.kt; FILLER-0084).
// Deliberate differences:
// - binds to com.sza.filler.BuildConfig.DEBUG instead of com.sza.fastmediasorter.BuildConfig.DEBUG.

/**
 * Helper for managing StrictMode during known-safe synchronous operations (for example reading
 * SharedPreferences in attachBaseContext for locale or initializing file logging).
 *
 * Only applies in DEBUG builds - in release builds, no StrictMode policy is mutated.
 */
object StrictModeHelper {

    inline fun <T> allowDiskReads(block: () -> T): T {
        if (!BuildConfig.DEBUG) {
            return block()
        }

        val oldPolicy = StrictMode.getThreadPolicy()
        try {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder(oldPolicy)
                    .permitDiskReads()
                    .build(),
            )
            return block()
        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }
    }

    inline fun <T> allowDiskWrites(block: () -> T): T {
        if (!BuildConfig.DEBUG) {
            return block()
        }

        val oldPolicy = StrictMode.getThreadPolicy()
        try {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder(oldPolicy)
                    .permitDiskWrites()
                    .build(),
            )
            return block()
        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }
    }

    inline fun <T> allowDiskIO(block: () -> T): T {
        if (!BuildConfig.DEBUG) {
            return block()
        }

        val oldPolicy = StrictMode.getThreadPolicy()
        try {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder(oldPolicy)
                    .permitDiskReads()
                    .permitDiskWrites()
                    .build(),
            )
            return block()
        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }
    }
}
