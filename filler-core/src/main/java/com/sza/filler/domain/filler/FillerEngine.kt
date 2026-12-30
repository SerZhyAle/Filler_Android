package com.sza.filler.domain.filler

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.IOException

// Ported from FastMediaSorter release 48 (domain/filler/FillerEngine.kt, S4521). Deliberate differences:
// - no javax.inject annotation: this app has no dependency injection, so the surface constructs the engine;
// - the reserve floor FILLER_MIN_RESERVE_BYTES (owner order of 2026-11-13, S0003; catalog proposal
//   FILLER-RESERVE rule 2): a smaller reserve is refused before a session begins, the way the source refuses
//   a reserve of zero or less;
// - the write chunk BUFFER_BYTES is 8 MiB, not release 48's 1 MiB: taken from the source's working tree
//   (S4556, not in release 48, S0009); the free-space check before every chunk and the bound by the reserve
//   are unchanged;
// - the resume of a session that a closed app left unfinished (owner decision of 2026-11-16, S0049): resume()
//   continues the write phase with the reserve of the call, then ends the session as a finished fill. The source
//   has no continuation: its recovery is deletion only. The journal gains the index the continuation writes next
//   and the storage gains the discarding of a prepared but never recorded create, both marked with this ticket.
// - the optional limit of a run (owner approval of 2026-12-15, FILLER-0116): run() takes limitBytes, and the write
//   phase stops once it has written that much even when more free space is left above the reserve. Null keeps the
//   source's fill of every byte above the reserve.
// - resumed sessions honor the interrupted run's persisted reserve and fill limit and count recorded on-disk bytes
//   in progress and finished totals (FILLER-0225): FillerSession carries optional reserveBytes and limitBytes,
//   FillerStorage.writtenBytes measures recorded session files on disk, and resume() accounts for both.

/** A target must be validated as a writable directory on a mounted local volume by the adapter. */
data class FillerTarget(val location: String, val volumeId: String)

data class FillerSession(
    val id: String,
    val target: FillerTarget,
    val reserveBytes: Long? = null,
    val limitBytes: Long? = null,
)

data class FillerFile(val id: String)

/** A target with the names a person recognises it by. */
data class FillerPlace(
    val target: FillerTarget,
    val volumeName: String,
    val folderName: String,
    val isAppFolder: Boolean = false,
)

/** Turns a picked folder address into a target; null means it is not on a local mounted volume. */
interface FillerTargetResolver {
    suspend fun defaultLocation(): String? = null
    suspend fun grant(location: String): Boolean
    suspend fun place(location: String): FillerPlace?
}

/** Space left untouched so the system and other apps keep working while the volume is full. */
const val FILLER_RESERVE_BYTES = 1L shl 30

/** The engine refuses any smaller reserve before a session starts, so no caller can reach below it. */
const val FILLER_MIN_RESERVE_BYTES = 10L shl 20

/** Null free space means measurement failed and must never be treated as a full volume. */
interface FillerStorage {
    suspend fun validate(target: FillerTarget): Boolean
    suspend fun availableBytes(target: FillerTarget): Long?
    suspend fun create(session: FillerSession, index: Int): FillerFile
    suspend fun append(file: FillerFile, count: Int)

    /** Delete only verified session-owned files, including safely recoverable pending creates. */
    suspend fun cleanup(session: FillerSession): Boolean

    /**
     * Delete the file of a create the journal prepared but never recorded - a file the process abandoned empty when
     * it died between the two steps - and clear the mark, so a resumed run may create files again (S0049).
     */
    suspend fun discardPendingCreate(session: FillerSession): Boolean

    /** Bytes already written by [session]'s recorded files on storage; 0 when none are present or measurable (FILLER-0225). */
    suspend fun writtenBytes(session: FillerSession): Long = 0L
}

internal class UnreadableJournalException(cause: Throwable) : IOException("Unreadable fill journal", cause)

/** Implementations persist a pending creation before the storage adapter creates a file. */
interface FillerJournal {
    suspend fun pendingSessions(): List<FillerSession>
    suspend fun begin(target: FillerTarget): FillerSession
    suspend fun begin(target: FillerTarget, reserveBytes: Long?, limitBytes: Long?): FillerSession = begin(target)
    suspend fun prepareCreate(session: FillerSession, index: Int)
    suspend fun recordCreated(session: FillerSession, index: Int, file: FillerFile)
    suspend fun finish(session: FillerSession)

    /**
     * The file index a resumed run writes next: files are created in order, so it is the number the session
     * recorded, and a pending create was discarded before this is asked (S0049).
     */
    suspend fun resumeIndex(session: FillerSession): Int
}

sealed interface FillerResult {
    data object Busy : FillerResult
    data object InvalidTarget : FillerResult
    data object MeasurementUnavailable : FillerResult
    data object InsufficientSpace : FillerResult
    data object PendingCleanup : FillerResult
    data class Finished(val writtenBytes: Long, val cleanupComplete: Boolean) : FillerResult
    data class Failed(val cleanupComplete: Boolean) : FillerResult
}

