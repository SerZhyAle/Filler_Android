package com.sza.filler.wear.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import kotlinx.coroutines.launch

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/player/common/RotarySeek.kt,
// S1683, S2049, S2763). Deliberate differences: lives in ui.common alongside WearListColumn and WearRotaryFocusStack
// because Filler has no media player package; omits media-volume seek helpers.

@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.rotaryAction(
    focusRequester: FocusRequester,
    onScroll: (Float) -> Unit,
): Modifier = this
    .onRotaryScrollEvent { event ->
        onScroll(event.verticalScrollPixels)
        true
    }
    .focusRequester(focusRequester)
    .focusable()

@Composable
fun rememberRotaryFocus(): FocusRequester {
    val focusRequester = remember { FocusRequester() }
    val stack = LocalWearRotaryFocusStack.current
    val token = remember { Any() }

    DisposableEffect(stack, token) {
        stack?.push(token)
        onDispose { stack?.remove(token) }
    }

    val owned = stack == null || stack.isTop(token)
    LaunchedEffect(owned) {
        if (owned) {
            focusRequester.requestFocus()
        }
    }
    return focusRequester
}

@Composable
fun Modifier.rotaryActionSteps(
    hapticFeedbackEnabled: Boolean = true,
    onStep: (Int) -> Unit,
): Modifier {
    val focusRequester = rememberRotaryFocus()
    val accumulator = remember { RotaryStepAccumulator() }
    val haptic = LocalHapticFeedback.current
    return this.rotaryAction(focusRequester) { delta ->
        accumulator.add(delta) { step ->
            if (hapticFeedbackEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onStep(step)
        }
    }
}

@Composable
fun Modifier.rotaryActionSwallow(focusRequester: FocusRequester = rememberRotaryFocus()): Modifier =
    this.rotaryAction(focusRequester) { }

/** Wires rotary crown/bezel scrolling into [ScalingLazyListState] (S2049, S2763). */
@Composable
fun Modifier.rotaryActionScroll(listState: ScalingLazyListState): Modifier {
    val focusRequester = rememberRotaryFocus()
    val coroutineScope = rememberCoroutineScope()
    return this.rotaryAction(focusRequester) { delta ->
        coroutineScope.launch { listState.scrollBy(delta) }
    }
}

/** Rotary scroll overload for a plain [ScrollState] container. */
@Composable
fun Modifier.rotaryActionScroll(scrollState: ScrollState): Modifier {
    val focusRequester = rememberRotaryFocus()
    val coroutineScope = rememberCoroutineScope()
    return this.rotaryAction(focusRequester) { delta ->
        coroutineScope.launch { scrollState.scrollBy(delta) }
    }
}

/** Accumulates rotary scroll pixels into discrete whole detent steps. */
class RotaryStepAccumulator(private val stepPixels: Float = DEFAULT_STEP_PIXELS) {

    private var pending = 0f

    fun add(delta: Float, onStep: (Int) -> Unit) {
        if (delta == 0f) return
        if (pending != 0f && (pending > 0f) != (delta > 0f)) {
            pending = 0f
        }
        pending += delta
        while (pending >= stepPixels) {
            pending -= stepPixels
            onStep(1)
        }
        while (pending <= -stepPixels) {
            pending += stepPixels
            onStep(-1)
        }
    }

    private companion object {
        const val DEFAULT_STEP_PIXELS = 48f
    }
}
