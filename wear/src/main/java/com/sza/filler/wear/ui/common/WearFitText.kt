package com.sza.filler.wear.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.material.Text

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WearFitText.kt, S2755, S3362).
// Deliberate differences: package name only.

private const val SHRINK_FACTOR = 0.9f
private const val MIN_SCALE = 0.5f

/**
 * A single-line label that shrinks proportionally when system font scaling overflows a fixed-height control,
 * then ellipsizes once [MIN_SCALE] is reached (S2755, S3362).
 */
@Composable
fun WearFitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    sizeKey: Int? = null,
) {
    var scale by remember(sizeKey ?: text, style.fontSize) { mutableStateOf(1f) }
    Text(
        text = text,
        style = style,
        fontSize = style.fontSize * scale,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier,
        onTextLayout = { result ->
            if (result.hasVisualOverflow && scale > MIN_SCALE) {
                scale = (scale * SHRINK_FACTOR).coerceAtLeast(MIN_SCALE)
            }
        },
    )
}
