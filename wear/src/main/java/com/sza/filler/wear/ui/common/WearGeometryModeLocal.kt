package com.sza.filler.wear.ui.common

import androidx.compose.runtime.compositionLocalOf
import com.sza.filler.wear.domain.model.WearGeometryMode

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearGeometryModeLocal.kt, S2773).
// Deliberate differences: package name only.

/**
 * The screen geometry in force, published to the whole watch UI tree (S2773).
 * Defaults to [WearGeometryMode.STORE] so previews and tests always receive the Play-reviewed geometry.
 */
val LocalWearGeometryMode = compositionLocalOf { WearGeometryMode.STORE }
