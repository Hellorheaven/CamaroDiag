package com.camarodiag.gen5.data.obd

/**
 * Read-only gate for the generic J2534 UDS transport. State-changing and
 * ambiguous services must use the dedicated operator-consent bridge methods.
 */
object J2534ReadOnlyUdsPolicy {
    fun allowsExchange(payload: ByteArray): Boolean {
        if (payload.isEmpty()) return false
        val sid = payload[0].toInt() and 0xFF
        return when (sid) {
            0x10 -> payload.size == 2 && (payload[1].toInt() and 0x7F) in 1..0x7F
            0x1A -> isGmlanIdentityRead(payload)
            0x22 -> payload.size == 3
            0x19 -> payload.size >= 2 && (payload[1].toInt() and 0x7F) in 1..0x7F
            0x23 -> validReadMemoryShape(payload)
            0x3E -> payload.size == 2 && (payload[1].toInt() and 0x7F) == 0
            else -> false
        }
    }

    fun allowsSendOnly(payload: ByteArray): Boolean =
        payload.contentEquals(byteArrayOf(0x3E, 0x80.toByte()))

    private fun validReadMemoryShape(payload: ByteArray): Boolean {
        if (payload.size < 5 || (payload[0].toInt() and 0xFF) != 0x23) return false
        val format = payload[1].toInt() and 0xFF
        val sizeLength = format ushr 4
        val addressLength = format and 0x0F
        return addressLength in 1..4 && sizeLength in 1..4 &&
            payload.size == 2 + addressLength + sizeLength
    }
}
