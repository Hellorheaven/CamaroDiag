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
        return decodeResponse(reply)
    }

    /** Classify an unpaired response by shape only. No request is inferred. */
    private fun decodeResponse(reply: List<Int>): Candidate? {
        if (reply.size < 2 || reply[0] != 0x5A || reply.any { it !in 0..255 }) return null
        return when (reply[1]) {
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
                Candidate(reply[1], osId = value)
            }
            else -> null
        }
    }
    data class InventoryRow(
        val endpoint: GmlanTraceReview.Endpoint,
        val identifier: Int,
        val observations: Int,
        val conflicting: Boolean,
        /** Null when the same endpoint and identifier have conflicting values. */
        val candidate: Candidate?
    )

    /** Compare only received shapes on explicitly identified capture buses.
     * Raw VINs remain in the original trace and are never returned here.
     * Different identifiers are not assumed to describe the same property. */
    fun inventory(messages: List<UdsTraceMessage>): List<InventoryRow> {
        data class Key(val endpoint: GmlanTraceReview.Endpoint, val id: Int)
        data class Samples(val first: List<Int>, var count: Int = 0, var conflicting: Boolean = false)
        val groups = linkedMapOf<Key, Samples>()
        for (message in messages) {
            if (message.direction != CanTraceDirection.RX || message.busChannel.isNullOrBlank() ||
                message.extendedId == null) continue
            val maxId = if (message.extendedId == true) 0x1FFFFFFF else 0x7FF
            if (message.canId !in 1..maxId) continue
            val payload = message.payload
            val candidate = decodeResponse(payload) ?: continue
            val key = Key(GmlanTraceReview.Endpoint(message.busChannel, message.canId, message.extendedId),
                candidate.identifier)
            val samples = groups.getOrPut(key) { Samples(payload) }
            samples.count++
            if (payload != samples.first) samples.conflicting = true
        }
        return groups.map { (key, samples) ->
            InventoryRow(key.endpoint, key.id, samples.count, samples.conflicting,
                if (!samples.conflicting) decodeResponse(samples.first) else null)
        }
    }

}
