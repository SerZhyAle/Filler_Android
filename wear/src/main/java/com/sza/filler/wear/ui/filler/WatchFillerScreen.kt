package com.sza.filler.wear.ui.filler

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import com.sza.filler.wear.ui.icons.Restore
import androidx.compose.material.icons.rounded.Settings
import com.sza.filler.wear.ui.icons.Stop
import com.sza.filler.wear.ui.icons.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.LocalTextStyle
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.ReserveLabelFormatter
import com.sza.filler.wear.R
import com.sza.filler.wear.run.FillerRunService
import com.sza.filler.wear.tile.WatchTileQuickAction
import com.sza.filler.wear.ui.WatchFillerOutcome
import com.sza.filler.wear.ui.WatchFillerState
import com.sza.filler.wear.ui.common.KeepScreenOnEffect
import com.sza.filler.wear.ui.common.RectangularButton
import com.sza.filler.wear.ui.common.WearHeadingBackdrop
import com.sza.filler.wear.ui.common.WearLocalAppBackground
import com.sza.filler.wear.ui.common.WearPositionIndicator
import com.sza.filler.wear.ui.common.WearStateBlock
import com.sza.filler.wear.ui.common.WearStateExtraAction
import com.sza.filler.wear.ui.common.WearStateKind
import com.sza.filler.wear.ui.common.wearDialogTitleColor
import com.sza.filler.wear.ui.navigation.WearRoutes
import com.sza.ui.wear.StandardWearAlertDialog
import com.sza.ui.wear.StandardWearCard
import com.sza.ui.wear.StandardWearChip
import com.sza.ui.wear.StandardWearToggleChip
import com.sza.ui.wear.WEAR_LIST_NO_ANCHOR
import com.sza.ui.wear.WearAppTheme
import com.sza.ui.wear.WearCaptionText
import com.sza.ui.wear.WearDialogListColumn
import com.sza.ui.wear.WearHeroShape
import com.sza.ui.wear.WearListColumn
import com.sza.ui.wear.WearScreenScaffold
import com.sza.ui.wear.rememberWearDialogListState
import com.sza.ui.wear.rememberWearListState
import com.sza.ui.wear.wearDestructiveChipColors

private val ICON_HEADER_SIZE = 22.dp
private val PROGRESS_BAR_HEIGHT = 8.dp
private val PROGRESS_BAR_RADIUS = 4.dp
private val SECTION_GAP = 6.dp
private val STEP_BUTTON_GAP = 8.dp
private val STORAGE_SUMMARY_FONT_SIZE = 14.sp
private val STORAGE_SUMMARY_LINE_HEIGHT = 18.sp
private val CONFIRM_DIALOG_BODY_FONT_SIZE = 12.sp
private val CONFIRM_DIALOG_BODY_LINE_HEIGHT = 15.sp
private val CONFIRM_DIALOG_BODY_BOTTOM_GAP = 4.dp
private val STEP_BUTTON_SHAPE = RoundedCornerShape(percent = 50)
private const val STEP_BUTTON_BG_ALPHA = 0.14f
private const val STEP_BUTTON_DISABLED_BG_ALPHA = 0.05f
private const val STEP_BUTTON_DISABLED_CONTENT_ALPHA = 0.38f
private const val STEP_BUTTON_BORDER_ALPHA = 0.28f
private const val STEP_BUTTON_DISABLED_BORDER_ALPHA = 0.12f
private val STEP_BUTTON_BORDER_WIDTH = 1.dp
private const val PRESET_PILL_BG_ALPHA = 0.12f
private const val PRESET_PILL_BORDER_ALPHA = 0.40f
private val PRESET_PILL_HORIZONTAL_PADDING = 10.dp
private val PRESET_PILL_VERTICAL_PADDING = 6.dp

/**
 * True while [WatchFillerScreen] should show a neutral loading indicator instead of the idle
 * storage card: during cold launch before the first measurement finishes, or while a tile quick
 * action is waiting to be consumed before its confirmation dialog opens (FILLER-0252).
 */
internal fun shouldShowWatchLoadingState(
    state: WatchFillerState,
    pendingQuickAction: WatchTileQuickAction?,
): Boolean = !state.running && (!state.measured || pendingQuickAction != null)

