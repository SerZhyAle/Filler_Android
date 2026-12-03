package com.sza.filler.wear.core.logging

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/core/logging/WearLogBuffer.kt,
// S1802; FILLER-0089). Deliberate differences: package name only.

/**
 * Bounded in-memory ring buffer for watch diagnostic logs (`S1802`).
 *
 * Retains up to [MAX_BYTES] (48 KiB) of UTF-8 log lines so the entire snapshot fits well inside
 * the 100 KiB Wear Data Layer `MessageClient` per-message ceiling alongside report metadata.
 */
object WearLogBuffer {

    const val MAX_BYTES: Int = 48 * 1024

    private const val NEWLINE_BYTES = 1
    private const val CONTINUATION_MASK = 0xC0
    private const val CONTINUATION_MARKER = 0x80

    private val lines = ArrayDeque<String>()
    private var retainedBytes: Int = 0
    private val lock = Any()

    val sizeInBytes: Int
        get() = synchronized(lock) { retainedBytes }

    fun append(line: String) {
        val bounded = truncateToBytes(line, MAX_BYTES - NEWLINE_BYTES)
        val cost = bounded.toByteArray(Charsets.UTF_8).size + NEWLINE_BYTES
        synchronized(lock) {
            lines.addLast(bounded)
            retainedBytes += cost
            evictWhileOverCeiling()
        }
    }

    fun snapshot(): String = synchronized(lock) { lines.joinToString(separator = "\n") }

    fun clear() {
        synchronized(lock) {
            lines.clear()
            retainedBytes = 0
        }
    }

    private fun truncateToBytes(text: String, limit: Int): String {
        val encoded = text.toByteArray(Charsets.UTF_8)
        if (encoded.size <= limit) {
            return text
        }
        var cut = limit
        while (cut > 0 && (encoded[cut].toInt() and CONTINUATION_MASK) == CONTINUATION_MARKER) {
            cut--
        }
        return String(encoded.copyOf(cut), Charsets.UTF_8)
    }

    private fun evictWhileOverCeiling() {
        while (retainedBytes > MAX_BYTES && lines.isNotEmpty()) {
            val removed = lines.removeFirst()
            retainedBytes -= removed.toByteArray(Charsets.UTF_8).size + NEWLINE_BYTES
        }
        if (retainedBytes < 0) {
            retainedBytes = 0
        }
    }
}
