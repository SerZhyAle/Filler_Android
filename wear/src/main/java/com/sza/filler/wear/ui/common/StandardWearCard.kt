package com.sza.filler.wear.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Card
import androidx.wear.compose.material.CardDefaults
import androidx.wear.compose.material.MaterialTheme

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/StandardWearCard.kt, S3261).
// Deliberate differences: package name only.

internal val WearCardCorner: Dp = 12.dp
internal val WearHeroCorner: Dp = 16.dp
internal val WearCardShape: Shape = RoundedCornerShape(WearCardCorner)
internal val WearHeroShape: Shape = RoundedCornerShape(WearHeroCorner)

private val CARD_CONTENT_PADDING = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
private val HEADER_BOTTOM_PADDING = 4.dp
private val BADGE_START_PADDING = 6.dp

/**
 * Standard flat-surface card container for watch summaries and status blocks (S3261).
 */
@Composable
fun StandardWearCard(
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    timeOrBadge: (@Composable () -> Unit)? = null,
    cornerShape: Shape = WearCardShape,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surface = MaterialTheme.colors.surface
    Card(
        onClick = onClick ?: {},
        enabled = onClick != null,
        contentColor = MaterialTheme.colors.onSurface,
        modifier = modifier.fillMaxWidth(),
        shape = cornerShape,
        backgroundPainter = CardDefaults.cardBackgroundPainter(
            startBackgroundColor = surface,
            endBackgroundColor = surface,
        ),
        contentPadding = CARD_CONTENT_PADDING,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (title != null || timeOrBadge != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = HEADER_BOTTOM_PADDING),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        title?.invoke()
                    }
                    if (timeOrBadge != null) {
                        Box(modifier = Modifier.padding(start = BADGE_START_PADDING)) {
                            timeOrBadge()
                        }
                    }
                }
            }
            content()
        }
    }
}
