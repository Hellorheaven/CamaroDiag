package com.camarodiag.gen5.data.obd

/**
 * Bounded character tail shared by monitor transport and its UI preview.
 * A ring avoids moving the entire retained text on every incoming chunk
 * once a long capture reaches capacity. No record alignment is implied.
 * The caller serializes access; the complete raw archive is independent.
 */
class CanCaptureTextBuffer(private val maxChars: Int = 131_072) {
    init {
        require(maxChars > 0) { "CAN capture buffer capacity must be positive." }
    }

    private val chars = CharArray(maxChars)
    private var start = 0
    private var size = 0

    fun append(chunk: String) {
        if (chunk.isEmpty()) return
        if (chunk.length >= maxChars) {
            chunk.toCharArray(chars, 0, chunk.length - maxChars, chunk.length)
            start = 0
            size = maxChars
            return
        }

        // Calculate without adding two potentially large Int values.
        val free = maxChars - size
        val overflow = (chunk.length - free).coerceAtLeast(0)
        val end = ((start.toLong() + size) % maxChars).toInt()
        val first = minOf(chunk.length, maxChars - end)
        chunk.toCharArray(chars, end, 0, first)
        if (first < chunk.length)
            chunk.toCharArray(chars, 0, first, chunk.length)
        if (overflow > 0)
            start = ((start.toLong() + overflow) % maxChars).toInt()
        size = if (overflow > 0) maxChars else size + chunk.length
    }

    fun snapshot(): String {
        if (size == 0) return ""
        val first = minOf(size, maxChars - start)
        return if (first == size) String(chars, start, first)
        else String(chars, start, first) + String(chars, 0, size - first)
    }

    fun isEmpty(): Boolean = size == 0

    fun clear() {
        start = 0
        size = 0
    }
}
