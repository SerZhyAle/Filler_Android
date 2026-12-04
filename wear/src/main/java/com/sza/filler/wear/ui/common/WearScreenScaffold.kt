package com.sza.filler.wear.ui.common

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.sza.filler.wear.ui.icons.Bolt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.LocalContentColor
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.TimeTextDefaults
import androidx.wear.compose.material.scrollAway
import com.sza.filler.wear.R
import com.sza.filler.wear.domain.model.WearGeometryMode
import com.sza.filler.wear.ui.theme.WearAppTheme
import kotlin.math.sqrt

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearScreenScaffold.kt,
// S2008, S2273, S2522, S2773, S3100, S4073). Deliberate differences:
// - extends rememberBatteryLevel() into rememberWearBatteryStatus() so charging status (EXTRA_STATUS) is read
//   alongside charge percentage and rendered as a compact bolt glyph beside WearBatteryBar;
// - registers ACTION_BATTERY_CHANGED with ContextCompat.RECEIVER_NOT_EXPORTED for Android 14+ targetSdk 37 safety;
// - replaces rememberClockAtRest's item-1 center-offset check with item-0 top-of-list scroll offset (FILLER-0099)
//   so a shorter item 1 on a 227 dp round screen never hides TimeText and WearBatteryBar at rest.

private const val BATTERY_HIGH_THRESHOLD = 25
private const val BATTERY_LOW_THRESHOLD = 10
private const val BATTERY_FULL_PERCENT = 100

private const val BATTERY_COLOR_HIGH_HEX = 0xFFFFFFFFL
private const val BATTERY_COLOR_MEDIUM_HEX = 0xFFFFC107L
private const val BATTERY_COLOR_LOW_HEX = 0xFFF44336L
private const val BATTERY_TRACK_COLOR_HEX = 0x66000000L

private val BATTERY_COLOR_HIGH = Color(BATTERY_COLOR_HIGH_HEX)
private val BATTERY_COLOR_MEDIUM = Color(BATTERY_COLOR_MEDIUM_HEX)
private val BATTERY_COLOR_LOW = Color(BATTERY_COLOR_LOW_HEX)
private val BATTERY_TRACK_COLOR = Color(BATTERY_TRACK_COLOR_HEX)

private val BATTERY_BAR_WIDTH_DP = 36.dp
private val BATTERY_BAR_HEIGHT_DP = 2.5.dp
private val BATTERY_BAR_CORNER_RADIUS_DP = 1.25.dp
private val BATTERY_BAR_GAP_DP = 1.dp
private val BATTERY_BOLT_SIZE_DP = 10.dp

private val TIME_TEXT_PADDING_DP = 2.dp
private const val CLOCK_SAMPLE_TEXT = "00:00"
private const val CLOCK_TOP_ITEM_INDEX = 0
private val CLOCK_SCROLL_SLOP = 2.dp

private const val ROUND_INSET_FRACTION = 0.10f
private const val PINNED_LUMINANCE_MIDPOINT = 0.5f
private val SQUARE_INSET = 4.dp
private const val ROUND_SQUARE_FRACTION = 0.70f
private const val COMPACT_SCREEN_BREAKPOINT_DP = 225
private const val ORIGINAL_BOARD_INSET_FRACTION = 0.35f

data class WearScreenScrolls(
    val list: ScalingLazyListState,
    val stateBlock: ScrollState,
)

data class WearBatteryStatus(
    val levelPercent: Int = BATTERY_FULL_PERCENT,
    val isCharging: Boolean = false,
)

/**
 * Common root for every watch screen: a Wear [Scaffold] that draws [TimeText] at rest (Play WO-V16, S4073),
 * [WearBatteryBar] with charging state beneath it (S3100), [WearAppBackground] behind the content, and
 * round-safe / rectangular watch insets (S2008, S2273).
 */
