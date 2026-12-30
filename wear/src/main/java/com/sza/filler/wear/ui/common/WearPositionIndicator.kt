package com.sza.filler.wear.ui.common

import androidx.compose.animation.core.snap
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.ScalingLazyListItemInfo
import androidx.wear.compose.foundation.lazy.ScalingLazyListLayoutInfo
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.PositionIndicatorState
import androidx.wear.compose.material.PositionIndicatorVisibility
import com.sza.ui.wear.WearAppTheme

private val POSITION_INDICATOR_HEIGHT = 50.dp
private val POSITION_INDICATOR_WIDTH = 4.dp
private val POSITION_INDICATOR_HORIZONTAL_PADDING = 2.dp

internal const val LIGHT_POSITION_INDICATOR_TRACK_ALPHA = 0.42f
internal const val DARK_POSITION_INDICATOR_TRACK_ALPHA = 0.30f

@Immutable
internal data class WearPositionIndicatorColors(
    val thumb: Color,
    val track: Color,
)

/**
 * Resolves high-contrast thumb and track colors for curved watch scroll indicators (FILLER-0248).
 * Light palettes use a stronger track opacity so the right-edge arc stays clearly visible over
 * pale tinted backgrounds.
 */
internal fun wearPositionIndicatorColors(
    isLight: Boolean,
    onBackground: Color,
): WearPositionIndicatorColors = WearPositionIndicatorColors(
    thumb = onBackground,
    track = onBackground.copy(
        alpha = if (isLight) LIGHT_POSITION_INDICATOR_TRACK_ALPHA else DARK_POSITION_INDICATOR_TRACK_ALPHA,
    ),
)

internal fun wearDialogTitleColor(isLight: Boolean, onBackground: Color): Color =
    if (isLight) Color.Black else onBackground

/**
 * Theme-contrast-aware curved scroll indicator for [ScalingLazyListState] (FILLER-0248).
 * Uses Wear Compose's recommended [snap] position animation spec for scrollable lists, which also
 * avoids the library's white scroll-highlight blend washing dark thumbs to pale grey on light themes.
 */
@Composable
fun WearPositionIndicator(
    scalingLazyListState: ScalingLazyListState,
    modifier: Modifier = Modifier,
) {
    val indicatorState = remember(scalingLazyListState) {
        ScalingLazyListPositionIndicatorState(scalingLazyListState)
    }
    val colors = themedPositionIndicatorColors()
    // Drawn here, not through a shared helper, so the static scrollbar gate sees it (FILLER-0145).
    PositionIndicator(
        state = indicatorState,
        indicatorHeight = POSITION_INDICATOR_HEIGHT,
        indicatorWidth = POSITION_INDICATOR_WIDTH,
        paddingHorizontal = POSITION_INDICATOR_HORIZONTAL_PADDING,
        modifier = modifier,
        background = colors.track,
        color = colors.thumb,
        positionAnimationSpec = snap(),
    )
}

/** Theme-contrast-aware curved scroll indicator for [ScrollState] (FILLER-0248). */
@Composable
fun WearPositionIndicator(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val indicatorState = remember(scrollState) {
        ScrollPositionIndicatorState(scrollState)
    }
    val colors = themedPositionIndicatorColors()
    PositionIndicator(
        state = indicatorState,
        indicatorHeight = POSITION_INDICATOR_HEIGHT,
        indicatorWidth = POSITION_INDICATOR_WIDTH,
        paddingHorizontal = POSITION_INDICATOR_HORIZONTAL_PADDING,
        modifier = modifier,
        background = colors.track,
        color = colors.thumb,
        positionAnimationSpec = snap(),
    )
}

@Composable
private fun themedPositionIndicatorColors(): WearPositionIndicatorColors = wearPositionIndicatorColors(
    isLight = WearAppTheme.colors.isLight,
    onBackground = MaterialTheme.colors.onBackground,
)