/** Coordinates the write and cleanup protocol; storage and journal own all persistent state. */
class FillerEngine(
    private val storage: FillerStorage,
    private val journal: FillerJournal,
) {
    suspend fun run(
        target: FillerTarget,
        reserveBytes: Long,
        limitBytes: Long? = null,
        onProgress: (Long) -> Unit = {},
    ): FillerResult {
        if (!operationLock.tryLock()) return FillerResult.Busy
        try {
            return if (journal.pendingSessions().isNotEmpty()) {
                FillerResult.PendingCleanup
            } else if (reserveBytes < FILLER_MIN_RESERVE_BYTES || (limitBytes != null && limitBytes <= 0) ||
                !storage.validate(target)
            ) {
                FillerResult.InvalidTarget
            } else {
                val available = storage.availableBytes(target)
                when {
                    available == null -> FillerResult.MeasurementUnavailable
                    available <= reserveBytes -> FillerResult.InsufficientSpace
                    else -> continueSession(
                        journal.begin(target, reserveBytes, limitBytes),
                        reserveBytes,
                        FIRST_INDEX,
                        onProgress,
                        limitBytes,
                    )
                }
            }
        } catch (_: UnreadableJournalException) {
            return FillerResult.PendingCleanup
        } finally {
            operationLock.unlock()
        }
    }

    /**
     * Continues the write phase of a session that a closed app left unfinished (owner decision of 2026-11-16,
     * S0049; cap and prior-byte accounting in FILLER-0225), with the reserve of this call and the session's own
     * optional fill limit, then ends the session as a finished fill does: every file of the session, written before
     * or now, is deleted and the journal closes. Already-written bytes on storage count toward [session.limitBytes],
     * [onProgress], and [FillerResult.Finished.writtenBytes]; a volume already at the reserve or a session already
     * at its cap has only its ending left, which writes nothing.
     */
    suspend fun resume(
        session: FillerSession,
        reserveBytes: Long,
        onProgress: (Long) -> Unit = {},
    ): FillerResult {
        if (!operationLock.tryLock()) return FillerResult.Busy
        try {
            val stored = journal.pendingSessions().firstOrNull { it == session }
            return if (stored == null) {
                FillerResult.InvalidTarget
            } else if (reserveBytes < FILLER_MIN_RESERVE_BYTES ||
                (stored.limitBytes != null && stored.limitBytes <= 0) ||
                !storage.validate(stored.target)
            ) {
                FillerResult.InvalidTarget
            } else {
                val available = storage.availableBytes(stored.target)
                when {
                    available == null -> FillerResult.MeasurementUnavailable
                    !storage.discardPendingCreate(stored) -> FillerResult.Failed(false)
                    else -> {
                        val alreadyWritten = storage.writtenBytes(stored).coerceAtLeast(0L)
                        continueSession(
                            stored,
                            reserveBytes,
                            journal.resumeIndex(stored),
                            onProgress,
                            stored.limitBytes,
                            alreadyWritten,
                        )
                    }
                }
            }
        } catch (_: UnreadableJournalException) {
            return FillerResult.PendingCleanup
        } finally {
            operationLock.unlock()
        }
    }

    private suspend fun continueSession(
        session: FillerSession,
        reserveBytes: Long,
        startIndex: Int,
        onProgress: (Long) -> Unit,
        limitBytes: Long? = null,
        initialWritten: Long = 0L,
    ): FillerResult {
        var written = initialWritten
        var failed = false
        var cancelled: CancellationException? = null
        try {
            written = writeFiles(
                session,
                reserveBytes,
                startIndex,
                onProgress,
                limitBytes ?: Long.MAX_VALUE,
                initialWritten,
            )
        } catch (exception: CancellationException) {
            cancelled = exception
        } catch (_: Exception) {
            failed = true
        }
        val cleaned = cleanup(session)
        cancelled?.let { throw it }
        return if (failed) FillerResult.Failed(cleaned) else FillerResult.Finished(written, cleaned)
    }

    suspend fun pendingSessions(): List<FillerSession> = try {
        journal.pendingSessions()
    } catch (_: UnreadableJournalException) {
        emptyList()
    }

    /** Bytes already written by [session]'s recorded files on storage (FILLER-0225). */
    suspend fun writtenBytes(session: FillerSession): Long = storage.writtenBytes(session).coerceAtLeast(0L)

    suspend fun retryCleanup(session: FillerSession): Boolean {
        if (!operationLock.tryLock()) return false
        try {
            return if (session in pendingSessions()) cleanup(session) else false
        } finally {
            operationLock.unlock()
        }
    }

    private suspend fun cleanup(session: FillerSession): Boolean = withContext(NonCancellable) {
        try {
            if (storage.cleanup(session)) {
                journal.finish(session)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
    private suspend fun writeFiles(
        session: FillerSession,
        reserveBytes: Long,
        startIndex: Int,
        onProgress: (Long) -> Unit,
        limitBytes: Long,
        initialWritten: Long = 0L,
    ): Long {
        var total = initialWritten
        var index = startIndex
        while (true) {
            currentCoroutineContext().ensureActive()
            val available = storage.availableBytes(session.target)
                ?: error("Storage measurement unavailable")
            if (available <= reserveBytes || total >= limitBytes) return total
            journal.prepareCreate(session, index)
            val file = storage.create(session, index)
            journal.recordCreated(session, index, file)
            var fileBytes = 0L
            while (fileBytes < FILE_BYTES) {
                currentCoroutineContext().ensureActive()
                val current = storage.availableBytes(session.target)
                    ?: error("Storage measurement unavailable")
                val remaining = minOf(current - reserveBytes, limitBytes - total)
                if (remaining <= 0) return total
                val count = minOf(remaining, FILE_BYTES - fileBytes, BUFFER_BYTES.toLong()).toInt()
                storage.append(file, count)
                fileBytes += count
                total += count
                onProgress(total)
            }
            index++
        }
    }

    private companion object {
        val operationLock = Mutex()

        // Each chunk costs an open and a close of the output stream, a cross-process call for a card folder.
        const val BUFFER_BYTES = 8 * 1024 * 1024
        const val FILE_BYTES = 100L * 1024 * 1024
        const val FIRST_INDEX = 0
    }
}
