package com.sza.filler.ui.filler

// New in this app (FILLER-0114). The rolling-window write speed the watch screen already shows (WatchFillerController,
// FILLER-0088), written again here because that class is private to the watch module and the two surfaces own their
// own state; the window and the minimum span are the same numbers, so both screens settle after the same time.

/**
 * Bytes per second over the last [windowMillis] of a run. It answers null until [MIN_SPAN_MILLIS] of samples exist
 * (the "calculating" moment) and while nothing was written in the window.
 */
class WriteSpeedWindow(private val windowMillis: Long = WINDOW_MILLIS) {
    private class Sample(val writtenBytes: Long, val atMillis: Long)

    private val samples = ArrayDeque<Sample>()

    fun reset() {
        samples.clear()
    }

    fun record(writtenBytes: Long, nowMillis: Long) {
        samples.addLast(Sample(writtenBytes, nowMillis))
        while (samples.size > 2 && nowMillis - samples[1].atMillis >= windowMillis) {
            samples.removeFirst()
        }
    }

    fun bytesPerSecond(): Long? {
        val first = samples.firstOrNull() ?: return null
        val last = samples.last()
        val span = last.atMillis - first.atMillis
        val bytes = last.writtenBytes - first.writtenBytes
        return if (span < MIN_SPAN_MILLIS || bytes <= 0L) null else bytes * MILLIS_PER_SECOND / span
    }

    companion object {
        const val WINDOW_MILLIS = 15_000L
        const val MIN_SPAN_MILLIS = 1_000L
        private const val MILLIS_PER_SECOND = 1_000L
    }
}