private class ScalingLazyListPositionIndicatorState(
    private val state: ScalingLazyListState,
) : PositionIndicatorState {

    override val positionFraction: Float
        get() {
            val layoutInfo = state.layoutInfo
            if (layoutInfo.visibleItemsInfo.isEmpty()) return 0f
            val decimalFirst = decimalFirstItemIndex(layoutInfo)
            val decimalLast = decimalLastItemIndex(layoutInfo)
            val distanceFromEnd = layoutInfo.totalItemsCount - decimalLast
            val denominator = decimalFirst + distanceFromEnd
            return if (denominator <= 0f) 0f else (decimalFirst / denominator).coerceIn(0f, 1f)
        }

    override fun sizeFraction(scrollableContainerSizePx: Float): Float {
        val layoutInfo = state.layoutInfo
        if (layoutInfo.totalItemsCount == 0) return 1f
        val decimalFirst = decimalFirstItemIndex(layoutInfo)
        val decimalLast = decimalLastItemIndex(layoutInfo)
        return ((decimalLast - decimalFirst) / layoutInfo.totalItemsCount.toFloat()).coerceIn(0f, 1f)
    }

    override fun visibility(scrollableContainerSizePx: Float): PositionIndicatorVisibility {
        val layoutInfo = state.layoutInfo
        val canScroll = layoutInfo.visibleItemsInfo.isNotEmpty() &&
            (state.canScrollBackward || state.canScrollForward)
        return when {
            !canScroll -> PositionIndicatorVisibility.Hide
            state.isScrollInProgress -> PositionIndicatorVisibility.Show
            else -> PositionIndicatorVisibility.AutoHide
        }
    }

    override fun equals(other: Any?): Boolean =
        (other as? ScalingLazyListPositionIndicatorState)?.state == state

    override fun hashCode(): Int = state.hashCode()

    private fun decimalFirstItemIndex(layoutInfo: ScalingLazyListLayoutInfo): Float {
        if (layoutInfo.visibleItemsInfo.isEmpty()) return 0f
        val firstItem = layoutInfo.visibleItemsInfo.first()
        val firstItemStartOffset = firstItem.itemStartOffset(layoutInfo.anchorType)
        val viewportStartOffset = -(layoutInfo.viewportSize.height / 2f)
        val firstItemInvisibleFraction =
            ((viewportStartOffset - firstItemStartOffset) / firstItem.size.coerceAtLeast(1)).coerceAtLeast(0f)
        return firstItem.index.toFloat() + firstItemInvisibleFraction
    }

    private fun decimalLastItemIndex(layoutInfo: ScalingLazyListLayoutInfo): Float {
        if (layoutInfo.visibleItemsInfo.isEmpty()) return 0f
        val lastItem = layoutInfo.visibleItemsInfo.last()
        val lastItemEndOffset = lastItem.itemStartOffset(layoutInfo.anchorType) + lastItem.size
        val viewportEndOffset = layoutInfo.viewportSize.height / 2f
        val lastItemVisibleFraction =
            (1f - ((lastItemEndOffset - viewportEndOffset) / lastItem.size.coerceAtLeast(1))).coerceAtMost(1f)
        return lastItem.index.toFloat() + lastItemVisibleFraction
    }

    private fun ScalingLazyListItemInfo.itemStartOffset(anchorType: ScalingLazyListAnchorType): Float =
        offset - if (anchorType == ScalingLazyListAnchorType.ItemCenter) size / 2f else 0f
}

private class ScrollPositionIndicatorState(
    private val scrollState: ScrollState,
) : PositionIndicatorState {

    override val positionFraction: Float
        get() = if (scrollState.maxValue == 0) {
            0f
        } else {
            (scrollState.value.toFloat() / scrollState.maxValue).coerceIn(0f, 1f)
        }

    override fun sizeFraction(scrollableContainerSizePx: Float): Float {
        val total = scrollableContainerSizePx + scrollState.maxValue
        return if (total <= 0f) 1f else (scrollableContainerSizePx / total).coerceIn(0f, 1f)
    }

    override fun visibility(scrollableContainerSizePx: Float): PositionIndicatorVisibility = when {
        scrollState.maxValue == 0 -> PositionIndicatorVisibility.Hide
        scrollState.isScrollInProgress -> PositionIndicatorVisibility.Show
        else -> PositionIndicatorVisibility.AutoHide
    }

    override fun equals(other: Any?): Boolean =
        (other as? ScrollPositionIndicatorState)?.scrollState == scrollState

    override fun hashCode(): Int = scrollState.hashCode()
}