/**
 * True while idle reserve and start controls are unusable because an unfinished fill needs
 * recovery first, so [WatchFillerScreen] hides them to keep recovery compact (FILLER-0246).
 */
internal fun shouldHideIdleStartControls(state: WatchFillerState): Boolean =
    !state.running && state.pending

/**
 * True when [WatchFillerScreen] should jump back to the top of its list: when interrupted-fill
 * recovery enters or clears (e.g., after deletion completes), when a run finishes with an outcome,
 * or when a new non-selection outcome banner arrives. Selection verdicts such as
 * [WatchFillerOutcome.INSUFFICIENT_SPACE] are excluded while idle so adjusting reserve does not
 * yank scroll away from the reserve card (FILLER-0246).
 */
internal fun shouldScrollWatchListToTop(
    wasRunning: Boolean,
    wasPending: Boolean,
    isPending: Boolean,
    lastOutcome: WatchFillerOutcome?,
    currentOutcome: WatchFillerOutcome?,
    running: Boolean,
    awaitingInitialState: Boolean,
): Boolean {
    if (awaitingInitialState || running) return false
    if (isPending != wasPending) return true
    if (currentOutcome == null) return false
    if (wasRunning) return true
    return currentOutcome != lastOutcome && currentOutcome !in WatchFillerState.SELECTION_PROBLEMS
}

/**
 * Main Wear OS Filler screen built on FastMediaSorter's Compose for Wear OS scaffold, cards, chips,
 * rotary list column, and bounded alert dialogs (FILLER-0088).
 */
