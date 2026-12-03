package com.sza.filler.wear.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import java.util.WeakHashMap

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/KeepScreenOnEffect.kt, S1781, S2516).
// Deliberate differences: package name only.

/**
 * Ref-counted window `FLAG_KEEP_SCREEN_ON` claim so multiple composables (e.g. screen settings toggle +
 * active fill run) never prematurely clear each other's flag on navigation (S1781).
 */
@Composable
fun KeepScreenOnEffect(enabled: Boolean) {
    val window = LocalContext.current.findActivity()?.window
    DisposableEffect(window, enabled) {
        if (enabled) window?.let(KeepScreenOnClaims::acquire)
        onDispose {
            if (enabled) window?.let(KeepScreenOnClaims::release)
        }
    }
}

private object KeepScreenOnClaims {
    private val counts = WeakHashMap<Window, Int>()

    fun acquire(window: Window) {
        val count = counts[window] ?: 0
        if (count == 0) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        counts[window] = count + 1
    }

    fun release(window: Window) {
        val count = counts[window] ?: return
        if (count == 1) {
            counts.remove(window)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            counts[window] = count - 1
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
