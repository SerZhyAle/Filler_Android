package com.sza.filler.data.schedule

import android.content.Context
import android.util.Log
import com.sza.filler.data.filler.AtomicStoreFile
import com.sza.filler.domain.filler.FILLER_MIN_RESERVE_BYTES
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.domain.filler.ScheduledFillReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

// This product's own (S0025, upgraded in FILLER-0085), written after the pattern of the ported FillerSessionJournal:
// one app-private JSON file in noBackupFilesDir behind an AtomicFile and a mutex, read from disk on every access so
// the worker of a cold process sees what the screen saved. Migrates v1 schedule JSON records (minute + interval days
// + lastFillDay) losslessly to v2 (startTimeHour/Minute, intervalHours/Minutes, reserveBytes, silentMode,
// lastRunAt/lastSuccessAt/lastRunStatus/nextRunAt, masterEnabled) without losing user-authored schedules or history
// (Canon Invariant 10). No other product reads this file.

/** Everything the schedule screen shows: the saved schedules, history newest first, master toggle and pause flag. */
data class FillScheduleData(
    val schedules: List<FillSchedule> = emptyList(),
    val history: List<FillHistoryEntry> = emptyList(),
    val masterEnabled: Boolean = true,
    val paused: Boolean = false,
)

class FillScheduleStore(
    context: Context,
    scope: CoroutineScope,
) {
    private val file by lazy { AtomicStoreFile(File(context.noBackupFilesDir, STORE_FILE)) }
    private val mutex = Mutex()
    private val current = MutableStateFlow(FillScheduleData())
    val data: StateFlow<FillScheduleData> = current.asStateFlow()

    private val loadedState = MutableStateFlow(false)
    /** True once the initial disk read has completed so UI reconcile never acts on placeholder state. */
    val loaded: StateFlow<Boolean> = loadedState.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                current.value = loadOrEmpty()
                loadedState.value = true
            }
        }
    }

    suspend fun snapshot(): FillScheduleData = read { it }

    suspend fun schedules(): List<FillSchedule> = read { it.schedules }

    suspend fun schedule(id: String): FillSchedule? = read { data -> data.schedules.firstOrNull { it.id == id } }

    suspend fun historyFor(scheduleId: String): List<FillHistoryEntry> =
        read { data -> data.history.filter { it.scheduleId == scheduleId } }

    /** Adds [schedule] or replaces the one with its id. */
    suspend fun save(schedule: FillSchedule) = change { data ->
        val others = data.schedules.filterNot { it.id == schedule.id }
        val index = data.schedules.indexOfFirst { it.id == schedule.id }
        val schedules = if (index < 0) others + schedule else others.toMutableList().apply { add(index, schedule) }
        data.copy(schedules = schedules)
    }

    /**
     * Atomically applies [transform] to every stored schedule and writes to disk only when at least one
     * schedule changed. Returns true when any schedule was updated.
     */
    suspend fun updateSchedules(transform: (FillSchedule) -> FillSchedule): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val loaded = loadOrEmpty()
            var changed = false
            val updated = loaded.schedules.map { existing ->
                val next = transform(existing)
                if (next != existing) changed = true
                next
            }
            if (changed) {
                val nextData = loaded.copy(schedules = updated)
                save(nextData)
                current.value = nextData
            }
            changed
        }
    }

    /** Removes the schedule; its history stays, so what it did remains readable. */
    suspend fun delete(id: String) = change { data -> data.copy(schedules = data.schedules.filterNot { it.id == id }) }

    /** Removes all schedules (`Clear all`); history stays unless cleared separately. */
    suspend fun deleteAll() = change { data -> data.copy(schedules = emptyList()) }

    suspend fun addHistory(entry: FillHistoryEntry) = change { data ->
        data.copy(history = (listOf(entry) + data.history).take(HISTORY_LIMIT))
    }

    /**
     * Atomically appends [entry] to the history and applies [FillSchedule.afterRun] to the matching schedule.
     * Returns the updated schedule, or null if the schedule was deleted before the run finished.
     */
    suspend fun recordRunResult(
        scheduleId: String,
        entry: FillHistoryEntry,
        finishedAt: Long,
        reasonText: String? = entry.detailMessage ?: entry.reason?.name,
    ): FillSchedule? {
        var updatedSchedule: FillSchedule? = null
        change { data ->
            val nextHistory = (listOf(entry) + data.history).take(HISTORY_LIMIT)
            val nextSchedules = data.schedules.map { existing ->
                if (existing.id == scheduleId) {
                    existing.afterRun(entry.outcome, reasonText, entry.startedAt, finishedAt)
                        .also { updatedSchedule = it }
                } else {
                    existing
                }
            }
            data.copy(schedules = nextSchedules, history = nextHistory)
        }
        return updatedSchedule
    }

    suspend fun clearHistory() = change { data -> data.copy(history = emptyList()) }

    suspend fun isMasterEnabled(): Boolean = read { it.masterEnabled }

    suspend fun setMasterEnabled(enabled: Boolean) = change { data -> data.copy(masterEnabled = enabled) }

    suspend fun isPaused(): Boolean = read { it.paused }

    suspend fun setPaused(paused: Boolean) = change { data -> data.copy(paused = paused) }

    private suspend fun <T> read(block: (FillScheduleData) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { block(loadOrEmpty()) }
    }

    private suspend fun change(block: (FillScheduleData) -> FillScheduleData) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = block(loadOrEmpty())
            save(next)
            current.value = next
        }
    }

    // An unreadable file is logged and read as empty: the next save rewrites it. A schedule lost this way stops
    // running, which is the safe direction for a feature that writes to storage unattended.
    private fun loadOrEmpty(): FillScheduleData = try {
        load()
    } catch (e: JSONException) {
        Log.w(LOG_TAG, "Schedule store could not be read", e)
        FillScheduleData()
    } catch (e: IOException) {
        Log.w(LOG_TAG, "Schedule store could not be read", e)
        FillScheduleData()
    }

    private fun load(): FillScheduleData {
        val bytes = try {
            file.readBytes()
        } catch (_: FileNotFoundException) {
            return FillScheduleData()
        }
        val json = JSONObject(bytes.toString(Charsets.UTF_8))
        val schedules = json.optJSONArray("schedules") ?: JSONArray()
        val history = json.optJSONArray("history") ?: JSONArray()
        return FillScheduleData(
            schedules = List(schedules.length()) { decodeSchedule(schedules.getJSONObject(it)) },
            history = List(history.length()) { decodeEntry(history.getJSONObject(it)) },
            masterEnabled = json.optBoolean("masterEnabled", true),
            paused = json.optBoolean("paused", false),
        )
    }

    private fun decodeSchedule(json: JSONObject): FillSchedule {
        val isV2 = json.has("intervalHours")
        val startTimeHour: Int
        val startTimeMinute: Int
        val intervalHours: Int
        val intervalMinutes: Int
        val nextRunAt: Long?

        if (isV2) {
            startTimeHour = json.getInt("startTimeHour").coerceIn(0, 23)
            startTimeMinute = json.getInt("startTimeMinute").coerceIn(0, 59)
            intervalHours = json.getInt("intervalHours").coerceIn(0, FillScheduleSlots.MAX_INTERVAL_HOURS)
            intervalMinutes = json.getInt("intervalMinutes").coerceIn(0, 59)
            nextRunAt = json.optNullableLong("nextRunAt")
        } else {
            // Lossless v1 migration (S0025 -> FILLER-0085): minute-of-day -> HH:MM, interval days -> hours.
            val minuteOfDay = json.getInt("minute").coerceIn(0, 24 * 60 - 1)
            startTimeHour = minuteOfDay / 60
            startTimeMinute = minuteOfDay % 60
            val intervalDays = json.getInt("interval").coerceAtLeast(1)
            intervalHours = (intervalDays * 24).coerceAtMost(FillScheduleSlots.MAX_INTERVAL_HOURS)
            intervalMinutes = 0
            val firstDay = json.optNullableLong("firstDay")
            nextRunAt = firstDay?.let { day ->
                LocalDate.ofEpochDay(day)
                    .atTime(LocalTime.of(startTimeHour, startTimeMinute))
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }
        }

        val rawReserve = json.optLong("reserveBytes", FILLER_RESERVE_BYTES)
        val reserveBytes = rawReserve.coerceAtLeast(FILLER_MIN_RESERVE_BYTES)

        return FillSchedule(
            id = json.getString("id"),
            location = json.getString("location"),
            folderName = json.getString("folder"),
            volumeName = json.getString("volume"),
            startTimeHour = startTimeHour,
            startTimeMinute = startTimeMinute,
            intervalHours = intervalHours,
            intervalMinutes = intervalMinutes,
            enabled = json.getBoolean("enabled"),
            silentMode = json.optBoolean("silentMode", false),
            reserveBytes = reserveBytes,
            onlyWhileCharging = json.optBoolean("onlyWhileCharging", false),
            skipOnLowBattery = json.optBoolean("skipOnLowBattery", false),
            lastRunAt = json.optNullableLong("lastRunAt"),
            lastSuccessAt = json.optNullableLong("lastSuccessAt"),
            lastRunStatus = json.optNullableString("lastRunStatus"),
            nextRunAt = nextRunAt,
            revision = json.optLong("revision", 0L),
        )
    }

    private fun decodeEntry(json: JSONObject): FillHistoryEntry {
        val startedAt = json.getLong("started")
        return FillHistoryEntry(
            scheduleId = json.getString("schedule"),
            folderName = json.getString("folder"),
            volumeName = json.getString("volume"),
            dueAt = json.getLong("due"),
            startedAt = startedAt,
            finishedAt = json.optLong("finished", startedAt),
            outcome = ScheduledFillOutcome.entries.firstOrNull { it.name == json.getString("outcome") }
                ?: ScheduledFillOutcome.ERROR,
            reason = ScheduledFillReason.fromName(json.optNullableString("reason")),
            writtenBytes = json.getLong("written"),
            detailMessage = json.optNullableString("detailMessage"),
            note = json.optNullableString("note"),
        )
    }

    private fun save(data: FillScheduleData) {
        val schedules = JSONArray()
        data.schedules.forEach { schedule ->
            schedules.put(
                JSONObject()
                    .put("id", schedule.id)
                    .put("location", schedule.location)
                    .put("folder", schedule.folderName)
                    .put("volume", schedule.volumeName)
                    .put("startTimeHour", schedule.startTimeHour)
                    .put("startTimeMinute", schedule.startTimeMinute)
                    .put("intervalHours", schedule.intervalHours)
                    .put("intervalMinutes", schedule.intervalMinutes)
                    .put("enabled", schedule.enabled)
                    .put("silentMode", schedule.silentMode)
                    .put("reserveBytes", schedule.reserveBytes)
                    .put("onlyWhileCharging", schedule.onlyWhileCharging)
                    .put("skipOnLowBattery", schedule.skipOnLowBattery)
                    .put("lastRunAt", schedule.lastRunAt ?: JSONObject.NULL)
                    .put("lastSuccessAt", schedule.lastSuccessAt ?: JSONObject.NULL)
                    .put("lastRunStatus", schedule.lastRunStatus ?: JSONObject.NULL)
                    .put("nextRunAt", schedule.nextRunAt ?: JSONObject.NULL)
                    .put("revision", schedule.revision),
            )
        }
        val history = JSONArray()
        data.history.forEach { entry ->
            history.put(
                JSONObject()
                    .put("schedule", entry.scheduleId)
                    .put("folder", entry.folderName)
                    .put("volume", entry.volumeName)
                    .put("due", entry.dueAt)
                    .put("started", entry.startedAt)
                    .put("finished", entry.finishedAt)
                    .put("outcome", entry.outcome.name)
                    .put("reason", entry.reason?.name ?: JSONObject.NULL)
                    .put("written", entry.writtenBytes)
                    .put("detailMessage", entry.detailMessage ?: JSONObject.NULL)
                    .put("note", entry.note ?: JSONObject.NULL),
            )
        }
        val json = JSONObject()
            .put("schedules", schedules)
            .put("history", history)
            .put("masterEnabled", data.masterEnabled)
            .put("paused", data.paused)
        file.writeBytes(json.toString().toByteArray(Charsets.UTF_8))
    }

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else getLong(key)

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private companion object {
        const val STORE_FILE = "fill-schedules.json"
        const val LOG_TAG = "FillScheduleStore"
        const val HISTORY_LIMIT = 200
    }
}
