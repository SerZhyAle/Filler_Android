package com.sza.filler.wear.ui.brand

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.filler.wear.R
import com.sza.filler.wear.ui.common.rotaryActionSwallow
import kotlinx.coroutines.delay

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/brand/BrandFrameScreen.kt,
// S1981, S3228). Deliberate differences:
// - renders Filler's adaptive launcher mark through ContextCompat.getDrawable(R.mipmap.ic_launcher)?.toBitmap()
//   with a circular vector fallback instead of pulling Coil into :wear;
// - carries BrandFrameGuard.hasShownThisProcess so activity recreation (e.g. live locale switch) never replays
//   the cold-start frame within the same process;
// - displays Filler wordmark (R.string.app_name) and localized Filler slogan (R.string.wear_brand_slogan).

internal const val BRAND_FRAME_DURATION_MS = 300L
private val LOGO_SIZE = 72.dp
private val LOGO_WORDMARK_GAP = 12.dp

/** Process-scoped guard ensuring the cold-start brand frame appears at most once per process launch. */
object BrandFrameGuard {
    @Volatile
    var hasShownThisProcess: Boolean = false
        private set

    fun markShown() {
        hasShownThisProcess = true
    }

    internal fun resetForTest() {
        hasShownThisProcess = false
    }
}

/**
 * Cold-start branded frame shown once per process start for [BRAND_FRAME_DURATION_MS] ms (S1981, S3228).
 */
@Composable
fun BrandFrameScreen(onTimeout: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(BRAND_FRAME_DURATION_MS)
        BrandFrameGuard.markShown()
        onTimeout()
    }

    val context = LocalContext.current
    val logoPx = with(LocalDensity.current) { LOGO_SIZE.roundToPx() }.coerceAtLeast(1)
    val launcherBitmap = remember(context, logoPx) {
        runCatching {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
                ?.toBitmap(width = logoPx, height = logoPx)
                ?.asImageBitmap()
        }.getOrNull()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .rotaryActionSwallow(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LOGO_WORDMARK_GAP),
        ) {
            if (launcherBitmap != null) {
                Image(
                    bitmap = launcherBitmap,
                    contentDescription = null,
                    modifier = Modifier.size(LOGO_SIZE),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(LOGO_SIZE)
                        .clip(CircleShape)
                        .background(colorResource(R.color.ic_launcher_background)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.title1,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = LOGO_WORDMARK_GAP),
            )
            Text(
                text = stringResource(R.string.wear_brand_slogan),
                style = MaterialTheme.typography.caption1,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = LOGO_WORDMARK_GAP),
            )
        }
    }
}
