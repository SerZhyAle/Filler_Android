package com.sza.filler.wear.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.filler.wear.R
import com.sza.ui.wear.rotaryActionScroll
import com.sza.ui.wear.wearMaxSquareSide

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearStateBlock.kt, S2568, S2754, S2755).
// Deliberate differences: package name only.

private val MESSAGE_PADDING = 16.dp
private val DENSE_MESSAGE_PADDING = 4.dp
private val ACTION_SPACING = 8.dp

enum class WearStateKind {
    EMPTY,
    UNAVAILABLE,
    ERROR,
}

internal enum class WearStateAction {
    RETRY,
    BACK,
}

data class WearStateExtraAction(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
)

internal fun stateActionsFor(kind: WearStateKind, hasRetry: Boolean): List<WearStateAction> {
    val retryApplies = hasRetry && kind != WearStateKind.EMPTY
    return if (retryApplies) {
        listOf(WearStateAction.RETRY, WearStateAction.BACK)
    } else {
        listOf(WearStateAction.BACK)
    }
}

/**
 * Shared empty, unavailable, and error state block inscribed safely inside the round display (S2568, S2754).
 */
@Composable
fun WearStateBlock(
    kind: WearStateKind,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    onRetry: (() -> Unit)? = null,
    extraActions: List<WearStateExtraAction> = emptyList(),
    scrollState: ScrollState = rememberScrollState(),
    dense: Boolean = false,
) {
    val text = message ?: defaultMessageFor(kind)
    val retryLabel = stringResource(R.string.retry)
    val backLabel = stringResource(R.string.wear_state_back)
    val actions = stateActionsFor(kind, onRetry != null)
    val squareSide = wearMaxSquareSide()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(squareSide)
                .rotaryActionScroll(scrollState)
                .verticalScroll(scrollState),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = squareSide),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = text,
                    style = if (dense) MaterialTheme.typography.caption1 else MaterialTheme.typography.body1,
                    color = if (kind == WearStateKind.ERROR) {
                        MaterialTheme.colors.error
                    } else {
                        MaterialTheme.colors.onSurface
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(
                            horizontal = MESSAGE_PADDING,
                            vertical = if (dense) DENSE_MESSAGE_PADDING else MESSAGE_PADDING,
                        )
                        .semantics { contentDescription = text },
                )
                if (actions.contains(WearStateAction.RETRY)) {
                    StateChip(
                        label = retryLabel,
                        onClick = { onRetry?.invoke() },
                        primary = true,
                    )
                }
                extraActions.forEach { extra ->
                    StateChip(
                        label = extra.label,
                        onClick = extra.onClick,
                        primary = extraActions.first() === extra && !actions.contains(WearStateAction.RETRY),
                        enabled = extra.enabled,
                    )
                }
                StateChip(
                    label = backLabel,
                    onClick = onBack,
                    primary = false,
                )
            }
        }
    }
}

@Composable
private fun defaultMessageFor(kind: WearStateKind): String = when (kind) {
    WearStateKind.EMPTY -> stringResource(R.string.wear_state_empty)
    WearStateKind.UNAVAILABLE -> stringResource(R.string.wear_state_unavailable)
    WearStateKind.ERROR -> stringResource(R.string.wear_state_error)
}

@Composable
private fun StateChip(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
) {
    val colors = if (primary) {
        ChipDefaults.primaryChipColors()
    } else {
        ChipDefaults.chipColors(
            backgroundColor = MaterialTheme.colors.surface,
            contentColor = MaterialTheme.colors.onSurface,
            disabledContentColor = MaterialTheme.colors.onSurfaceVariant,
        )
    }
    Chip(
        onClick = onClick,
        label = {
            WearFitText(
                text = label,
                style = MaterialTheme.typography.button,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        colors = colors,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = ACTION_SPACING)
            .semantics { contentDescription = label },
    )
}