@Composable
fun WearScreenScaffold(
    modifier: Modifier = Modifier,
    positionIndicator: (@Composable () -> Unit)? = null,
    pageIndicator: (@Composable () -> Unit)? = null,
    scrollState: ScalingLazyListState? = null,
    showTimeText: Boolean = true,
    contentPadding: PaddingValues = wearScreenInsets(),
    background: Color = Color.Transparent,
    content: @Composable BoxScope.() -> Unit,
) {
    val wallpaperState = LocalWearWallpaperState.current
    val contentColor = when {
        background == Color.Transparent -> MaterialTheme.colors.onBackground
        background.luminance() < PINNED_LUMINANCE_MIDPOINT -> Color.White
        else -> Color.Black
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        positionIndicator = positionIndicator,
        pageIndicator = pageIndicator,
        timeText = if (showTimeText) {
            {
                val textStyle = TimeTextDefaults.timeTextStyle().copy(
                    color = contentColor,
                    shadow = Shadow(
                        color = if (WearAppTheme.colors.isLight) Color.White else Color.Black,
                        offset = Offset.Zero,
                        blurRadius = 6f,
                    ),
                )
                val batteryStatus = rememberWearBatteryStatus()
                val clockTextHeight = with(LocalDensity.current) {
                    rememberTextMeasurer().measure(CLOCK_SAMPLE_TEXT, textStyle).size.height.toDp()
                }
                val original = LocalWearGeometryMode.current == WearGeometryMode.ORIGINAL
                val clockAtRest = rememberClockAtRest(scrollState)
                if (original || clockAtRest) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (scrollState == null || !original) Modifier else Modifier.scrollAway(scrollState),
                            ),
                    ) {
                        TimeText(timeTextStyle = textStyle)
                        WearBatteryBar(
                            status = batteryStatus,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = TIME_TEXT_PADDING_DP + clockTextHeight + BATTERY_BAR_GAP_DP),
                        )
                    }
                }
            }
        } else {
            null
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (background == Color.Transparent && wallpaperState.showsWallpaper) {
                WearAppBackground(
                    background = wallpaperState.background,
                    running = wallpaperState.isResumed,
                    palette = wallpaperState.palette,
                )
            }
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(background)
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                    content = content,
                )
            }
        }
    }
}

@Composable
fun wearScreenInsets(): PaddingValues = PaddingValues(uniformRoundInset())

@Composable
private fun uniformRoundInset(): Dp {
    val configuration = LocalConfiguration.current
    return if (configuration.isScreenRound) {
        val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
        shorterEdge * ROUND_INSET_FRACTION
    } else {
        SQUARE_INSET
    }
}

@Composable
fun wearMaxSquareSide(): Dp {
    val configuration = LocalConfiguration.current
    val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    return if (configuration.isScreenRound) {
        shorterEdge * ROUND_SQUARE_FRACTION
    } else {
        shorterEdge - SQUARE_INSET * 2
    }
}

@Composable
fun wearRingInset(): Dp {
    val configuration = LocalConfiguration.current
    return if (configuration.isScreenRound) {
        val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
        (shorterEdge - wearMaxSquareSide()) / 2
    } else {
        SQUARE_INSET
    }
}

@Composable
fun wearSideBandInset(controlHeight: Dp): Dp {
    val configuration = LocalConfiguration.current
    if (!configuration.isScreenRound) {
        return SQUARE_INSET
    }
    val radius = wearScreenRadius()
    return sagitta(radius, controlHeight.value / 2).dp.coerceAtLeast(SQUARE_INSET)
}

@Composable
fun wearChordInset(edgeOffset: Dp, clearInOriginal: Boolean = false): Dp {
    val configuration = LocalConfiguration.current
    val original = LocalWearGeometryMode.current == WearGeometryMode.ORIGINAL && !clearInOriginal
    if (!configuration.isScreenRound || original) {
        return uniformRoundInset()
    }
    val radius = wearScreenRadius()
    val distanceFromCentre = (radius - edgeOffset.value).coerceIn(0f, radius)
    return sagitta(radius, distanceFromCentre).dp.coerceAtLeast(SQUARE_INSET)
}

