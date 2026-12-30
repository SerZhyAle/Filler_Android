package com.sza.filler.run

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleSlots
import java.util.concurrent.TimeUnit

// Ported in its scheduling model from FastMediaSorter release 48 (worker/WorkManagerScheduler.kt, S4522; S0025
// here): one one-time WorkManager request per slot, the next slot computed from the start time and the interval.
// Deliberate differences, recorded in S0025 section 3.4:
// - only the Filler is scheduled, so the source's 597 lines for every operation type shrink to this file;
// - no network constraint: a fill writes to a local storage device and needs no network, which is also why the
//   ACCESS_NETWORK_STATE permission WorkManager merges is removed from the manifest (owner decision Q1);
// - one unique work name per slot (the schedule id and the slot time) under a tag per schedule, instead of the
//   source's one name per operation with REPLACE: the worker queues the next slot while it still runs, and a REPLACE
//   of its own name would cancel the running fill. Queuing a slot is idempotent (KEEP), so the boot re-queue and
//   the app start may queue again without doubling a slot; an edit or a delete cancels by the tag;
// - (FILLER-0233) runAllNow enqueues enabled schedules as one serialized unique WorkManager chain with
//   ExistingWorkPolicy.KEEP (matching upstream serialized Run All without cancelling an in-progress fill on repeat
//   taps) so back-to-back schedules do not collide on FillerEngine's single-run lock.

internal data class FillWorkSpec(
    val scheduleId: String,
    val revision: Long,
    val due: Long,
    val manualTrigger: Boolean,
    val initialDelayMs: Long = 0L,
    val requiresCharging: Boolean = false,
    val tags: Set<String>,
)

internal interface ScheduledWorkDriver {
    fun enqueueUnique(name: String, policy: ExistingWorkPolicy, spec: FillWorkSpec)
    fun enqueueUniqueChain(name: String, policy: ExistingWorkPolicy, specs: List<FillWorkSpec>)
    fun cancelByTag(tag: String)
    fun cancelUnique(name: String)
    fun isRunningByTag(tag: String): Boolean
}

private class WorkManagerScheduledWorkDriver(
    private val appContext: Context,
) : ScheduledWorkDriver {
    private fun workManager() = WorkManager.getInstance(appContext)

    private fun toRequest(spec: FillWorkSpec): OneTimeWorkRequest {
        val builder = OneTimeWorkRequestBuilder<ScheduledFillWorker>()
            .setInputData(
                workDataOf(
                    ScheduledFillWorker.KEY_SCHEDULE to spec.scheduleId,
                    ScheduledFillWorker.KEY_REVISION to spec.revision,
                    ScheduledFillWorker.KEY_DUE to spec.due,
                    ScheduledFillWorker.KEY_MANUAL_TRIGGER to spec.manualTrigger,
                ),
            )
        if (spec.initialDelayMs > 0L) {
            builder.setInitialDelay(spec.initialDelayMs, TimeUnit.MILLISECONDS)
        }
        if (spec.requiresCharging) {
            builder.setConstraints(Constraints.Builder().setRequiresCharging(true).build())
        }
        spec.tags.forEach { builder.addTag(it) }
        return builder.build()
    }

    override fun enqueueUnique(name: String, policy: ExistingWorkPolicy, spec: FillWorkSpec) {
        workManager().enqueueUniqueWork(name, policy, toRequest(spec))
    }

    override fun enqueueUniqueChain(name: String, policy: ExistingWorkPolicy, specs: List<FillWorkSpec>) {
        if (specs.isEmpty()) return
        val requests = specs.map(::toRequest)
        var continuation = workManager().beginUniqueWork(name, policy, requests.first())
        for (request in requests.drop(1)) {
            continuation = continuation.then(request)
        }
        continuation.enqueue()
    }

    override fun cancelByTag(tag: String) {
        workManager().cancelAllWorkByTag(tag)
    }

    override fun cancelUnique(name: String) {
        workManager().cancelUniqueWork(name)
    }

    override fun isRunningByTag(tag: String): Boolean = try {
        workManager().getWorkInfosByTag(tag).get()
            .any { it.state == WorkInfo.State.RUNNING }
    } catch (_: Exception) {
        false
    }
}

