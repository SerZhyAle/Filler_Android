package com.sza.filler.wear.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.material.Colors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import com.sza.filler.wear.MainActivity
import com.sza.filler.wear.R

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/tile/WearTileLayoutBuilder.kt,
// S1955, S2511, S2589, S3555; FILLER-0089). Deliberate differences:
// - builds Filler's single-purpose storage status + 1-tap launch PrimaryLayout instead of multi-tile
//   FastMediaSorter shortcut grids and media states;
// - constructed directly without Hilt @Inject / @ApplicationContext.

/**
 * Builds the ProtoLayout tree for [FillerTileService], showing watch storage free space, reserve target,
 * and current/last run state alongside a primary one-tap launch action into [MainActivity].
 */
class WearTileLayoutBuilder(
    private val context: Context,
) {

    fun build(
        content: FillerTileContent,
        deviceParameters: DeviceParametersBuilders.DeviceParameters,
    ): LayoutElementBuilders.Layout {
        val header = buildHeaderRow()
        val body = buildStatusColumn(content)
        val openClickable = ModifiersBuilders.Clickable.Builder()
            .setOnClick(buildLaunchAction())
            .setId(FillerTileClickIds.OPEN_FILLER)
            .build()
        val chip = CompactChip.Builder(
            context,
            context.getString(R.string.wear_tile_open_filler),
            openClickable,
            deviceParameters,
        ).build()

        val primary = PrimaryLayout.Builder(deviceParameters)
            .setResponsiveContentInsetEnabled(true)
            .setPrimaryLabelTextContent(header)
            .setContent(body)
            .setPrimaryChipContent(chip)
            .build()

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
            .addContent(primary)
            .build()

        return LayoutElementBuilders.Layout.Builder()
            .setRoot(root)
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

    private fun buildStatusColumn(content: FillerTileContent): LayoutElementBuilders.LayoutElement {
        val spaceText = FillerTileStateResolver.freeSpaceLine(context, content)
        val statusText = FillerTileStateResolver.statusLine(context, content)

        return LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                Text.Builder(context, spaceText)
                    .setTypography(Typography.TYPOGRAPHY_TITLE3)
                    .setColor(SURFACE_TEXT)
                    .setMaxLines(2)
                    .build(),
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(DimensionBuilders.dp(LINE_GAP_DP))
                    .build(),
            )
            .addContent(
                Text.Builder(context, statusText)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(MUTED_TEXT)
                    .setMaxLines(2)
                    .build(),
            )
            .build()
    }

    private fun buildLaunchAction(): ActionBuilders.LaunchAction =
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(context.packageName)
                    .setClassName(MainActivity::class.java.name)
                    .build(),
            )
            .build()

    private companion object {
        const val HEADER_ICON_DP = 16f
        const val HEADER_GAP_DP = 4f
        const val LINE_GAP_DP = 4f
        val SURFACE_TEXT: ColorBuilders.ColorProp = ColorBuilders.argb(Colors.DEFAULT.onSurface)
        val PRIMARY_ACCENT: ColorBuilders.ColorProp = ColorBuilders.argb(Colors.DEFAULT.primary)
        val MUTED_TEXT: ColorBuilders.ColorProp = ColorBuilders.argb(0xFFB0BEC5.toInt())
    }
}
