package com.sza.filler.ui.schedule

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.sza.filler.R
import com.sza.filler.data.schedule.FillHistoryEntry
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.data.schedule.ScheduledRunStatus
import com.sza.filler.databinding.ActivityScheduleBinding
import com.sza.filler.databinding.ItemScheduledLogRowBinding
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.ui.help.HelpToolbarEntryManager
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
// S4479, S4493; FILLER-0085). Deliberate differences:
// - binds ScheduleActivity toolbar with menu_filler_help and HelpOpenManager;
// - Run log panel reads structured FillHistoryEntry rows from FillScheduleData.history.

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

    fun setupViews() {
        binding.root.applySystemBarInsetPadding()
        installToolbar()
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
                val messageRes = if (count > 0) {
                    R.string.scheduled_ops_run_all_started
                } else {
                    R.string.scheduled_ops_run_all_none
                }
                Snackbar.make(binding.root, messageRes, Snackbar.LENGTH_SHORT).show()
            }
        }
        binding.btnTogglePauseScheduled.setOnClickListener {
            viewModel.setPaused(!viewModel.data.value.paused)
        }
        binding.btnScheduledLog.setOnClickListener { toggleHistory() }
        binding.btnScheduledHistoryClear.setOnClickListener { confirmClearHistory() }
        binding.btnClearAllScheduled.setOnClickListener { confirmClearAll() }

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
            binding.btnTogglePauseScheduled.contentDescription = activity.getString(
                if (data.paused) {
                    R.string.scheduled_ops_action_resume_all
                } else {
                    R.string.scheduled_ops_action_pause_all
                },
            )
            if (historyVisible) renderHistory(data.history)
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
            return
        }
        button.isVisible = !hasNotificationPermission()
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
        binding.layoutScheduledOpsActions.isVisible = enabled
        binding.tvNoScheduledOps.isVisible = enabled && viewModel.data.value.schedules.isEmpty()
        binding.rvScheduledOps.isVisible = enabled
        if (!enabled) {
            historyVisible = false
            binding.containerScheduledHistory.isVisible = false
        }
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
        binding.containerScheduledHistory.isVisible = historyVisible
        if (historyVisible) renderHistory(viewModel.data.value.history)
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
        val whenText = DateUtils.formatDateTime(
            activity,
            entry.startedAt,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or
                DateUtils.FORMAT_ABBREV_WEEKDAY,
        )
        val placeText = activity.getString(R.string.filler_location, entry.folderName, entry.volumeName)
        row.tvLogHeadline.text = "$whenText  ·  $placeText"

        val sentence = when (entry.outcome) {
            ScheduledFillOutcome.OK -> activity.getString(
                R.string.filler_result_done,
                Formatter.formatShortFileSize(activity, entry.writtenBytes),
            )
            ScheduledFillOutcome.SKIPPED,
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
        val lateNote = if (entry.dueAt > 0 && entry.startedAt - entry.dueAt > FillScheduleSlots.LATE_AFTER_MILLIS) {
            val lateMinutes = ((entry.startedAt - entry.dueAt) / MILLIS_PER_MINUTE).toInt()
            activity.getString(R.string.schedule_history_late, lateMinutes)
        } else {
            null
        }
        val details = listOfNotNull(lateNote, entry.detailMessage, entry.note)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
            .ifEmpty { null }
        if (details != null) {
            row.btnLogDetails.isVisible = true
            row.btnLogDetails.setOnClickListener { runHistoryDialogManager.showDetails(details) }
        }
        row.root.contentDescription = "${row.tvLogHeadline.text}. $sentence"
        return row.root
    }

    private fun runSingleNow(schedule: FillSchedule) {
        viewModel.runNow(schedule)
        Snackbar.make(
            binding.root,
            activity.getString(R.string.schedule_run_now_started, schedule.folderName),
            Snackbar.LENGTH_SHORT,
        ).show()
    }

    private fun showRunHistory(schedule: FillSchedule) {
        runHistoryDialogManager.show(schedule.id, scheduleLabelOf(schedule))
    }

    private fun showLastRun(schedule: FillSchedule) {
        runHistoryDialogManager.showLastRun(
            schedule.id,
            scheduleLabelOf(schedule),
            ScheduledRunStatus.isSkipped(schedule.lastRunStatus),
        )
    }

    private fun scheduleLabelOf(schedule: FillSchedule): String =
        activity.getString(R.string.filler_location, schedule.folderName, schedule.volumeName)

    private fun confirmClearHistory() {
        // help-surface: ScheduleClearHistoryDialog
        MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_Filler_MaterialAlertDialog_Destructive)
            .setTitle(R.string.schedule_history_clear_title)
            .setMessage(R.string.schedule_history_clear_message)
            .setPositiveButton(R.string.schedule_history_clear) { _, _ -> viewModel.clearHistory() }
            .setNegativeButton(android.R.string.cancel, null)
            .showBoundTo(activity)
    }

    private fun confirmClearAll() {
        // help-surface: ScheduleClearAllDialog
        MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_Filler_MaterialAlertDialog_Destructive)
            .setTitle(R.string.scheduled_ops_confirm_clear)
            .setPositiveButton(R.string.schedule_delete) { _, _ -> viewModel.deleteAll() }
            .setNegativeButton(android.R.string.cancel, null)
            .showBoundTo(activity)
    }

    private fun confirmDelete(schedule: FillSchedule) {
        // help-surface: ScheduleDeleteDialog
        MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_Filler_MaterialAlertDialog_Destructive)
            .setTitle(R.string.schedule_delete_title)
            .setMessage(activity.getString(R.string.schedule_delete_message, schedule.folderName, schedule.volumeName))
            .setPositiveButton(R.string.schedule_delete) { _, _ -> viewModel.delete(schedule.id) }
            .setNegativeButton(android.R.string.cancel, null)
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
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        try {
            activity.startActivity(intent)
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
        const val MILLIS_PER_MINUTE = 60_000L
    }
}
