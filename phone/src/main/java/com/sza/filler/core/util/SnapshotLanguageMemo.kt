package com.sza.filler.core.util

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Ported from FastMediaSorter (core/util/SnapshotLanguageMemo.kt, S4512, S5486; FILLER-0119).

/**
 * Single-slot memo behind [LocaleHelper.getLanguageForSnapshot]. One answer serves later callers
 * only while all three keys still match: the same [snapshot] object (compared by identity),
 * the same language revision, and a read younger than [ttlMs].
 *
 * Uses a coroutine [Mutex] so waiting callers suspend instead of blocking a pool thread (S5486).
 */
internal class SnapshotLanguageMemo(
    private val ttlMs: Long,
    private val clock: () -> Long,
) {
    private val mutex = Mutex()
    private var memoSnapshot: Any? = null
    private var memoRevision = 0
    private var memoReadAtMs = 0L
    private var memoLanguage: String? = null

    suspend fun getOrRead(snapshot: Any, revision: Int, read: () -> String): String = mutex.withLock {
        val now = clock()
        memoizedOrNull(snapshot, revision, now) ?: read().also { language ->
            memoSnapshot = snapshot
            memoRevision = revision
            memoReadAtMs = now
            memoLanguage = language
        }
    }

    /** The caller holds [mutex]. */
    private fun memoizedOrNull(snapshot: Any, revision: Int, now: Long): String? = memoLanguage.takeIf {
        memoSnapshot === snapshot && memoRevision == revision && now - memoReadAtMs < ttlMs
    }
}
