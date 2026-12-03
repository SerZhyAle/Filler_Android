package com.sza.filler.wear.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearSettingsItem.kt and
// WearSettingsRows.kt, S1949, S3362). Deliberate differences: combines the 19-line WearSettingsItem into this
// file and omits checkerboard tile LocalWearTileEven (not used by Filler settings).

private val ROW_GAP = 4.dp

data class WearSettingsItem(
    val fullWidth: Boolean = false,
    val content: @Composable (narrow: Boolean) -> Unit,
)

fun packSettingsRows(
    items: List<WearSettingsItem>,
    columns: Int,
): List<List<WearSettingsItem>> {
    if (columns <= 1) {
        return items.map { listOf(it) }
    }

    val rows = mutableListOf<List<WearSettingsItem>>()
    val run = mutableListOf<WearSettingsItem>()

    fun flushRun() {
        if (run.isEmpty()) return
        rows += run.chunked(columns)
        run.clear()
    }

    for (item in items) {
        if (item.fullWidth) {
            flushRun()
            rows += listOf(item)
        } else {
            run += item
        }
    }
    flushRun()
    return rows
}

@Composable
fun WearSettingsRow(
    row: List<WearSettingsItem>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ROW_GAP),
    ) {
        val narrow = row.size > 1
        row.forEach { item ->
            Box(modifier = Modifier.weight(1f)) {
                item.content(narrow)
            }
        }
    }
}
