package com.camarodiag.gen5.data.obd

/**
 * Passive decoding of selected GMLAN identification responses. A matching
 * envelope is a candidate only, never proof of ECU identity or write access.
 */
object GmlanIdentityTrace {
    data class Candidate(val identifier: Int, val maskedVin: String? = null, val osId: Long? = null)

    fun decode(request: List<Int>, reply: List<Int>): Candidate? {
        if (request.size != 2 || request[0] != 0x1A ||
            reply.size < 2 || reply[0] != 0x5A || reply[1] != request[1] ||
            reply.any { it !in 0..255 }) return null
        return when (request[1]) {
            0x90 -> {
                if (reply.size != 19) return null
                val vin = reply.drop(2).map(Int::toChar).joinToString("")
                if (!vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) return null
                Candidate(0x90, maskedVin = "*************" + vin.takeLast(4))
            }
            0xC1, 0xC9 -> {
                if (reply.size != 6) return null
                val value = reply.drop(2).fold(0L) { acc, byte -> (acc shl 8) or byte.toLong() }
                if (value !in 1L..0xFFFFFFFEL) return null
                Candidate(request[1], osId = value)
            }
            else -> null
        }
    }
}
