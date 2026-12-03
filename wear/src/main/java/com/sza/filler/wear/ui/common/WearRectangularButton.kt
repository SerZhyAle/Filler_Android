package com.sza.filler.wear.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.ButtonColors
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.LocalContentAlpha
import androidx.wear.compose.material.LocalContentColor
import androidx.wear.compose.material.LocalTextStyle
import androidx.wear.compose.material.MaterialTheme

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearRectangularButton.kt,
// S1953). Deliberate differences: enforces defaultMinSize(48.dp, 48.dp) so buttons honour UI-SIZING section 6
// minimum touch target while allowing equal-weight rows (e.g. reserve - / + steppers) to expand horizontally.

internal val WearCellCorner: Dp = 8.dp
internal val WearCellShape: Shape = RoundedCornerShape(WearCellCorner)
private val MIN_TOUCH_TARGET: Dp = 48.dp

/**
 * Rectangular Wear OS button with tap and optional long-press support on a single clickable node (S1953).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RectangularButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.primaryButtonColors(),
    shape: Shape = WearCellShape,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val contentColor = colors.contentColor(enabled = enabled).value
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = MIN_TOUCH_TARGET, minHeight = MIN_TOUCH_TARGET)
            .clip(shape)
            .background(color = colors.backgroundColor(enabled = enabled).value, shape = shape)
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
    ) {
        val boxScope = this
        CompositionLocalProvider(
            LocalContentColor provides contentColor,
            LocalContentAlpha provides contentColor.alpha,
            LocalTextStyle provides MaterialTheme.typography.button,
        ) {
            boxScope.content()
        }
    }
}