@Composable
fun wearBandEdgeOffset(bandWidth: Dp, clearInOriginal: Boolean = false): Dp {
    val configuration = LocalConfiguration.current
    val original = LocalWearGeometryMode.current == WearGeometryMode.ORIGINAL && !clearInOriginal
    if (!configuration.isScreenRound || original) {
        return uniformRoundInset()
    }
    val radius = wearScreenRadius()
    return sagitta(radius, bandWidth.value / 2).dp.coerceAtLeast(SQUARE_INSET)
}

@Composable
fun wearScrollViewportInset(): Dp = if (LocalWearGeometryMode.current == WearGeometryMode.ORIGINAL) {
    0.dp
} else {
    wearRingInset()
}

@Composable
fun wearCenteredSquareSide(): Dp {
    if (LocalWearGeometryMode.current != WearGeometryMode.ORIGINAL) {
        return wearMaxSquareSide()
    }
    val configuration = LocalConfiguration.current
    val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    return shorterEdge - wearRingInset() * ORIGINAL_BOARD_INSET_FRACTION * 2
}

@Composable
fun wearStackedSquareSide(extraHeight: Dp): Dp {
    val configuration = LocalConfiguration.current
    val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    val unbounded = if (!configuration.isScreenRound) {
        shorterEdge - SQUARE_INSET * 2 - extraHeight
    } else if (extraHeight <= 0.dp) {
        wearMaxSquareSide()
    } else {
        val extra = extraHeight.value
        val inner = (2 * shorterEdge.value * shorterEdge.value - extra * extra).coerceAtLeast(0f)
        ((sqrt(inner) - extra) / 2).dp
    }
    return unbounded.coerceAtLeast(0.dp)
}

@Composable
fun wearIsCompactScreen(): Boolean {
    val configuration = LocalConfiguration.current
    return minOf(configuration.screenWidthDp, configuration.screenHeightDp) < COMPACT_SCREEN_BREAKPOINT_DP
}

@Composable
private fun wearScreenRadius(): Float {
    val configuration = LocalConfiguration.current
    return minOf(configuration.screenWidthDp, configuration.screenHeightDp).toFloat() / 2
}

internal fun sagitta(radius: Float, halfChord: Float): Float =
    radius - sqrt((radius * radius - halfChord * halfChord).coerceAtLeast(0f))

/**
 * Pure top-of-list check behind [rememberClockAtRest]: reconstructs item 0's unadjusted scroll offset
 * relative to [beforeContentPaddingPx] (the exact inverse of Wear Compose's `convertToCenterOffset`),
 * so clock visibility tracks whether the list has scrolled past its top padding instead of item 1's
 * height or locale line wrapping (FILLER-0099).
 */
internal fun isWearClockAtRest(
    totalItemsCount: Int,
    hasVisibleItems: Boolean,
    firstItemUnadjustedOffsetPx: Int?,
    firstItemUnadjustedSizePx: Int,
    viewportHeightPx: Int,
    beforeContentPaddingPx: Int,
    anchorIsItemStart: Boolean,
    slopPx: Float,
): Boolean {
    if (totalItemsCount == 0 || !hasVisibleItems) return true
    if (firstItemUnadjustedOffsetPx == null) return false
    val anchorDeltaPx = if (anchorIsItemStart) 0 else firstItemUnadjustedSizePx / 2
    val firstItemScrollOffsetPx =
        firstItemUnadjustedOffsetPx + (viewportHeightPx / 2) - beforeContentPaddingPx - anchorDeltaPx
    return -firstItemScrollOffsetPx <= slopPx
}

