package com.sza.filler.ui.schedule

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import androidx.activity.result.ActivityResultLauncher
import androidx.annotation.StringRes
import androidx.appcompat.widget.TooltipCompat
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.sza.filler.R
import com.sza.filler.core.util.AppDateTimeFormatter
import com.sza.filler.data.schedule.FillHistoryEntry
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.ScheduledRunStatus
import com.sza.filler.databinding.ActivityScheduleBinding
import com.sza.filler.databinding.ItemScheduledLogRowBinding
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.ui.common.backgroundop.BackgroundOperationBarState
import com.sza.filler.ui.common.dialog.DialogOverflowHelper
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.ui.common.placeLabel
import com.sza.filler.ui.common.scheduleDeleteMessage
import com.sza.filler.ui.common.scheduleRunNowText
import com.sza.filler.ui.help.HelpToolbarEntryManager
import com.sza.filler.util.appNotificationSettingsIntent
import com.sza.filler.util.showBoundTo
import com.sza.filler.utils.applySystemBarInsetPadding
import com.sza.filler.utils.collectOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// Ported from FastMediaSorter (ui/scheduledops/ScheduledOperationsScreenManager.kt, S3365, S4075, S4211, S4478,
// S4479, S4493, S5341; FILLER-0085, FILLER-0120). Deliberate differences:
// - binds ScheduleActivity toolbar with menu_filler_help and HelpOpenManager;
// - Run log panel reads structured FillHistoryEntry rows from FillScheduleData.history;
// - omits upstream-only AutoSortRulesActivity wiring and SOURCE-PIN prompts (Filler has neither);
// - dims and disables the list actions that have nothing to act on (FILLER-0158);
// - keeps History reachable when master toggle is off while recorded runs exist, and suppresses/anchors
//   transient start snackbars against the live background-operation progress bar (FILLER-0230);
// - enables persistent scrollbars, vertical fading edges, and scroll indicators on landscape
//   scrollScheduledControls (FILLER-0276).

internal data class ScheduleContentVisibility(
    val actionsVisible: Boolean,
    val scheduleControlsVisible: Boolean,
    val historyButtonVisible: Boolean,
    val historyPanelVisible: Boolean,
    val emptyMessageVisible: Boolean,
    val listVisible: Boolean,
)

internal fun computeScheduleContentVisibility(
    masterEnabled: Boolean,
    hasSchedules: Boolean,
    hasHistory: Boolean,
    historyOpen: Boolean,
): ScheduleContentVisibility {
    val canShowHistory = masterEnabled || hasHistory
    return ScheduleContentVisibility(
        actionsVisible = canShowHistory,
        scheduleControlsVisible = masterEnabled,
        historyButtonVisible = canShowHistory,
        historyPanelVisible = canShowHistory && historyOpen,
        emptyMessageVisible = masterEnabled && !hasSchedules,
        listVisible = masterEnabled,
    )
}

/**
 * Resolves where D-pad/keyboard Right moves from the Schedules master toggle so focus reaches
 * the visible action strip cleanly instead of jumping upward into the toolbar help button (FILLER-0238).
 */
internal fun resolveMasterToggleNextFocusRightId(
    selfId: Int,
    addButtonVisible: Boolean,
    addButtonId: Int,
    historyButtonVisible: Boolean,
    historyButtonEnabled: Boolean,
    historyButtonId: Int,
    notificationButtonVisible: Boolean,
    notificationButtonId: Int,
): Int = when {
    addButtonVisible -> addButtonId
    historyButtonVisible && historyButtonEnabled -> historyButtonId
    notificationButtonVisible -> notificationButtonId
    else -> selfId
}

