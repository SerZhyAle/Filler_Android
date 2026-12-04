package com.sza.filler.ui.schedule

import android.Manifest
import android.net.Uri
import android.os.Build
import android.view.KeyEvent
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.sza.filler.R
import com.sza.filler.core.ui.BaseActivity
import com.sza.filler.databinding.ActivityScheduleBinding
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.ui.help.HelpOpenManager

// Ported from FastMediaSorter (ui/scheduledops/ScheduledOperationsActivity.kt, S1009, S3365; FILLER-0085).
// Keeps the ScheduleActivity class name for existing launcher and manifest compatibility while delegating
// all screen and modal dialog behaviour to ScheduledOperationsScreenManager and ScheduledOperationsDialogManager.

/** Host for the scheduled-fills screen. Behaviour lives in [ScheduledOperationsScreenManager]. */
class ScheduleActivity : BaseActivity<ActivityScheduleBinding>() {

    private val viewModel: ScheduleViewModel by viewModels { ScheduleViewModel.Factory }
    private lateinit var screenManager: ScheduledOperationsScreenManager

    // help-surface: SystemFolderPicker
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (::screenManager.isInitialized) {
            screenManager.onFolderPicked(uri)
        } else {
            viewModel.deferFolderPick(uri)
        }
    }

    // help-surface: SystemNotificationPermission
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (::screenManager.isInitialized) {
            screenManager.onNotificationPermissionResult(granted)
        }
    }

    override fun getViewBinding(): ActivityScheduleBinding = ActivityScheduleBinding.inflate(layoutInflater)

    override fun setupViews() {
        screenManager = ScheduledOperationsScreenManager(
            activity = this,
            binding = binding,
            viewModel = viewModel,
            notificationsPermissionLauncher = notificationPermission,
            folderPickerLauncher = folderPicker,
            helpMenuRes = R.menu.menu_filler_help,
            onScheduleSaved = ::askNotificationsAfterSave,
        )
        screenManager.setupViews()
    }

    override fun observeData() {
        screenManager.observeData()
    }

    override fun onResumeWithViews() {
        super.onResumeWithViews()
        screenManager.updateNotificationPermissionButton()
        viewModel.refreshDisplayLabels()
    }

    override fun getInitialFocusView(): View = binding.rowScheduledOpsEnabled

    override fun getMouseScrollTargetView(): View = binding.rvScheduledOps

    override fun getHelpSurfaceId(): String = HELP_SURFACE_ID

    override fun getInputHelpSurface(): UiSurface = UiSurface.SCHEDULED_OPS

    override fun getFocusedHelpAnchor(focused: View?): String? = when (focused?.id) {
        R.id.rowScheduledOpsEnabled -> "master"
        R.id.btnScheduledNotificationPermission -> "notifications"
        R.id.btnAddScheduledOp -> "add"
        R.id.btnRunAllScheduled -> "run-all"
        R.id.btnTogglePauseScheduled -> "pause-all"
        R.id.btnScheduledLog -> "log"
        R.id.btnClearAllScheduled -> "clear-all"
        R.id.rvScheduledOps -> "schedules"
        R.id.containerScheduledHistory, R.id.btnScheduledHistoryClear -> "run-history"
        else -> null
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_F1 &&
            HelpOpenManager.open(this, HELP_SURFACE_ID, UiSurface.SCHEDULED_OPS, getFocusedHelpAnchor(currentFocus))
        ) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun askNotificationsAfterSave() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        /** The row of this screen in the help map (assets/help/help-map.json). */
        const val HELP_SURFACE_ID = "ScheduleActivity"
    }
}
