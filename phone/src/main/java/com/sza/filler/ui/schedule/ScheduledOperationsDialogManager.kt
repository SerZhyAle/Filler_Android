package com.sza.filler.ui.schedule

import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.ui.common.scheduleConfirmMessage
import com.sza.filler.ui.common.scheduleConfirmSummary
import com.sza.filler.util.showBoundToHost
import kotlinx.coroutines.launch

// Ported from FastMediaSorter (ui/scheduledops/ScheduledOperationsDialogManager.kt, S1009, S4522; FILLER-0085).

/**
 * One open create/edit dialog: what it was opened for, plus its saved instance state and pending SAF
 * result when the hosting activity is torn down across rotation or `OpenDocumentTree`.
 */
class ScheduledOpDialogSession(
    val existing: FillSchedule?,
) {
    var savedState: Bundle? = null
    var pendingPickedUri: Uri? = null
}

/**
 * Hosts [ScheduledOperationDialog] across configuration changes and SAF folder picks (`S1009`), and runs
 * the `confirmFill` storage-writability + reserve confirmation gate before persisting a schedule (`S4522`).
 */
class ScheduledOperationsDialogManager(
    private val host: ComponentActivity,
    private val viewModel: ScheduleViewModel,
    private val folderPickerLauncher: ActivityResultLauncher<Uri?>,
    private val onSaved: () -> Unit,
) {
    private var currentDialog: ScheduledOperationDialog? = null

    init {
        host.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) = detachDialog()
            },
        )
    }

    fun openScheduledOperationDialog(existing: FillSchedule?) {
        if (viewModel.dialogSession != null) return
        val session = ScheduledOpDialogSession(existing)
        viewModel.dialogSession = session
        showSession(session)
    }

    /** Reopens the dialog the previous activity instance had open; a no-op when none was. */
    fun restoreDialog() {
        val session = viewModel.dialogSession ?: return
        if (currentDialog == null) showSession(session)
    }

    private fun showSession(session: ScheduledOpDialogSession) {
        host.lifecycleScope.launch {
            if (host.isDestroyed) return@launch
            val options = viewModel.knownFolderOptions(host)
            val dialog = ScheduledOperationDialog(
                context = host,
                options = options,
                existing = session.existing,
                onPickLocalFolder = { folderPickerLauncher.launch(null) },
                onSave = ::confirmFill,
            )
            dialog.setOnDismissListener {
                currentDialog = null
                if (!host.isChangingConfigurations) viewModel.dialogSession = null
            }
            dialog.show()
            currentDialog = dialog
            session.savedState?.let(dialog::onRestoreInstanceState)
            session.savedState = null
            session.pendingPickedUri?.let { uri ->
                session.pendingPickedUri = null
                onFolderPicked(uri)
            }
        }
    }

    /**
     * S4522: a fill schedule is saved only for storage the filler can write now, and only after confirmation
     * naming the folder, volume, kept-free reserve, start time, repeat interval, and active charging/battery
     * guards (with lowered-reserve warning when below 1 GiB; FILLER-0267).
     */
    private fun confirmFill(draft: FillScheduleDraft) {
        host.lifecycleScope.launch {
            val place = viewModel.usablePlace(draft.location)
            if (place == null) {
                Toast.makeText(host, R.string.schedule_not_usable, Toast.LENGTH_LONG).show()
                return@launch
            }
            val reserveText = Formatter.formatShortFileSize(host, draft.reserveBytes)
            val baseMessage = host.scheduleConfirmMessage(
                place.folderName,
                place.volumeName,
                reserveText,
            )
            val scheduleSummary = host.scheduleConfirmSummary(
                draft.startTimeHour,
                draft.startTimeMinute,
                draft.intervalHours,
                draft.intervalMinutes,
                draft.onlyWhileCharging,
                draft.skipOnLowBattery,
            )
            val loweredNote = if (draft.reserveBytes < FILLER_RESERVE_BYTES) {
                host.getString(
                    R.string.filler_confirm_reserve_lowered,
                    Formatter.formatShortFileSize(host, FILLER_RESERVE_BYTES),
                )
            } else {
                null
            }
            // help-surface: ScheduleConfirmDialog
            MaterialAlertDialogBuilder(host)
                .setTitle(R.string.scheduled_ops_fill_confirm_title)
                .setMessage(listOfNotNull(baseMessage, scheduleSummary, loweredNote).joinToString("\n\n"))
                .setPositiveButton(R.string.save) { _, _ ->
                    viewModel.saveSchedule(draft, place)
                    currentDialog?.dismiss()
                    onSaved()
                }
                .setNegativeButton(R.string.cancel, null)
                .showBoundToHost(host)
        }
    }

    private fun detachDialog() {
        val dialog = currentDialog ?: return
        if (host.isChangingConfigurations) {
            viewModel.dialogSession?.savedState = dialog.onSaveInstanceState()
        }
        dialog.dismiss()
    }

    fun onFolderPicked(uri: Uri?) {
        val session = viewModel.dialogSession
        if (uri == null || session == null) return
        if (currentDialog == null) {
            session.pendingPickedUri = uri
            return
        }
        host.lifecycleScope.launch {
            val location = uri.toString()
            val place = viewModel.grantAndResolvePlace(location)
            if (place == null) {
                Toast.makeText(host, R.string.schedule_not_usable, Toast.LENGTH_LONG).show()
            } else {
                currentDialog?.onLocalFolderPicked(location, place)
            }
        }
    }
}