/**
 * S4073 / FILLER-0099: shows the clock and battery bar whole while the list rests at the top, and removes
 * them cleanly once item 0 scrolls past [CLOCK_SCROLL_SLOP] so Play WO-V16 never captures a half-clipped
 * clock and a short item 1 never hides the clock at rest on 227 dp displays.
 */
@Composable
private fun rememberClockAtRest(listState: ScalingLazyListState?): Boolean {
    if (listState == null) return true
    val slopPx = with(LocalDensity.current) { CLOCK_SCROLL_SLOP.toPx() }
    val atRest by remember(listState, slopPx) {
        derivedStateOf {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull { it.index == CLOCK_TOP_ITEM_INDEX }
            isWearClockAtRest(
                totalItemsCount = info.totalItemsCount,
                hasVisibleItems = info.visibleItemsInfo.isNotEmpty(),
                firstItemUnadjustedOffsetPx = first?.unadjustedOffset,
                firstItemUnadjustedSizePx = first?.unadjustedSize ?: 0,
                viewportHeightPx = info.viewportSize.height,
                beforeContentPaddingPx = info.beforeContentPadding,
                anchorIsItemStart = info.anchorType == ScalingLazyListAnchorType.ItemStart,
                slopPx = slopPx,
            )
        }
    }
    return atRest
}

/** Monitors watch battery level and charging state via sticky `ACTION_BATTERY_CHANGED` (S3100). */
@Composable
fun rememberWearBatteryStatus(): WearBatteryStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(WearBatteryStatus()) }
    DisposableEffect(context) {
        val parse: (Intent?) -> WearBatteryStatus? = { intent ->
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val plugStatus = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = plugStatus == BatteryManager.BATTERY_STATUS_CHARGING ||
                plugStatus == BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0 && scale > 0) {
                WearBatteryStatus(
                    levelPercent = (level * BATTERY_FULL_PERCENT) / scale,
                    isCharging = charging,
                )
            } else {
                null
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                parse(intent)?.let { status = it }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val initialIntent = runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.getOrNull()
        parse(initialIntent)?.let { status = it }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return status
}

/** Compact battery charge bar + charging bolt directly below [TimeText] (S3100). */
@Composable
fun WearBatteryBar(
    status: WearBatteryStatus,
    modifier: Modifier = Modifier,
) {
    val barColor = when {
        status.isCharging -> WearAppTheme.colors.chargingGreen
        status.levelPercent > BATTERY_HIGH_THRESHOLD ->
            if (WearAppTheme.colors.isLight) MaterialTheme.colors.onBackground else BATTERY_COLOR_HIGH
        status.levelPercent > BATTERY_LOW_THRESHOLD -> BATTERY_COLOR_MEDIUM
        else -> BATTERY_COLOR_LOW
    }
    val clampedLevel = status.levelPercent.coerceIn(0, BATTERY_FULL_PERCENT)
    val fillWidth = BATTERY_BAR_WIDTH_DP * (clampedLevel.toFloat() / BATTERY_FULL_PERCENT)
    val description = if (status.isCharging) {
        stringResource(R.string.wear_battery_charging, clampedLevel)
    } else {
        stringResource(R.string.wear_battery_status, clampedLevel)
    }

    Row(
        modifier = modifier.semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .width(BATTERY_BAR_WIDTH_DP)
                .height(BATTERY_BAR_HEIGHT_DP)
                .clip(RoundedCornerShape(BATTERY_BAR_CORNER_RADIUS_DP))
                .background(BATTERY_TRACK_COLOR),
        ) {
            Box(
                modifier = Modifier
                    .width(fillWidth)
                    .height(BATTERY_BAR_HEIGHT_DP)
                    .clip(RoundedCornerShape(BATTERY_BAR_CORNER_RADIUS_DP))
                    .background(barColor),
            )
        }
        if (status.isCharging) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = WearAppTheme.colors.chargingGreen,
                modifier = Modifier.size(BATTERY_BOLT_SIZE_DP),
            )
        }
    }
}