/** Queues and cancels the slots of the scheduled fills on WorkManager. */
class FillScheduler internal constructor(
    private val driver: ScheduledWorkDriver,
    private val onCancelIdleNotification: () -> Unit,
) {
    constructor(context: Context) : this(
        driver = WorkManagerScheduledWorkDriver(context.applicationContext),
        onCancelIdleNotification = { ScheduledFillWorker.cancelNotificationIfIdle(context.applicationContext) },
    )

    /** Queues the next slot of [schedule] after [now]; a switched-off schedule queues nothing. */
    fun queueNext(schedule: FillSchedule, now: Long = System.currentTimeMillis()) {
        if (!schedule.enabled) return
        val due = FillScheduleSlots.nextSlot(schedule, now)
        val spec = FillWorkSpec(
            scheduleId = schedule.id,
            revision = schedule.revision,
            due = due,
            manualTrigger = false,
            initialDelayMs = (due - now).coerceAtLeast(0L),
            // FILLER-0115: a due slot of a charging-only schedule waits for the charger instead of writing on battery.
            requiresCharging = schedule.onlyWhileCharging,
            tags = setOf(tag(schedule.id)),
        )
        driver.enqueueUnique("${tag(schedule.id)}-$due", ExistingWorkPolicy.KEEP, spec)
    }

    /** After an edit: the old slots go, a running fill of this schedule included, and the new next slot is queued. */
    fun replace(schedule: FillSchedule) {
        cancel(schedule.id)
        queueNext(schedule)
    }

    fun cancel(scheduleId: String) {
        driver.cancelByTag(tag(scheduleId))
        onCancelIdleNotification()
    }

    /** Cancels pending work for every saved schedule and any queued Run All chain (Pause all, FILLER-0067). */
    fun cancelAll(schedules: List<FillSchedule>) {
        driver.cancelUnique(RUN_ALL_WORK_NAME)
        schedules.forEach { cancel(it.id) }
        if (schedules.isEmpty()) {
            onCancelIdleNotification()
        }
    }

    /** Runs [schedule] immediately on user request without altering its regular cadence (FILLER-0067). */
    fun runNow(schedule: FillSchedule) {
        driver.enqueueUnique(
            "${tag(schedule.id)}-run-now",
            ExistingWorkPolicy.KEEP,
            manualRunSpec(schedule),
        )
    }

    /**
     * Runs every enabled schedule immediately as a single serialized WorkManager chain without altering
     * their regular cadence (`FMS_A` Run all, FILLER-0085; serialized in FILLER-0233).
     */
    fun runAllNow(schedules: List<FillSchedule>): Int {
        val enabled = schedules.filter { it.enabled }
        if (enabled.isEmpty()) return 0
        val specs = enabled.map { manualRunSpec(it, extraTag = RUN_ALL_WORK_NAME) }
        driver.enqueueUniqueChain(RUN_ALL_WORK_NAME, ExistingWorkPolicy.KEEP, specs)
        return enabled.size
    }

    /** The boot re-queue and the app start: every switched-on schedule has its next slot queued. */
    fun queueAll(schedules: List<FillSchedule>, now: Long = System.currentTimeMillis()) {
        schedules.forEach { queueNext(it, now) }
    }

    /**
     * Re-queues every enabled schedule after a clock or time-zone change (S5452, FILLER-0122):
     * cancels stale pending slots so WorkManager recalculates initialDelay against [now].
     * When [keepRunning] is true, leaves any schedule with a RUNNING worker untouched so an active
     * fill is not cancelled mid-write.
     */
    fun rescheduleAll(
        schedules: List<FillSchedule>,
        keepRunning: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ) {
        schedules.forEach { schedule ->
            if (!schedule.enabled) return@forEach
            if (keepRunning && isScheduleRunning(schedule.id)) return@forEach
            cancel(schedule.id)
            queueNext(schedule, now)
        }
    }

    private fun manualRunSpec(schedule: FillSchedule, extraTag: String? = null): FillWorkSpec = FillWorkSpec(
        scheduleId = schedule.id,
        revision = schedule.revision,
        due = 0L,
        manualTrigger = true,
        tags = if (extraTag != null) setOf(tag(schedule.id), extraTag) else setOf(tag(schedule.id)),
    )

    private fun isScheduleRunning(scheduleId: String): Boolean = driver.isRunningByTag(tag(scheduleId))

    private fun tag(scheduleId: String) = "$TAG_PREFIX$scheduleId"

    internal companion object {
        const val TAG_PREFIX = "fill-schedule-"
        const val RUN_ALL_WORK_NAME = "fill-schedule-run-all"
    }
}
