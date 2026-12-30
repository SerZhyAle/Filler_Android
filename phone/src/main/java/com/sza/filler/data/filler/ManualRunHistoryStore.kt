package com.sza.filler.data.filler

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

// New in this app (FILLER-0114), no counterpart in FastMediaSorter's Filler: the local list of manual fills the main
// screen's Run history dialog shows. It is separate from the scheduled-run history of FillScheduleStore, so manual
// wipes and automatic fills stay apart. The file lives in the no-backup directory and never leaves the phone.

/** How a recorded manual fill ended, in the words of the one-line result. */
enum class ManualRunOutcome {
    /** The fill reached the kept-free line and its temporary files were deleted. */
    DONE,

    /** The user stopped it; the temporary files were deleted. */
    STOPPED,

    /** The storage reported a write error; the temporary files were deleted. */
    FAILED,

    /** Some temporary files could not be deleted yet. */
    CLEANUP_PENDING,
}

/**
 * One manual fill.
 *
 * @property startedAt wall-clock start in epoch milliseconds, identifying the record.
 * @property durationMillis elapsed time of the run, measured on the monotonic clock.
 */
data class ManualRunRecord(
    val startedAt: Long,
    val folderName: String,
    val volumeName: String,
    val writtenBytes: Long,
    val durationMillis: Long,
    val outcome: ManualRunOutcome,
) {
    /** Bytes per second over the whole run, or null while the run was too short for an honest figure. */
    val averageBytesPerSecond: Long?
        get() = averageSpeed(writtenBytes, durationMillis)
}

/** Whole-run average; null under one second or with nothing written, so the screen never shows a made-up speed. */
fun averageSpeed(writtenBytes: Long, durationMillis: Long): Long? =
    if (durationMillis < MIN_AVERAGE_SPAN_MILLIS || writtenBytes <= 0) {
        null
    } else {
        writtenBytes * MILLIS_PER_SECOND / durationMillis
    }

private const val MIN_AVERAGE_SPAN_MILLIS = 1_000L
private const val MILLIS_PER_SECOND = 1_000L

/** The newest [ManualRunHistoryStore.LIMIT] manual fills, newest first, in one atomically written JSON file. */
class ManualRunHistoryStore(context: Context) {
    private val file by lazy { AtomicStoreFile(File(context.noBackupFilesDir, STORE_FILE)) }
    private val mutex = Mutex()

    suspend fun records(): List<ManualRunRecord> = withContext(Dispatchers.IO) {
        mutex.withLock { loadOrEmpty() }
    }

    suspend fun add(record: ManualRunRecord) = withContext(Dispatchers.IO) {
        mutex.withLock { save(newest(loadOrEmpty(), record)) }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock { save(emptyList()) }
    }

    // An unreadable file is logged and read as empty: the next save rewrites it. Losing a list of past results is
    // harmless to the fill itself.
    private fun loadOrEmpty(): List<ManualRunRecord> = try {
        val bytes = try {
            file.readBytes()
        } catch (_: FileNotFoundException) {
            return emptyList()
        }
        val array = JSONObject(bytes.toString(Charsets.UTF_8)).optJSONArray("runs") ?: JSONArray()
        List(array.length()) { decode(array.getJSONObject(it)) }
    } catch (e: JSONException) {
        Log.w(LOG_TAG, "Manual run history could not be read", e)
        emptyList()
    } catch (e: IOException) {
        Log.w(LOG_TAG, "Manual run history could not be read", e)
        emptyList()
    }

    private fun decode(json: JSONObject) = ManualRunRecord(
        startedAt = json.getLong("started"),
        folderName = json.optString("folder"),
        volumeName = json.optString("volume"),
        writtenBytes = json.getLong("written"),
        durationMillis = json.getLong("duration"),
        outcome = ManualRunOutcome.entries.firstOrNull { it.name == json.optString("outcome") }
            ?: ManualRunOutcome.DONE,
    )

    private fun save(runs: List<ManualRunRecord>) {
        val array = JSONArray()
        runs.forEach { run ->
            array.put(
                JSONObject()
                    .put("started", run.startedAt)
                    .put("folder", run.folderName)
                    .put("volume", run.volumeName)
                    .put("written", run.writtenBytes)
                    .put("duration", run.durationMillis)
                    .put("outcome", run.outcome.name),
            )
        }
        file.writeBytes(JSONObject().put("runs", array).toString().toByteArray(Charsets.UTF_8))
    }

    companion object {
        /** Owner choice of 2026-12-15 (FILLER-0114): the last 50 manual fills. */
        const val LIMIT = 50
        private const val STORE_FILE = "manual-run-history.json"
        private const val LOG_TAG = "ManualRunHistoryStore"

        /** [record] first, then the older ones, cut to [LIMIT]. */
        fun newest(existing: List<ManualRunRecord>, record: ManualRunRecord): List<ManualRunRecord> =
            (listOf(record) + existing).take(LIMIT)
    }
}
