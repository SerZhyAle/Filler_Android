package com.sza.filler.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.wear.compose.material.LocalContentColor
import androidx.wear.compose.material.MaterialTheme
import com.sza.filler.wear.domain.model.WearColorScheme

// Ported verbatim from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/theme/Theme.kt, S2522).
// Deliberate differences: package name only.

@Composable
fun WearAppTheme(
    scheme: WearColorScheme = WearColorScheme.DEFAULT,
    content: @Composable () -> Unit,
) {
    val palette = paletteFor(scheme)
    CompositionLocalProvider(
        LocalWearAppColors provides WearAppColors(isLight = scheme.isLight),
        // Wear Compose's MaterialTheme defaults LocalContentColor to hardcoded white; providing palette.onBackground
        // ensures light schemes render near-black text instead of invisible white text (S2522).
        LocalContentColor provides palette.onBackground,
    ) {
        MaterialTheme(
            colors = palette,
            typography = WearAppTypography,
            content = content,
        )
    }
}

/** Reads the app's own companion tones, shaped like `MaterialTheme`. */
object WearAppTheme {
    val colors: WearAppColors
        @Composable
        @ReadOnlyComposable
        get() = LocalWearAppColors.current
}
