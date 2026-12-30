package com.sza.filler.wear.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.filler.wear.R
import com.sza.filler.wear.core.util.WearLanguageCatalog
import com.sza.filler.wear.core.util.WearLocaleManager
import com.sza.filler.wear.data.preferences.WatchPreferencesRepository
import com.sza.filler.wear.ui.common.WEAR_SCREEN_TITLE_TOP_PADDING
import com.sza.filler.wear.ui.common.WearHeadingBackdrop
import com.sza.filler.wear.ui.common.WearLocalAppBackground
import com.sza.filler.wear.ui.common.WearPositionIndicator
import com.sza.filler.wear.ui.common.findActivity
import com.sza.filler.wear.ui.navigation.WearRoutes
import com.sza.ui.wear.StandardWearToggleChip
import com.sza.ui.wear.WEAR_LIST_NO_ANCHOR
import com.sza.ui.wear.WearListColumn
import com.sza.ui.wear.WearScreenScaffold
import com.sza.ui.wear.rememberWearListState

/**
 * Watch interface language selector offering "Follow system" plus all 13 portfolio locales read dynamically
 * from `res/xml/locales_config.xml` via [WearLanguageCatalog] (FILLER-0088).
 */
@Composable
fun LanguageSettingsScreen(
    preferences: WatchPreferencesRepository,
    onDone: () -> Unit,
    onLanguageSynced: () -> Unit = {},
) {
    val context = LocalContext.current
    val selectedTag by preferences.appLanguageTag.collectAsStateWithLifecycle()
    val supportedTags = remember(context) { WearLanguageCatalog.supportedTags(context) }
    val listState = rememberWearListState(
        initialCenterItemIndex = WEAR_LIST_NO_ANCHOR,
        positionKey = WearRoutes.LANGUAGE_SETTINGS,
    )
    val groupLabel = stringResource(R.string.wear_setting_language)
    val followSystemLabel = stringResource(R.string.wear_language_follow_system)

    val applySelection: (String?) -> Unit = { tag ->
        preferences.setAppLanguageTag(tag)
        onLanguageSynced()
        val needsRecreate = WearLocaleManager.applyLocale(context, tag)
        if (needsRecreate) {
            context.findActivity()?.recreate()
        } else {
            onDone()
        }
    }

    WearScreenScaffold(
        contentPadding = PaddingValues(0.dp),
        scrollState = listState,
        positionIndicator = { WearPositionIndicator(listState) },
        backgroundContent = { WearLocalAppBackground() },
    ) {
        WearListColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                WearHeadingBackdrop(
                    modifier = Modifier.padding(
                        top = WEAR_SCREEN_TITLE_TOP_PADDING,
                        bottom = 8.dp,
                    ),
                ) {
                    Text(
                        text = groupLabel,
                        style = MaterialTheme.typography.title2,
                        color = MaterialTheme.colors.onBackground,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            item {
                StandardWearToggleChip(
                    label = followSystemLabel,
                    checked = selectedTag == null,
                    onCheckedChange = { if (selectedTag != null) applySelection(null) },
                    radio = true,
                    accessibilityLabel = "$groupLabel: $followSystemLabel",
                )
            }
            items(supportedTags) { tag ->
                val endonym = WearLanguageCatalog.endonymFor(tag)
                val isSelected = selectedTag == tag
                StandardWearToggleChip(
                    label = endonym,
                    checked = isSelected,
                    onCheckedChange = { if (!isSelected) applySelection(tag) },
                    radio = true,
                    accessibilityLabel = "$groupLabel: $endonym",
                )
            }
        }
    }
}
