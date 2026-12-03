package com.sza.filler.utils

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

// Ported from FastMediaSorter (utils/LifecycleExtensions.kt, S1415; FILLER-0082).
// Deliberate differences:
// - only the LifecycleOwner overload is carried; this app uses Activity views directly without Fragments.

/**
 * Collects [flow] on [Lifecycle.State.STARTED] (or [state]) for Activities and other LifecycleOwners.
 * Returns the [Job] so a caller that needs to stop collecting before the lifecycle ends can cancel it.
 */
fun <T> LifecycleOwner.collectOnLifecycle(
    flow: Flow<T>,
    state: Lifecycle.State = Lifecycle.State.STARTED,
    block: suspend (T) -> Unit,
): Job = lifecycleScope.launch {
    repeatOnLifecycle(state) {
        flow.collect { block(it) }
    }
}