@Composable
fun WatchFillerScreen(
    state: WatchFillerState,
    onStepReserve: (Int) -> Unit,
    onChooseReserve: (Long) -> Unit,
    onRequestStart: () -> Unit,
    onRequestResume: () -> Unit,
    onCancelRun: () -> Unit,
    onRetryCleanup: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onExitApp: () -> Unit,
    pendingQuickAction: WatchTileQuickAction? = null,
    pendingQuickActionToken: Int = 0,
    openActiveRunToken: Int = 0,
    onConsumeQuickAction: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val listState = rememberWearListState(
        initialCenterItemIndex = WEAR_LIST_NO_ANCHOR,
        positionKey = WearRoutes.MAIN,
    )
    val stateBlockScroll = rememberScrollState()
    var showStartConfirm by rememberSaveable { mutableStateOf(false) }
    var showCleanConfirm by rememberSaveable { mutableStateOf(false) }
    var showReservePicker by rememberSaveable { mutableStateOf(false) }
    // The idle view and the run view share one list state, so a run used to open at the position the idle list had
    // when Start was tapped: on a 192 dp round the percent and the progress bar sat above the screen (FILLER-0095,
    // W9). A run that starts while this screen shows opens at the list top; a run already going when the screen
    // opens keeps the restored position.
    var runShown by rememberSaveable { mutableStateOf(state.running) }
    var pendingShown by rememberSaveable { mutableStateOf(false) }
    var lastOutcomeNameShown by rememberSaveable { mutableStateOf<String?>(null) }
    var cleanupAttemptToken by rememberSaveable { mutableIntStateOf(0) }

    val awaitingInitialState = shouldShowWatchLoadingState(state, pendingQuickAction)

    LaunchedEffect(awaitingInitialState, state.running, state.pending, state.outcome) {
        if (awaitingInitialState) return@LaunchedEffect
        val currentOutcome = state.outcome
        val lastOutcome = lastOutcomeNameShown?.let { name ->
            WatchFillerOutcome.entries.firstOrNull { it.name == name }
        }
        if (state.running) {
            showStartConfirm = false
            showCleanConfirm = false
            showReservePicker = false
            if (!runShown) listState.scrollToItem(0)
            lastOutcomeNameShown = null
        } else {
            if (
                shouldScrollWatchListToTop(
                    wasRunning = runShown,
                    wasPending = pendingShown,
                    isPending = state.pending,
                    lastOutcome = lastOutcome,
                    currentOutcome = currentOutcome,
                    running = state.running,
                    awaitingInitialState = awaitingInitialState,
                )
            ) {
                listState.scrollToItem(0)
            }
            pendingShown = state.pending
            lastOutcomeNameShown = currentOutcome?.name
        }
        runShown = state.running
    }

    LaunchedEffect(cleanupAttemptToken) {
        if (cleanupAttemptToken > 0 && !awaitingInitialState && !state.running) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(openActiveRunToken) {
        if (openActiveRunToken > 0 && state.running) {
            showStartConfirm = false
            showCleanConfirm = false
            showReservePicker = false
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(
        pendingQuickAction,
        pendingQuickActionToken,
        state.measured,
        state.running,
        state.pending,
        state.canStart,
    ) {
        val action = pendingQuickAction ?: return@LaunchedEffect
        if (!state.measured && !state.running) return@LaunchedEffect
        when (action) {
            WatchTileQuickAction.CONFIRM_FILL -> {
                if (state.canStart) {
                    showStartConfirm = true
                }
                onConsumeQuickAction(pendingQuickActionToken)
            }
            WatchTileQuickAction.CONFIRM_CLEANUP -> {
                if (!state.running && state.pending) {
                    showCleanConfirm = true
                }
                onConsumeQuickAction(pendingQuickActionToken)
            }
        }
    }

    // Hold FLAG_KEEP_SCREEN_ON during active on-screen observation of a run alongside FillerRunService.
    KeepScreenOnEffect(enabled = state.running)

    val storageUnavailableOnly = !awaitingInitialState && !state.running && !state.pending &&
        state.place == null && state.outcome == WatchFillerOutcome.NO_PLACE
    val hasModalOverlay = showStartConfirm || showCleanConfirm || showReservePicker

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hasModalOverlay) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            WearScreenScaffold(
            contentPadding = PaddingValues(0.dp),
            scrollState = if (awaitingInitialState || storageUnavailableOnly) null else listState,
            backgroundContent = { WearLocalAppBackground() },
            positionIndicator = {
                if (storageUnavailableOnly) {
                    WearPositionIndicator(scrollState = stateBlockScroll)
                } else if (!awaitingInitialState) {
                    WearPositionIndicator(listState)
                }
            },
        ) {
            if (awaitingInitialState) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else if (storageUnavailableOnly) {
                WearStateBlock(
                    kind = WearStateKind.UNAVAILABLE,
                    message = stringResource(R.string.filler_result_no_place),
                    onRetry = onRefresh,
                    onBack = onExitApp,
                    scrollState = stateBlockScroll,
                    extraActions = listOf(
                        WearStateExtraAction(
                            label = stringResource(R.string.screen_settings_title),
                            onClick = onOpenSettings,
                        ),
                        WearStateExtraAction(
                            label = stringResource(R.string.filler_about),
                            onClick = {
                                logWatchAboutProbes()
                                onOpenAbout()
                            },
                        ),
                    ),
                )
            } else {
                WearListColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(SECTION_GAP),
                ) {
                    item {
                        WatchFillerHeader()
                    }
                    if (state.running) {
                        item {
                            ActiveRunCard(state = state, context = context)
                        }
                        item {
                            DestructiveWearActionChip(
                                label = stringResource(R.string.filler_cancel),
                                onClick = onCancelRun,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = null,
                                    )
                                },
                            )
                        }
                    } else {
                        if (state.pending) {
                            item {
                                PendingRecoveryCard(
                                    canResume = state.canResume,
                                    leftoverBytes = state.pendingWrittenBytes,
                                    context = context,
                                )
                            }
                            state.outcome
                                ?.takeIf { it !in WatchFillerState.SELECTION_PROBLEMS }
                                ?.let { outcome ->
                                    item {
                                        OutcomeCard(
                                            outcome = outcome,
                                            writtenBytes = state.writtenBytes,
                                            context = context,
                                        )
                                    }
                                }
                            if (state.canResume) {
                                item {
                                    StandardWearChip(
                                        label = stringResource(R.string.filler_resume),
                                        onClick = onRequestResume,
                                        primary = true,
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Restore,
                                                contentDescription = null,
                                            )
                                        },
                                    )
                                }
                            }
                            item {
                                StandardWearChip(
                                    label = stringResource(R.string.filler_retry_cleanup),
                                    onClick = { showCleanConfirm = true },
                                    primary = !state.canResume,
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = null,
                                        )
                                    },
                                )
                            }
                            item {
                                StorageSummaryCard(state = state, context = context)
                            }
                        } else {
                            state.outcome?.let { outcome ->
                                item {
                                    OutcomeCard(
                                        outcome = outcome,
                                        writtenBytes = state.writtenBytes,
                                        context = context,
                                    )
                                }
                            }
                            item {
                                StorageSummaryCard(state = state, context = context)
                            }
                            if (!shouldHideIdleStartControls(state)) {
                                item {
                                    ReserveControlCard(
                                        state = state,
                                        context = context,
                                        onStepReserve = onStepReserve,
                                        onOpenPresets = { showReservePicker = true },
                                    )
                                }
                                item {
                                    StandardWearChip(
                                        label = stringResource(R.string.filler_start),
                                        onClick = {
                                            if (state.canStart) showStartConfirm = true
                                        },
                                        primary = true,
                                        enabled = state.canStart,
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                        item {
                            StandardWearChip(
                                label = stringResource(R.string.screen_settings_title),
                                onClick = onOpenSettings,
                                primary = false,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                    )
                                },
                            )
                        }
                        item {
                            StandardWearChip(
                                label = stringResource(R.string.filler_about),
                                onClick = {
                                    logWatchAboutProbes()
                                    onOpenAbout()
                                },
                                primary = false,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        }

        BackHandler(enabled = showStartConfirm) { showStartConfirm = false }
        StandardWearAlertDialog(
            show = showStartConfirm,
            title = stringResource(R.string.filler_confirm_title),
            confirmLabel = stringResource(R.string.filler_confirm_positive),
            cancelLabel = stringResource(R.string.cancel),
            isDestructive = false,
            modifier = Modifier.semantics {
                dialog()
                isTraversalGroup = true
            },
            onConfirm = {
                showStartConfirm = false
                onRequestStart()
            },
            onDismissRequest = { showStartConfirm = false },
            content = {
                CompactDialogMessage(text = confirmationText(context, state))
            },
        )

        BackHandler(enabled = showCleanConfirm) { showCleanConfirm = false }
        StandardWearAlertDialog(
            show = showCleanConfirm,
            title = stringResource(R.string.filler_clean_confirm_title),
            confirmLabel = stringResource(R.string.filler_clean_confirm_positive),
            cancelLabel = stringResource(R.string.cancel),
            isDestructive = true,
            modifier = Modifier.semantics {
                dialog()
                isTraversalGroup = true
            },
            onConfirm = {
                showCleanConfirm = false
                cleanupAttemptToken += 1
                onRetryCleanup()
            },
            onDismissRequest = { showCleanConfirm = false },
            content = {
                CompactDialogMessage(text = stringResource(R.string.filler_clean_confirm_message))
            },
        )

        if (showReservePicker) {
            ReservePresetPickerOverlay(
                selectedReserveBytes = state.reserveBytes,
                context = context,
                onSelect = { bytes ->
                    onChooseReserve(bytes)
                    showReservePicker = false
                },
                onDismiss = { showReservePicker = false },
            )
        }
    }
}

@Composable
private fun WatchFillerHeader() {
    WearHeadingBackdrop(
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_storage),
                contentDescription = null,
                tint = MaterialTheme.colors.primary,
                modifier = Modifier.size(ICON_HEADER_SIZE),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.title2,
                color = MaterialTheme.colors.onBackground,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StorageSummaryCard(state: WatchFillerState, context: Context) {
    val place = state.place
    val locationLine = place?.let { stringResource(R.string.filler_location, it.volumeName) }
        ?: stringResource(R.string.filler_no_place)
    val spaceLine = when {
        state.availableBytes != null && state.totalBytes != null -> stringResource(
            R.string.filler_storage_summary,
            formatSize(context, state.availableBytes),
            formatSize(context, state.totalBytes),
        )
        state.availableBytes != null -> stringResource(
            R.string.filler_free_space,
            formatSize(context, state.availableBytes),
        )
        else -> stringResource(R.string.filler_free_space_unknown)
    }

    StandardWearCard(cornerShape = WearHeroShape) {
        Text(
            text = locationLine,
            style = MaterialTheme.typography.caption1,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = spaceLine,
            style = MaterialTheme.typography.title3.copy(
                fontSize = STORAGE_SUMMARY_FONT_SIZE,
                lineHeight = STORAGE_SUMMARY_LINE_HEIGHT,
            ),
            color = MaterialTheme.colors.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.filler_intro),
            style = MaterialTheme.typography.caption3,
            color = MaterialTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PendingRecoveryCard(
    canResume: Boolean,
    leftoverBytes: Long,
    context: Context,
) {
    StandardWearCard(cornerShape = WearHeroShape) {
        if (leftoverBytes > 0L) {
            Text(
                text = stringResource(
                    R.string.filler_pending_leftover,
                    formatSize(context, leftoverBytes),
                ),
                style = MaterialTheme.typography.title3.copy(
                    fontSize = STORAGE_SUMMARY_FONT_SIZE,
                    lineHeight = STORAGE_SUMMARY_LINE_HEIGHT,
                ),
                color = MaterialTheme.colors.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
        Text(
            text = stringResource(
                if (canResume) R.string.filler_pending_resume else R.string.filler_pending_cleanup,
            ),
            style = MaterialTheme.typography.caption2,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReserveControlCard(
    state: WatchFillerState,
    context: Context,
    onStepReserve: (Int) -> Unit,
    onOpenPresets: () -> Unit,
) {
    val lessDescription = stringResource(R.string.filler_reserve_less)
    val moreDescription = stringResource(R.string.filler_reserve_more)

    val stepButtonColors = ButtonDefaults.buttonColors(
        backgroundColor = MaterialTheme.colors.onSurface.copy(alpha = STEP_BUTTON_BG_ALPHA),
        contentColor = MaterialTheme.colors.onSurface,
        disabledBackgroundColor = MaterialTheme.colors.onSurface.copy(alpha = STEP_BUTTON_DISABLED_BG_ALPHA),
        disabledContentColor = MaterialTheme.colors.onSurface.copy(alpha = STEP_BUTTON_DISABLED_CONTENT_ALPHA),
    )
    val enabledBorderColor = MaterialTheme.colors.onSurface.copy(alpha = STEP_BUTTON_BORDER_ALPHA)
    val disabledBorderColor = MaterialTheme.colors.onSurface.copy(alpha = STEP_BUTTON_DISABLED_BORDER_ALPHA)
    val lowerBorderColor = if (state.canLowerReserve) enabledBorderColor else disabledBorderColor
    val raiseBorderColor = if (state.canRaiseReserve) enabledBorderColor else disabledBorderColor
    val presetsInteractive = !state.running
    val presetBgColor = if (presetsInteractive) {
        MaterialTheme.colors.primary.copy(alpha = PRESET_PILL_BG_ALPHA)
    } else {
        MaterialTheme.colors.onSurface.copy(alpha = STEP_BUTTON_DISABLED_BG_ALPHA)
    }
    val presetBorderColor = if (presetsInteractive) {
        MaterialTheme.colors.primary.copy(alpha = PRESET_PILL_BORDER_ALPHA)
    } else {
        disabledBorderColor
    }
    val presetIconTint = if (presetsInteractive) {
        MaterialTheme.colors.primary
    } else {
        MaterialTheme.colors.onSurfaceVariant
    }
    val presetTextColor = if (presetsInteractive) {
        MaterialTheme.colors.onSurface
    } else {
        MaterialTheme.colors.onSurfaceVariant
    }
    StandardWearCard(onClick = if (presetsInteractive) onOpenPresets else null) {
        Text(
            text = stringResource(R.string.filler_reserve, formatReserveSize(context, state.reserveBytes)),
            style = MaterialTheme.typography.caption1,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(SECTION_GAP))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(STEP_BUTTON_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RectangularButton(
                onClick = { onStepReserve(-1) },
                enabled = state.canLowerReserve,
                colors = stepButtonColors,
                shape = STEP_BUTTON_SHAPE,
                modifier = Modifier
                    .weight(1f)
                    .border(STEP_BUTTON_BORDER_WIDTH, lowerBorderColor, STEP_BUTTON_SHAPE)
                    .semantics { contentDescription = lessDescription },
            ) {
                Text(
                    text = stringResource(R.string.filler_reserve_less_glyph),
                    style = MaterialTheme.typography.title3,
                )
            }
            RectangularButton(
                onClick = {
                    onStepReserve(1)
                },
                enabled = state.canRaiseReserve,
                colors = stepButtonColors,
                shape = STEP_BUTTON_SHAPE,
                modifier = Modifier
                    .weight(1f)
                    .border(STEP_BUTTON_BORDER_WIDTH, raiseBorderColor, STEP_BUTTON_SHAPE)
                    .semantics { contentDescription = moreDescription },
            ) {
                Text(
                    text = stringResource(R.string.filler_reserve_more_glyph),
                    style = MaterialTheme.typography.title3,
                )
            }
        }
        Spacer(modifier = Modifier.height(SECTION_GAP))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(STEP_BUTTON_SHAPE)
                .background(presetBgColor, STEP_BUTTON_SHAPE)
                .border(STEP_BUTTON_BORDER_WIDTH, presetBorderColor, STEP_BUTTON_SHAPE)
                .padding(horizontal = PRESET_PILL_HORIZONTAL_PADDING, vertical = PRESET_PILL_VERTICAL_PADDING),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = presetIconTint,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = stringResource(R.string.filler_reserve_presets),
                style = MaterialTheme.typography.caption2,
                color = presetTextColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ActiveRunCard(state: WatchFillerState, context: Context) {
    val fraction = if (state.plannedBytes > 0L) {
        (state.writtenBytes.toFloat() / state.plannedBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val progressLine = stringResource(
        R.string.filler_progress,
        formatSize(context, state.writtenBytes),
        formatSize(context, state.plannedBytes),
    )
    val estimateLine = state.remainingMillis?.let { remaining ->
        stringResource(
            R.string.filler_time_left,
            DateUtils.formatElapsedTime(FillerRunService.secondsFor(remaining)),
        )
    } ?: stringResource(R.string.filler_time_left_calculating)

    StandardWearCard(cornerShape = WearHeroShape) {
        Text(
            text = "${state.percentDone}%",
            style = MaterialTheme.typography.title1,
            color = MaterialTheme.colors.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PROGRESS_BAR_HEIGHT)
                .clip(RoundedCornerShape(PROGRESS_BAR_RADIUS))
                .background(MaterialTheme.colors.onSurface.copy(alpha = 0.2f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(PROGRESS_BAR_HEIGHT)
                    .clip(RoundedCornerShape(PROGRESS_BAR_RADIUS))
                    .background(MaterialTheme.colors.primary),
            )
        }
        Spacer(modifier = Modifier.height(SECTION_GAP))
        Text(
            text = progressLine,
            style = MaterialTheme.typography.caption1,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        state.bytesPerSecond?.let { speed ->
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.filler_speed, formatSize(context, speed)),
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = estimateLine,
            style = MaterialTheme.typography.caption2,
            color = MaterialTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun OutcomeCard(
    outcome: WatchFillerOutcome,
    writtenBytes: Long,
    context: Context,
) {
    val isError = outcome in ERROR_OUTCOMES
    StandardWearCard {
        Text(
            text = stringResource(messageFor(outcome), formatSize(context, writtenBytes)),
            style = MaterialTheme.typography.caption2,
            color = if (isError) MaterialTheme.colors.error else MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReservePresetPickerOverlay(
    selectedReserveBytes: Long,
    context: Context,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val listState = rememberWearDialogListState()
    val groupLabel = stringResource(R.string.filler_reserve_presets)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colors.background)
            .semantics {
                dialog()
                isTraversalGroup = true
            }
            // Taps must not reach the screen underneath. Only taps are taken: consuming every event
            // would also cancel the list's own drag before it starts.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        WearDialogListColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Text(
                    text = groupLabel,
                    style = MaterialTheme.typography.title3.copy(fontWeight = FontWeight.SemiBold),
                    color = wearDialogTitleColor(
                        isLight = WearAppTheme.colors.isLight,
                        onBackground = MaterialTheme.colors.onBackground,
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                )
            }
            items(WatchFillerState.RESERVE_CHOICES_BYTES) { choiceBytes ->
                val label = formatReserveSize(context, choiceBytes)
                StandardWearToggleChip(
                    label = label,
                    checked = choiceBytes == selectedReserveBytes,
                    onCheckedChange = { onSelect(choiceBytes) },
                    radio = true,
                    accessibilityLabel = "$groupLabel: $label",
                )
            }
            item {
                StandardWearChip(
                    label = stringResource(R.string.cancel),
                    onClick = onDismiss,
                    primary = false,
                )
            }
        }
        WearPositionIndicator(listState)
    }
}

internal fun confirmationText(context: Context, state: WatchFillerState): String {
    val planned = ((state.availableBytes ?: 0L) - state.reserveBytes).coerceAtLeast(0L)
    val message = context.getString(
        R.string.filler_confirm_message,
        formatSize(context, planned),
        formatReserveSize(context, state.reserveBytes),
    )
    val loweredNote = if (state.reserveBytes < FILLER_RESERVE_BYTES) {
        context.getString(R.string.filler_confirm_reserve_lowered, formatReserveSize(context, FILLER_RESERVE_BYTES))
    } else {
        null
    }
    return listOfNotNull(message, loweredNote).joinToString("\n")
}

@Composable
private fun CompactDialogMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.body2.copy(
            fontSize = CONFIRM_DIALOG_BODY_FONT_SIZE,
            lineHeight = CONFIRM_DIALOG_BODY_LINE_HEIGHT,
        ),
        color = MaterialTheme.colors.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = CONFIRM_DIALOG_BODY_BOTTOM_GAP),
    )
}

internal fun keepUnitsTogether(formatted: String): String =
    formatted.replace(' ', '\u00A0')

internal fun formatReserveSize(context: Context, bytes: Long): String =
    ReserveLabelFormatter.format(context, bytes) { formatSize(context, it) }

private fun formatSize(context: Context, bytes: Long): String =
    keepUnitsTogether(Formatter.formatShortFileSize(context, bytes))

private fun logWatchAboutProbes() {
}

private val ERROR_OUTCOMES: Set<WatchFillerOutcome> = setOf(
    WatchFillerOutcome.FAILED,
    WatchFillerOutcome.CLEANUP_INCOMPLETE,
    WatchFillerOutcome.NO_PLACE,
    WatchFillerOutcome.NO_ACCESS,
    WatchFillerOutcome.MEASUREMENT_UNAVAILABLE,
    WatchFillerOutcome.INSUFFICIENT_SPACE,
    WatchFillerOutcome.NOT_STARTED,
)

@StringRes
private fun messageFor(outcome: WatchFillerOutcome): Int = when (outcome) {
    WatchFillerOutcome.DONE -> R.string.filler_result_done
    WatchFillerOutcome.CANCELLED -> R.string.filler_result_cancelled
    WatchFillerOutcome.FAILED -> R.string.filler_result_failed
    WatchFillerOutcome.CLEANUP_INCOMPLETE -> R.string.filler_result_cleanup_incomplete
    WatchFillerOutcome.CLEANUP_DONE -> R.string.filler_result_cleanup_done
    WatchFillerOutcome.NO_PLACE -> R.string.filler_result_no_place
    WatchFillerOutcome.NO_ACCESS -> R.string.filler_result_no_access
    WatchFillerOutcome.MEASUREMENT_UNAVAILABLE -> R.string.filler_result_measurement_unavailable
    WatchFillerOutcome.INSUFFICIENT_SPACE -> R.string.filler_result_insufficient_space
    WatchFillerOutcome.BUSY -> R.string.filler_result_busy
    WatchFillerOutcome.NOT_STARTED -> R.string.filler_result_not_started
}

@Composable
private fun DestructiveWearActionChip(
    label: String,
    onClick: () -> Unit,
    icon: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    Chip(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        colors = wearDestructiveChipColors(),
        icon = {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .wrapContentSize(Alignment.Center),
                content = icon,
            )
        },
        label = {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.caption1) {
                WearCaptionText(
                    text = label,
                    maxLines = 2,
                    hyphenateAtFloor = true,
                )
            }
        },
    )
}
