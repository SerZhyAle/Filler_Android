package com.sza.filler.wear.ui.common

import androidx.compose.runtime.Composable
import androidx.wear.compose.material.ChipColors
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme

// Ported from FastMediaSorter's WearDestructiveChipColors.kt. The icon uses onError like the label.
@Composable
fun wearDestructiveChipColors(): ChipColors = ChipDefaults.chipColors(
    backgroundColor = MaterialTheme.colors.error,
    contentColor = MaterialTheme.colors.onError,
    iconColor = MaterialTheme.colors.onError,
)
