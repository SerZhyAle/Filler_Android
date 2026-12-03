package com.sza.filler.wear.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipColors
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.dialog.DialogDefaults
import com.sza.filler.wear.R

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/StandardWearAlertDialog.kt,
// S2754, S2762, S4136, S4361). Deliberate differences: wires BackHandler so hardware back / swipe dismisses the
// full-screen confirmation overlay cleanly.

private val ALERT_TITLE_GAP = 4.dp
private val ALERT_MESSAGE_GAP = 8.dp

/**
 * Standard full-screen bounded Wear confirmation dialog drawn inside [WearDialogListColumn] so title,
 * body, and stacked confirm/cancel chips stay clear of the round glass arc (S2762, S4361).
 */
@Composable
fun StandardWearAlertDialog(
    show: Boolean,
    title: String,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    confirmLabel: String = stringResource(R.string.ok),
    cancelLabel: String? = stringResource(R.string.cancel),
    isDestructive: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (!show) return

    BackHandler(onBack = onDismissRequest)
    val listState = rememberWearDialogListState()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colors.background)
            .pointerInput(Unit) {},
    ) {
        WearDialogListColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = DialogDefaults.AlertVerticalArrangement,
        ) {
            item {
                Text(
                    text = title,
                    style = MaterialTheme.typography.title3,
                    color = MaterialTheme.colors.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = ALERT_TITLE_GAP),
                )
            }
            if (message != null) {
                item {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.body2,
                        color = MaterialTheme.colors.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = ALERT_MESSAGE_GAP),
                    )
                }
            }
            if (content != null) {
                item {
                    Column(modifier = Modifier.fillMaxWidth(), content = content)
                }
            }
            item {
                AlertActionChip(
                    label = confirmLabel,
                    onClick = onConfirm,
                    colors = confirmChipColors(isDestructive),
                )
            }
            if (cancelLabel != null) {
                item {
                    AlertActionChip(
                        label = cancelLabel,
                        onClick = onDismissRequest,
                        colors = ChipDefaults.chipColors(
                            backgroundColor = MaterialTheme.colors.surface,
                            contentColor = MaterialTheme.colors.onSurface,
                        ),
                    )
                }
            }
        }
        PositionIndicator(listState)
    }
}

@Composable
private fun confirmChipColors(isDestructive: Boolean): ChipColors = if (isDestructive) {
    wearDestructiveChipColors()
} else {
    ChipDefaults.primaryChipColors()
}

@Composable
private fun AlertActionChip(
    label: String,
    onClick: () -> Unit,
    colors: ChipColors,
) {
    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text(
                text = label,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        colors = colors,
    )
}
