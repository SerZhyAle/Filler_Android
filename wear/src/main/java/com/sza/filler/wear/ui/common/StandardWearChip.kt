package com.sza.filler.wear.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipColors
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/StandardWearChip.kt,
// S3259). Deliberate differences:
// - omits StandardWearLongPressChip (Filler watch rows use single tap only);
// - accepts an optional colors override so the active-run Stop chip uses MaterialTheme.colors.error/onError;
// - defaults labelMaxLines to 2 so translated action labels do not clip at font scale 1.3 on 192 dp round watches
//   (S0048, S3362 WO-V1).

private val CHIP_ICON_SIZE = 24.dp
private val CHIP_MIN_HEIGHT = 52.dp

/**
 * Standard Wear list row: label, optional subtitle, optional leading icon, >= 52 dp height (S3259).
 */
@Composable
fun StandardWearChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    icon: (@Composable BoxScope.() -> Unit)? = null,
    primary: Boolean = true,
    enabled: Boolean = true,
    labelMaxLines: Int = 2,
    colors: ChipColors? = null,
) {
    val resolvedColors = colors ?: if (primary) {
        ChipDefaults.primaryChipColors()
    } else {
        ChipDefaults.chipColors(
            backgroundColor = MaterialTheme.colors.surface,
            contentColor = MaterialTheme.colors.onSurface,
            secondaryContentColor = MaterialTheme.colors.onSurfaceVariant,
            iconColor = MaterialTheme.colors.onSurface,
            disabledContentColor = MaterialTheme.colors.onSurfaceVariant,
        )
    }
    Chip(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = CHIP_MIN_HEIGHT),
        colors = resolvedColors,
        icon = icon?.let { iconSlot ->
            {
                Box(
                    modifier = Modifier
                        .size(CHIP_ICON_SIZE)
                        .wrapContentSize(Alignment.Center),
                    content = iconSlot,
                )
            }
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.caption1,
                maxLines = labelMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
        },
        secondaryLabel = secondaryLabel?.let { secondary ->
            {
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.caption2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}