/** Keeps scheduled-fills screen behaviour out of the [ScheduleActivity] lifecycle host. */
class ScheduledOperationsScreenManager(
    private val activity: ScheduleActivity,
    private val binding: ActivityScheduleBinding,
    private val viewModel: ScheduleViewModel,
    private val notificationsPermissionLauncher: ActivityResultLauncher<String>,
    folderPickerLauncher: ActivityResultLauncher<Uri?>,
    @androidx.annotation.MenuRes private val helpMenuRes: Int,
    private val onScheduleSaved: () -> Unit,
) {
    private val dialogManager = ScheduledOperationsDialogManager(
        host = activity,
        viewModel = viewModel,
        folderPickerLauncher = folderPickerLauncher,
        onSaved = onScheduleSaved,
    )
    private val runHistoryDialogManager = ScheduledRunHistoryDialogManager(activity, viewModel)
    private lateinit var scheduledAdapter: ScheduledOperationsAdapter
    private var reconcileJob: Job? = null
    private var historyVisible = false
    private var requestedNotificationsFromButton = false
    private var activeStartSnackbar: Snackbar? = null
    private var backgroundBarActive = false

    fun setupViews() {
        binding.root.applySystemBarInsetPadding()
        installToolbar()
        DialogOverflowHelper.enablePersistentScrollCue(
            binding.scrollScheduledControls,
            activity.resources.getDimensionPixelSize(R.dimen.scroll_fade_length),
        )
        scheduledAdapter = ScheduledOperationsAdapter(
            onToggle = viewModel::toggleEnabled,
            onEdit = { op -> dialogManager.openScheduledOperationDialog(op) },
            onDelete = ::confirmDelete,
            onRunNow = ::runSingleNow,
            onHistory = ::showRunHistory,
            onRunStatus = ::showLastRun,
        )
        binding.rvScheduledOps.layoutManager = LinearLayoutManager(activity)
        binding.rvScheduledOps.itemAnimator = null
        binding.rvScheduledOps.adapter = scheduledAdapter

        binding.rowScheduledOpsEnabled.setOnCheckedChangeListener { isChecked ->
            viewModel.setMasterEnabled(isChecked)
            renderContentVisibility(isChecked)
            if (isChecked) askNotificationsSilentlyIfNeeded()
        }
        binding.btnScheduledNotificationPermission.setOnClickListener { requestNotificationsFromButton() }
        binding.btnAddScheduledOp.setOnClickListener { dialogManager.openScheduledOperationDialog(null) }
        binding.btnRunAllScheduled.setOnClickListener {
            viewModel.runAllNow { count ->
                if (count > 0) {
                    showStartSnackbar(activity.getString(R.string.scheduled_ops_run_all_started))
                } else {
                    showAnchoredSnackbar(R.string.scheduled_ops_run_all_none)
                }
            }
        }
        binding.btnTogglePauseScheduled.setOnClickListener {
            viewModel.setPaused(!viewModel.data.value.paused)
        }
        binding.btnScheduledLog.setOnClickListener { toggleHistory() }
        binding.btnScheduledHistoryClear.setOnClickListener { confirmClearHistory() }
        binding.btnClearAllScheduled.setOnClickListener { confirmClearAll() }
        TooltipCompat.setTooltipText(binding.btnAddScheduledOp, activity.getString(R.string.scheduled_ops_btn_add))
        TooltipCompat.setTooltipText(binding.btnRunAllScheduled, activity.getString(R.string.scheduled_ops_action_run_all))
        TooltipCompat.setTooltipText(binding.btnTogglePauseScheduled, activity.getString(R.string.scheduled_ops_action_pause_all))
        TooltipCompat.setTooltipText(binding.btnScheduledLog, activity.getString(R.string.scheduled_ops_btn_log))
        TooltipCompat.setTooltipText(binding.btnClearAllScheduled, activity.getString(R.string.scheduled_ops_btn_clear_all))

        updateNotificationPermissionButton()
        dialogManager.restoreDialog()
    }

    fun observeData() {
        activity.collectOnLifecycle(viewModel.data) { data ->
            scheduledAdapter.globallyPaused = data.paused
            scheduledAdapter.submitList(data.schedules)
            binding.rowScheduledOpsEnabled.setCheckedSilently(data.masterEnabled)
            renderContentVisibility(data.masterEnabled)
            binding.btnTogglePauseScheduled.setIconResource(
                if (data.paused) R.drawable.ic_action_run else R.drawable.ic_media_pause,
            )
            val pauseLabel = activity.getString(
                if (data.paused) {
                    R.string.scheduled_ops_action_resume_all
                } else {
                    R.string.scheduled_ops_action_pause_all
                },
            )
            binding.btnTogglePauseScheduled.contentDescription = pauseLabel
            TooltipCompat.setTooltipText(binding.btnTogglePauseScheduled, pauseLabel)
            // Only the landscape layout labels this button; the portrait one is icon-only and must stay so.
            if (binding.btnTogglePauseScheduled.text.isNotEmpty()) binding.btnTogglePauseScheduled.text = pauseLabel
            if (historyVisible) renderHistory(data.history)
            renderActionStates()
        }
        activity.collectOnLifecycle(activity.backgroundOperationTrackManager.barState()) { barState ->
            backgroundBarActive = barState != BackgroundOperationBarState.Hidden
            if (backgroundBarActive) {
                activeStartSnackbar?.dismiss()
                activeStartSnackbar = null
            }
        }
        activity.collectOnLifecycle(
            combine(
                viewModel.loaded,
                viewModel.data.map { it.schedules }.distinctUntilChanged(),
            ) { loaded, schedules -> loaded to schedules }
                .filter { (loaded, _) -> loaded }
                .map { (_, schedules) -> schedules },
        ) {
            scheduleToggleReconcile()
        }
    }

    fun onFolderPicked(uri: Uri?) {
        dialogManager.onFolderPicked(uri)
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        val openSettings = !granted && requestedNotificationsFromButton &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        requestedNotificationsFromButton = false
        updateNotificationPermissionButton()
        if (openSettings) openNotificationSettings()
    }

    fun updateNotificationPermissionButton() {
        val button = binding.btnScheduledNotificationPermission
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            button.isVisible = false
            updateMasterToggleFocusNavigation()
            return
        }
        button.isVisible = !hasNotificationPermission()
        updateMasterToggleFocusNavigation()
    }

    private fun installToolbar() {
        binding.toolbar.setUpNavigation(activity)
        HelpToolbarEntryManager.install(
            toolbar = binding.toolbar,
            activity = activity,
            surfaceId = ScheduleActivity.HELP_SURFACE_ID,
            uiSurface = UiSurface.SCHEDULED_OPS,
        )
    }

    private fun renderContentVisibility(enabled: Boolean) {
        val data = viewModel.data.value
        val visibility = computeScheduleContentVisibility(
            masterEnabled = enabled,
            hasSchedules = data.schedules.isNotEmpty(),
            hasHistory = data.history.isNotEmpty(),
            historyOpen = historyVisible,
        )
        binding.layoutScheduledOpsActions.isVisible = visibility.actionsVisible
        binding.btnAddScheduledOp.isVisible = visibility.scheduleControlsVisible
        binding.btnRunAllScheduled.isVisible = visibility.scheduleControlsVisible
        binding.btnTogglePauseScheduled.isVisible = visibility.scheduleControlsVisible
        binding.btnClearAllScheduled.isVisible = visibility.scheduleControlsVisible
        binding.btnScheduledLog.isVisible = visibility.historyButtonVisible
        binding.tvNoScheduledOps.isVisible = visibility.emptyMessageVisible
        binding.rvScheduledOps.isVisible = visibility.listVisible
        if (!visibility.historyPanelVisible) {
            historyVisible = false
        }
        binding.containerScheduledHistory.isVisible = visibility.historyPanelVisible
        updateMasterToggleFocusNavigation()
    }

    private fun scheduleToggleReconcile() {
        reconcileJob?.cancel()
        reconcileJob = activity.lifecycleScope.launch {
            delay(RECONCILE_DEBOUNCE_MS)
            val desired = viewModel.reconcileTarget() ?: return@launch
            viewModel.setMasterEnabled(desired)
        }
    }

    private fun toggleHistory() {
        historyVisible = !historyVisible
        renderContentVisibility(viewModel.data.value.masterEnabled)
        if (historyVisible) renderHistory(viewModel.data.value.history)
        renderActionStates()
    }

    /** The run log outlives the schedules, so its button stays live while it has rows or its panel is open. */
    private fun renderActionStates() {
        val data = viewModel.data.value
        val hasSchedules = data.schedules.isNotEmpty()
        setActionEnabled(binding.btnRunAllScheduled, hasSchedules)
        setActionEnabled(binding.btnTogglePauseScheduled, hasSchedules)
        setActionEnabled(binding.btnClearAllScheduled, hasSchedules)
        setActionEnabled(binding.btnScheduledLog, hasSchedules || historyVisible || data.history.isNotEmpty())
        updateMasterToggleFocusNavigation()
    }

    private fun updateMasterToggleFocusNavigation() {
        binding.rowScheduledOpsEnabled.nextFocusRightId = resolveMasterToggleNextFocusRightId(
            selfId = binding.rowScheduledOpsEnabled.id,
            addButtonVisible = binding.btnAddScheduledOp.isVisible,
            addButtonId = binding.btnAddScheduledOp.id,
            historyButtonVisible = binding.btnScheduledLog.isVisible,
            historyButtonEnabled = binding.btnScheduledLog.isEnabled,
            historyButtonId = binding.btnScheduledLog.id,
            notificationButtonVisible = binding.btnScheduledNotificationPermission.isVisible,
            notificationButtonId = binding.btnScheduledNotificationPermission.id,
        )
    }

    /** The buttons' flat icon tint has no disabled state, so the dimming is applied to the whole button. */
    private fun setActionEnabled(button: View, enabled: Boolean) {
        button.isEnabled = enabled
        button.alpha = if (enabled) 1f else DISABLED_ACTION_ALPHA
    }

    private fun renderHistory(entries: List<FillHistoryEntry>) {
        val rows = binding.containerScheduledHistoryRows
        rows.removeAllViews()
        binding.tvScheduledHistoryEmpty.isVisible = entries.isEmpty()
        entries.take(MAX_LOG_ROWS).forEach { entry -> rows.addView(buildHistoryRow(entry)) }
    }

    private fun buildHistoryRow(entry: FillHistoryEntry): View {
        val row = ItemScheduledLogRowBinding.inflate(
            LayoutInflater.from(activity),
            binding.containerScheduledHistoryRows,
            false,
        )
        val whenText = AppDateTimeFormatter.formatDateTimeWithWeekday(activity, entry.startedAt)
        val placeText = activity.placeLabel(entry.folderName, entry.volumeName)
        row.tvLogHeadline.text = "$whenText  ·  $placeText"

        val sentence = when (entry.outcome) {
            ScheduledFillOutcome.OK -> activity.getString(
                R.string.filler_result_done,
                Formatter.formatShortFileSize(activity, entry.writtenBytes),
            )
            ScheduledFillOutcome.SKIPPED,
            ScheduledFillOutcome.STOPPED,
            ScheduledFillOutcome.ERROR -> activity.getString(ScheduledRunReasonText.of(entry.reason, entry.outcome))
        }
        row.tvLogMessage.text = sentence
        row.tvLogMessage.setTextColor(
            MaterialColors.getColor(
                row.tvLogMessage,
                if (entry.outcome == ScheduledFillOutcome.ERROR) {
                    androidx.appcompat.R.attr.colorError
                } else {
                    com.google.android.material.R.attr.colorOnSurfaceVariant
                },
            ),
        )
        val details = ScheduledRunDetailsFormatter.format(activity, entry)
        if (details != null) {
            row.btnLogDetails.isVisible = true
            row.btnLogDetails.setOnClickListener { runHistoryDialogManager.showDetails(details) }
        }
        row.root.contentDescription = "${row.tvLogHeadline.text}. $sentence"
        return row.root
    }

    private fun runSingleNow(schedule: FillSchedule) {
        viewModel.runNow(schedule)
        showStartSnackbar(activity.scheduleRunNowText(schedule.folderName))
    }

    private fun showStartSnackbar(message: CharSequence) {
        if (backgroundBarActive || activity.backgroundOperationBarView?.isVisible == true) return
        activeStartSnackbar?.dismiss()
        activeStartSnackbar = Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).also { snackbar ->
            snackbar.show()
        }
    }

    private fun showAnchoredSnackbar(@StringRes messageRes: Int) {
        val snackbar = Snackbar.make(binding.root, messageRes, Snackbar.LENGTH_SHORT)
        activity.backgroundOperationBarView?.takeIf { it.isVisible }?.let(snackbar::setAnchorView)
        snackbar.show()
    }

    private fun showRunHistory(schedule: FillSchedule) {
        runHistoryDialogManager.show(schedule.id, scheduleLabelOf(schedule))
    }

    private fun showLastRun(schedule: FillSchedule) {
        runHistoryDialogManager.showLastRun(
            schedule.id,
            scheduleLabelOf(schedule),
            ScheduledRunStatus.outcomeOf(schedule.lastRunStatus),
        )
    }

    private fun scheduleLabelOf(schedule: FillSchedule): String =
        activity.placeLabel(schedule.folderName, schedule.volumeName)

    private fun confirmClearHistory() {
        // help-surface: ScheduleClearHistoryDialog
        MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_Filler_MaterialAlertDialog_Destructive)
            .setTitle(R.string.schedule_history_clear_title)
            .setMessage(R.string.schedule_history_clear_message)
            .setPositiveButton(R.string.schedule_history_clear) { _, _ -> viewModel.clearHistory() }
            .setNegativeButton(R.string.cancel, null)
            .showBoundTo(activity)
    }

    private fun confirmClearAll() {
        // help-surface: ScheduleClearAllDialog
        MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_Filler_MaterialAlertDialog_Destructive)
            .setTitle(R.string.scheduled_ops_confirm_clear)
            .setPositiveButton(R.string.schedule_delete) { _, _ -> viewModel.deleteAll() }
            .setNegativeButton(R.string.cancel, null)
            .showBoundTo(activity)
    }

    private fun confirmDelete(schedule: FillSchedule) {
        // help-surface: ScheduleDeleteDialog
        MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_Filler_MaterialAlertDialog_Destructive)
            .setTitle(R.string.schedule_delete_title)
            .setMessage(activity.scheduleDeleteMessage(schedule.folderName, schedule.volumeName))
            .setPositiveButton(R.string.schedule_delete) { _, _ -> viewModel.delete(schedule.id) }
            .setNegativeButton(R.string.cancel, null)
            .showBoundTo(activity)
    }

    private fun askNotificationsSilentlyIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            requestedNotificationsFromButton = false
            notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestNotificationsFromButton() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        requestedNotificationsFromButton = true
        notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun hasNotificationPermission(): Boolean = ContextCompat.checkSelfPermission(
        activity,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED

    private fun openNotificationSettings() {
        try {
            activity.startActivity(appNotificationSettingsIntent(activity))
        } catch (_: ActivityNotFoundException) {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", activity.packageName, null),
            )
            try {
                activity.startActivity(fallback)
            } catch (e: ActivityNotFoundException) {
                Log.w(LOG_TAG, "No system notification settings activity available", e)
            }
        }
    }

    private companion object {
        const val LOG_TAG = "ScheduledScreenManager"
        const val RECONCILE_DEBOUNCE_MS = 250L
        const val MAX_LOG_ROWS = 200
        const val DISABLED_ACTION_ALPHA = 0.38f
    }
}
