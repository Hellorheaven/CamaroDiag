package com.camarodiag.gen5.data.obd

/** Fresh headerless Mode 01 response evidence for a stationary, stopped
 * vehicle. No missing, conflicting, malformed or negative reply is zero. */
object ObdStationaryEvidence {
    /** Physical Mode 01 PID 00 reply must advertise both RPM and speed. */
    fun supportsStoppedRead(payload: ByteArray): Boolean =
        payload.size == 6 && payload[0] == 0x41.toByte() && payload[1] == 0.toByte() &&
            (payload[3].toInt() and 0x18) == 0x18

    /** Exact, reassembled physical payloads. Extra, negative or mismatched
     * replies cannot establish that the engine and vehicle are stopped. */
    fun provesStoppedPayload(pid: Int, payload: ByteArray): Boolean = when (pid) {
        0x0C -> payload.contentEquals(byteArrayOf(0x41, 0x0C, 0, 0))
        0x0D -> payload.contentEquals(byteArrayOf(0x41, 0x0D, 0))
        else -> false
    }

    fun provesZero(pid: Int, raw: String): Boolean {
        val size = when (pid) {
            0x0C -> 2
            0x0D -> 1
            else -> return false
        }
        val command = "01%02X".format(java.util.Locale.ROOT, pid)
        val lines = raw.replace('>', '\n').lineSequence()
            .map { it.trim().uppercase(java.util.Locale.ROOT) }
            .filter { it.isNotEmpty() && it != "SEARCHING..." &&
                it.filterNot(Char::isWhitespace) != command }.toList()
        val records = ObdNumberedIdentityFrames.parseAll(lines.joinToString("\n"))
            ?: return false
        return records.isNotEmpty() && records.all {
            it.size == size + 2 && it[0] == 0x41 && it[1] == pid &&
                it.drop(2).all { value -> value == 0 }
        }
    }
}
