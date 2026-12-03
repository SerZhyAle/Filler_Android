package com.sza.filler.wear.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.ScalingParams
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import com.sza.filler.wear.domain.model.WearGeometryMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearListColumn.kt,
// S2466, S2543, S2762, S2763, S4136). Deliberate differences: defines DEFAULT_MIN_TARGET_DP (48 dp) inline
// instead of pulling FastMediaSorter's media grid column fitter.

const val WEAR_LIST_ANCHOR = 2
const val WEAR_LIST_UNTITLED_ANCHOR = 1
const val WEAR_LIST_NO_ANCHOR = 0

private const val ANCHOR_SETTLE_DELAY_MS = 100L
private const val DEFAULT_MIN_TARGET_DP = 48

@Composable
fun rememberWearListState(
    initialCenterItemIndex: Int = WEAR_LIST_ANCHOR,
    positionKey: String? = null,
): ScalingLazyListState {
    val store = LocalWearListPositions.current
    val saved = remember(positionKey, store) { positionKey?.let { store?.peek(it) } }
    val state = rememberScalingLazyListState(
        initialCenterItemIndex = saved?.index ?: initialCenterItemIndex,
        initialCenterItemScrollOffset = saved?.offset ?: 0,
    )
    WearListPositionMemory(state = state, positionKey = positionKey, store = store)
    WearListOpeningAnchor(state = state, index = initialCenterItemIndex, restored = saved != null)
    return state
}

@Composable
private fun WearListOpeningAnchor(state: ScalingLazyListState, index: Int, restored: Boolean) {
    if (restored || index <= WEAR_LIST_NO_ANCHOR) {
        return
    }
    LaunchedEffect(index) {
        snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > index }
        delay(ANCHOR_SETTLE_DELAY_MS)
        state.scrollToItem(index)
    }
}

@Composable
fun WearListSnapToTop(state: ScalingLazyListState, active: Boolean) {
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > 1 }
        delay(ANCHOR_SETTLE_DELAY_MS)
        if (state.layoutInfo.visibleItemsInfo.firstOrNull()?.index == 0) {
            state.scrollToItem(0)
        }
    }
}

@Composable
private fun WearListPositionMemory(
    state: ScalingLazyListState,
    positionKey: String?,
    store: WearListPositionStore?,
) {
    if (positionKey == null || store == null) return

    val settled = remember(positionKey) { mutableStateOf(store.peek(positionKey) == null) }

    LaunchedEffect(positionKey) {
        val saved = store.peek(positionKey) ?: return@LaunchedEffect
        snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > saved.index }
        state.scrollToItem(saved.index, saved.offset)
        settled.value = true
    }

    DisposableEffect(positionKey) {
        onDispose {
            val index = state.centerItemIndex
            val offset = state.centerItemScrollOffset
            if (settled.value && state.layoutInfo.totalItemsCount > 0) {
                store.save(positionKey, index, offset)
            }
        }
    }
}

@Composable
private fun wearListDefaultContentPadding(): PaddingValues {
    val insets = wearScreenInsets()
    val layoutDirection = LocalLayoutDirection.current
    return PaddingValues(
        start = insets.calculateStartPadding(layoutDirection),
        top = insets.calculateTopPadding(),
        end = insets.calculateEndPadding(layoutDirection),
        bottom = insets.calculateBottomPadding() + DEFAULT_MIN_TARGET_DP.dp,
    )
}

@Composable
fun wearListRowWidth(available: Dp): Dp {
    val insets = wearScreenInsets()
    val layoutDirection = LocalLayoutDirection.current
    return available - insets.calculateStartPadding(layoutDirection) - insets.calculateEndPadding(layoutDirection)
}

@Composable
fun wearDialogListContentPadding(): PaddingValues = PaddingValues(
    horizontal = wearRingInset(),
    vertical = wearDialogContentVerticalPadding(),
)

@Composable
private fun wearDialogContentVerticalPadding(): Dp =
    if (LocalWearGeometryMode.current == WearGeometryMode.ORIGINAL) {
        wearBandEdgeOffset(wearMaxSquareSide())
    } else {
        0.dp
    }

@Composable
fun wearBoundedViewportInset(): Dp =
    if (LocalWearGeometryMode.current == WearGeometryMode.ORIGINAL) {
        0.dp
    } else {
        wearBandEdgeOffset(wearMaxSquareSide())
    }

@Composable
fun rememberWearDialogListState(): ScalingLazyListState =
    rememberWearListState(initialCenterItemIndex = WEAR_LIST_NO_ANCHOR)

/** Bounded dialog list column keeping every item inside the round glass chord (S2762, S4136). */
@Composable
fun WearDialogListColumn(
    state: ScalingLazyListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = wearDialogListContentPadding(),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    content: ScalingLazyListScope.() -> Unit,
) {
    WearListColumn(
        state = state,
        modifier = modifier.padding(vertical = wearBoundedViewportInset()),
        contentPadding = contentPadding,
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/** Standard Wear scrolling list with rotary crown/bezel binding and edge-safe scaling (S2466, S2763). */
@Composable
fun WearListColumn(
    state: ScalingLazyListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = wearListDefaultContentPadding(),
    scalingParams: ScalingParams = WearGridScalingParams,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    centered: Boolean = false,
    rotary: Boolean = true,
    content: ScalingLazyListScope.() -> Unit,
) {
    ScalingLazyColumn(
        modifier = if (rotary) modifier.rotaryActionScroll(state) else modifier,
        state = state,
        contentPadding = contentPadding,
        scalingParams = scalingParams,
        verticalArrangement = verticalArrangement,
        autoCentering = if (centered) AutoCenteringParams() else null,
        content = content,
    )
}
