package com.sza.filler.run

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sza.filler.FillerApplication
import com.sza.filler.widget.ScheduledTasksWidgetRefresher
import kotlinx.coroutines.launch

// Ported in its role from FastMediaSorter (ScheduledOperationsBootReceiver, S4522; ScheduledOperationsClockChangeReceiver,
// S5452; S0025 and FILLER-0122 here): after a restart, an app update, or a device clock/timezone change, stored slots
// are moved/realigned, enabled schedules are queued on WorkManager, and the home-screen widget is refreshed.

class FillScheduleBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isClockChange = action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED
        val isBootOrUpdate = action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!isClockChange && !isBootOrUpdate) return
        val app = context.applicationContext as? FillerApplication ?: return
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                if (isClockChange) {
                    app.realignAndQueueSchedules(keepRunning = true, forceRequeue = true)
                } else {
                    app.queueSchedules()
                    ScheduledTasksWidgetRefresher.refresh(app)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
