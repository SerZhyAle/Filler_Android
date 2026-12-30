package com.sza.filler.wear.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CircularProgressIndicator
import androidx.wear.protolayout.material.Colors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.ProgressIndicatorColors
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.EdgeContentLayout
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import com.sza.filler.wear.MainActivity
import com.sza.filler.wear.R

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/tile/WearTileLayoutBuilder.kt,
// S1955, S2511, S2589, S3555; FILLER-0089, FILLER-0117). Deliberate differences:
// - builds Filler's storage progress arc (EdgeContentLayout + CircularProgressIndicator) and context-aware
//   quick actions (Idle Fill/Open, Running Stop via LoadAction, Pending Cleanup, Unavailable Open);
// - constructed directly without Hilt @Inject / @ApplicationContext.

/**
 * Builds the ProtoLayout tree for [FillerTileService], showing watch storage free space, a circular
 * progress arc, and context-aware quick actions (Fill, Stop, Clean up, Open).
 */
class WearTileLayoutBuilder(
    private val context: Context,
) {

    fun build(
        content: FillerTileContent,
        deviceParameters: DeviceParametersBuilders.DeviceParameters,
    ): LayoutElementBuilders.Layout {
        val mode = FillerTileStateResolver.resolveMode(content)
        val header = buildHeaderRow()
        val compact = isCompactScreen(deviceParameters)
        val body = buildStatusColumn(content, mode, compact)

        val tileContent: LayoutElementBuilders.LayoutElement = if (mode == FillerTileMode.UNAVAILABLE) {
            PrimaryLayout.Builder(deviceParameters)
                .setResponsiveContentInsetEnabled(true)
                .setPrimaryLabelTextContent(header)
                .setContent(body)
                .setPrimaryChipContent(buildOpenChip(deviceParameters, primary = true))
                .build()
        } else {
            val centerWithActions = LayoutElementBuilders.Column.Builder()
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .addContent(body)
                .addContent(
                    LayoutElementBuilders.Spacer.Builder()
                        .setHeight(DimensionBuilders.dp(ACTION_TOP_GAP_DP))
                        .build(),
                )
                .addContent(buildActionArea(mode, deviceParameters, compact))
                .build()

            val edgeBuilder = EdgeContentLayout.Builder(deviceParameters)
                .setResponsiveContentInsetEnabled(true)
                .setPrimaryLabelTextContent(header)
                .setContent(centerWithActions)

            FillerTileStateResolver.progressRatio(content)?.let { ratio ->
                edgeBuilder.setEdgeContent(buildProgressArc(ratio, mode))
            }
            edgeBuilder.build()
        }

        val rootModifiers = ModifiersBuilders.Modifiers.Builder()
            .setClickable(
                ModifiersBuilders.Clickable.Builder()
                    .setOnClick(buildLaunchAction())
                    .setId(FillerTileClickIds.TILE_ROOT)
                    .build(),
            )
            .build()

        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHeight(DimensionBuilders.expand())
            .setModifiers(rootModifiers)
            .addContent(tileContent)
            .build()

        return LayoutElementBuilders.Layout.Builder()
            .setRoot(root)
            .build()
    }

    private fun buildProgressArc(
        ratio: Float,
        mode: FillerTileMode,
    ): CircularProgressIndicator {
        val colors = when (mode) {
            FillerTileMode.RUNNING -> RUNNING_ARC_COLORS
            FillerTileMode.PENDING_CLEANUP -> WARNING_ARC_COLORS
            else -> FREE_ARC_COLORS
        }
        return CircularProgressIndicator.Builder()
            .setProgress(ratio.coerceIn(0f, 1f))
            .setStartAngle(ARC_START_ANGLE)
            .setEndAngle(ARC_END_ANGLE)
            .setCircularProgressIndicatorColors(colors)
            .build()
    }

    private fun buildHeaderRow(): LayoutElementBuilders.LayoutElement {
        val icon = LayoutElementBuilders.Image.Builder()
            .setResourceId(tileImageResourceId(R.drawable.ic_storage))
            .setWidth(DimensionBuilders.dp(HEADER_ICON_DP))
            .setHeight(DimensionBuilders.dp(HEADER_ICON_DP))
            .setColorFilter(
                LayoutElementBuilders.ColorFilter.Builder()
                    .setTint(PRIMARY_ACCENT)
                    .build(),
            )
            .build()

        val spacer = LayoutElementBuilders.Spacer.Builder()
            .setWidth(DimensionBuilders.dp(HEADER_GAP_DP))
            .build()

        val title = Text.Builder(context, context.getString(R.string.app_name))
            .setTypography(Typography.TYPOGRAPHY_CAPTION1)
            .setColor(PRIMARY_ACCENT)
            .setMaxLines(1)
            .build()

        return LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(icon)
            .addContent(spacer)
            .addContent(title)
            .build()
    }

    /** A 192 dp round screen holds one status line pair above one action, not two of each (FILLER-0145). */
    private fun isCompactScreen(deviceParameters: DeviceParametersBuilders.DeviceParameters): Boolean =
        deviceParameters.screenWidthDp in 1 until COMPACT_SCREEN_BELOW_DP

    private fun buildStatusColumn(
        content: FillerTileContent,
        mode: FillerTileMode,
        compact: Boolean,
    ): LayoutElementBuilders.LayoutElement {
        var primaryText = when (mode) {
            FillerTileMode.RUNNING -> context.getString(
                R.string.wear_tile_running,
                content.percentDone.coerceIn(0, 100),
            )
            FillerTileMode.PENDING_CLEANUP -> context.getString(R.string.wear_tile_pending_cleanup)
            FillerTileMode.UNAVAILABLE -> context.getString(R.string.wear_tile_storage_unavailable)
            FillerTileMode.IDLE_READY, FillerTileMode.IDLE_INSUFFICIENT ->
                FillerTileStateResolver.freeSpaceLine(context, content)
        }
        val secondaryText: String? = when (mode) {
            FillerTileMode.RUNNING, FillerTileMode.PENDING_CLEANUP ->
                content.availableBytes?.let { FillerTileStateResolver.freeSpaceLine(context, content) }
            FillerTileMode.UNAVAILABLE -> null
            FillerTileMode.IDLE_READY, FillerTileMode.IDLE_INSUFFICIENT ->
                FillerTileStateResolver.statusLine(context, content)
        }

        // Without room for both lines, the line that explains a refusal wins over the free space.
        if (compact && mode == FillerTileMode.IDLE_INSUFFICIENT) {
            primaryText = FillerTileStateResolver.statusLine(context, content)
        }

        val column = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                Text.Builder(context, primaryText)
                    .setTypography(Typography.TYPOGRAPHY_TITLE3)
                    .setColor(SURFACE_TEXT)
                    .setMaxLines(2)
                    .build(),
            )

        if (!compact && !secondaryText.isNullOrBlank()) {
            column
                .addContent(
                    LayoutElementBuilders.Spacer.Builder()
                        .setHeight(DimensionBuilders.dp(LINE_GAP_DP))
                        .build(),
                )
                .addContent(
                    Text.Builder(context, secondaryText)
                        .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                        .setColor(MUTED_TEXT)
                        .setMaxLines(2)
                        .build(),
                )
        }

        return column.build()
    }

    private fun buildActionArea(
        mode: FillerTileMode,
        deviceParameters: DeviceParametersBuilders.DeviceParameters,
        compact: Boolean,
    ): LayoutElementBuilders.LayoutElement = when (mode) {
        // On a compact screen the two chips do not fit side by side; a tap on the tile still opens Filler.
        FillerTileMode.IDLE_READY -> if (compact) buildFillChip(deviceParameters) else LayoutElementBuilders.Row.Builder()
            .setWidth(DimensionBuilders.wrap())
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(buildFillChip(deviceParameters))
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setWidth(DimensionBuilders.dp(ACTION_GAP_DP))
                    .build(),
            )
            .addContent(buildOpenChip(deviceParameters, primary = false))
            .build()

        FillerTileMode.RUNNING -> buildStopChip(deviceParameters)
        FillerTileMode.PENDING_CLEANUP -> buildCleanupChip(deviceParameters)
        FillerTileMode.IDLE_INSUFFICIENT, FillerTileMode.UNAVAILABLE ->
            buildOpenChip(deviceParameters, primary = true)
    }

    private fun buildFillChip(
        deviceParameters: DeviceParametersBuilders.DeviceParameters,
    ): CompactChip {
        val clickable = ModifiersBuilders.Clickable.Builder()
            .setOnClick(buildLaunchAction(WatchTileQuickAction.CONFIRM_FILL))
            .setId(FillerTileClickIds.FILL_CONFIRM)
            .build()
        return CompactChip.Builder(
            context,
            context.getString(R.string.wear_tile_action_fill),
            clickable,
            deviceParameters,
        )
            .setChipColors(ChipColors.primaryChipColors(Colors.DEFAULT))
            .build()
    }

    private fun buildOpenChip(
        deviceParameters: DeviceParametersBuilders.DeviceParameters,
        primary: Boolean,
    ): CompactChip {
        val clickable = ModifiersBuilders.Clickable.Builder()
            .setOnClick(buildLaunchAction())
            .setId(FillerTileClickIds.OPEN_FILLER)
            .build()
        val colors = if (primary) {
            ChipColors.primaryChipColors(Colors.DEFAULT)
        } else {
            ChipColors.secondaryChipColors(Colors.DEFAULT)
        }
        return CompactChip.Builder(
            context,
            context.getString(R.string.wear_tile_action_open),
            clickable,
            deviceParameters,
        )
            .setContentDescription(context.getString(R.string.wear_tile_open_filler))
            .setChipColors(colors)
            .build()
    }

    private fun buildStopChip(
        deviceParameters: DeviceParametersBuilders.DeviceParameters,
    ): CompactChip {
        val clickable = ModifiersBuilders.Clickable.Builder()
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .setId(FillerTileClickIds.STOP_FILL)
            .build()
        return CompactChip.Builder(
            context,
            context.getString(R.string.wear_tile_action_stop),
            clickable,
            deviceParameters,
        )
            .setChipColors(DESTRUCTIVE_CHIP_COLORS)
            .build()
    }

    private fun buildCleanupChip(
        deviceParameters: DeviceParametersBuilders.DeviceParameters,
    ): CompactChip {
        val clickable = ModifiersBuilders.Clickable.Builder()
            .setOnClick(buildLaunchAction(WatchTileQuickAction.CONFIRM_CLEANUP))
            .setId(FillerTileClickIds.CLEANUP_CONFIRM)
            .build()
        return CompactChip.Builder(
            context,
            context.getString(R.string.wear_tile_action_cleanup),
            clickable,
            deviceParameters,
        )
            .setChipColors(ChipColors.primaryChipColors(Colors.DEFAULT))
            .build()
    }

    private fun buildLaunchAction(quickAction: WatchTileQuickAction? = null): ActionBuilders.LaunchAction {
        val activityBuilder = ActionBuilders.AndroidActivity.Builder()
            .setPackageName(context.packageName)
            .setClassName(MainActivity::class.java.name)
        if (quickAction != null) {
            activityBuilder.addKeyToExtraMapping(
                WatchTileQuickAction.EXTRA_TILE_QUICK_ACTION,
                ActionBuilders.stringExtra(quickAction.wireValue),
            )
        }
        return ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(activityBuilder.build())
            .build()
    }

    private companion object {
        const val HEADER_ICON_DP = 16f
        const val HEADER_GAP_DP = 4f
        const val LINE_GAP_DP = 4f
        const val ACTION_TOP_GAP_DP = 8f
        const val ACTION_GAP_DP = 6f
        const val COMPACT_SCREEN_BELOW_DP = 225
        const val ARC_START_ANGLE = -150f
        const val ARC_END_ANGLE = 150f

        val SURFACE_TEXT: ColorBuilders.ColorProp = ColorBuilders.argb(Colors.DEFAULT.onSurface)
        val PRIMARY_ACCENT: ColorBuilders.ColorProp = ColorBuilders.argb(Colors.DEFAULT.primary)
        val MUTED_TEXT: ColorBuilders.ColorProp = ColorBuilders.argb(0xFFB0BEC5.toInt())

        val FREE_ARC_COLORS = ProgressIndicatorColors(
            Colors.DEFAULT.primary,
            Colors.DEFAULT.surface,
        )
        val RUNNING_ARC_COLORS = ProgressIndicatorColors(
            0xFF38BDF8.toInt(),
            Colors.DEFAULT.surface,
        )
        val WARNING_ARC_COLORS = ProgressIndicatorColors(
            0xFFFFB74D.toInt(),
            Colors.DEFAULT.surface,
        )
        val DESTRUCTIVE_CHIP_COLORS = ChipColors(
            0xFFC62828.toInt(),
            0xFFFFFFFF.toInt(),
        )
    }
}
