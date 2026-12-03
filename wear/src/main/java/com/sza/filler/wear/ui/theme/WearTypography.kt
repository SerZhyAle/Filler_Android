package com.sza.filler.wear.ui.theme

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Typography

// Ported verbatim from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/theme/WearTypography.kt,
// S3257). Deliberate differences: package name only.

private val BASE_TYPOGRAPHY = Typography()

/** The watch type scale: Wear Material with `display1` tuned for focal metrics (S3257). */
val WearAppTypography: Typography = BASE_TYPOGRAPHY.copy(
    display1 = BASE_TYPOGRAPHY.display1.copy(
        fontSize = 48.sp,
        lineHeight = 52.sp,
        fontWeight = FontWeight.ExtraBold,
    ),
)
