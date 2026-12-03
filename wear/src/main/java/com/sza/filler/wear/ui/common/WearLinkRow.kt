package com.sza.filler.wear.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearLinkRow.kt,
// S2496; FILLER-0089). Deliberate differences:
// - adds optional secondaryLabel so external URLs remain readable on unpaired watches;
// - package name adapted to com.sza.filler.wear.ui.common.

/**
 * A row that reads as an underlined link rather than a filled button (`S2496`), optionally showing
 * a readable secondary URL and an outcome status message directly underneath.
 */
@Composable
fun WearLinkRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    message: String? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Chip(
            onClick = onClick,
            label = {
                Text(
                    text = label,
                    color = MaterialTheme.colors.primary,
                    textDecoration = TextDecoration.Underline,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            secondaryLabel = secondaryLabel?.let { url ->
                {
                    Text(
                        text = url,
                        style = MaterialTheme.typography.caption3,
                        color = MaterialTheme.colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            colors = ChipDefaults.childChipColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        if (message != null) {
            Text(
                text = message,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurfaceVariant,
            )
        }
    }
}
