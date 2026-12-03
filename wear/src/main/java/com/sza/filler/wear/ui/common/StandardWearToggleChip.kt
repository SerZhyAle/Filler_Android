package com.sza.filler.wear.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.ToggleChipDefaults
import com.sza.filler.wear.ui.theme.WearAppTheme

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/StandardWearToggleChip.kt, S2468, S3260, S3362,
// BOOLEAN-OPTION 2.x). Deliberate differences: package name only.

private val TOGGLE_ICON_SIZE = 24.dp
private const val NARROW_MAX_LINES = 2
private val CHECKBOX_CAPTION_GAP = 8.dp
private val CHECKBOX_ROW_PADDING = PaddingValues(start = 14.dp, top = 6.dp, end = 0.dp, bottom = 6.dp)
private val TOGGLE_MIN_HEIGHT = 52.dp

/**
 * Standard Wear toggle/radio row (S2468, S3260, S3362):
 * - boolean (`radio = false`): leading checkbox at reading start with 8 dp gap (`BOOLEAN-OPTION`);
 * - single-choice (`radio = true`): trailing radio indicator with dual-tone blue/brown state tint.
 */
@Composable
fun StandardWearToggleChip(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    radio: Boolean = false,
    accessibilityLabel: String = label,
    narrow: Boolean = false,
) {
    val glyph = if (radio) {
        ToggleChipDefaults.radioIcon(checked)
    } else {
        ToggleChipDefaults.checkboxIcon(checked)
    }
    val tint = if (checked) {
        WearAppTheme.colors.toggleOn
    } else {
        WearAppTheme.colors.toggleOff
    }
    val described = modifier.semantics {
        if (!radio) {
            role = Role.Checkbox
        }
        if (accessibilityLabel != label) {
            contentDescription = accessibilityLabel
        }
    }

    ToggleChip(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = described
            .fillMaxWidth()
            .heightIn(min = TOGGLE_MIN_HEIGHT),
        label = {
            if (!radio) {
                StateGlyph(glyph, tint, Modifier.align(Alignment.Top))
                Spacer(Modifier.width(CHECKBOX_CAPTION_GAP))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.caption1,
                maxLines = if (narrow) NARROW_MAX_LINES else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
            )
        },
        toggleControl = {
            if (radio) {
                StateGlyph(glyph, tint)
            }
        },
        colors = ToggleChipDefaults.toggleChipColors(),
        contentPadding = if (radio) ToggleChipDefaults.ContentPadding else CHECKBOX_ROW_PADDING,
    )
}

@Composable
private fun StateGlyph(glyph: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Icon(
        imageVector = glyph,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(TOGGLE_ICON_SIZE),
    )
}
