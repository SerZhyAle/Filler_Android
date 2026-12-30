package com.sza.filler.wear.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearLinkRow.kt,
// S2496; FILLER-0089). Deliberate differences:
// - adds optional secondaryLabel so external URLs remain readable on unpaired watches;
// - optional labelDescription for a label that carries a wrapped URL (FMS AboutUrlText);
// - package name adapted to com.sza.filler.wear.ui.common;
// - smaller text on a filled pill instead of an underlined child chip (FILLER-0249).

/**
 * A link-coloured row on a tappable pill (`S2496`, FILLER-0249), optionally showing
 * a readable secondary URL and an outcome status message directly underneath.
 */
@Composable
fun WearLinkRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    message: String? = null,
    labelDescription: String? = null,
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
                    style = MaterialTheme.typography.caption2,
                    color = MaterialTheme.colors.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { labelDescription?.let { contentDescription = it } },
                    maxLines = if (labelDescription == null) 2 else Int.MAX_VALUE,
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
            colors = ChipDefaults.secondaryChipColors(),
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
