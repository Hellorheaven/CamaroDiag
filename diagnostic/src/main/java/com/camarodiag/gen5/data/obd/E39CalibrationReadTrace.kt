package com.camarodiag.gen5.data.obd

/**
 * Reference matching against E39 12648907's GM service 23 handler.
 * Legacy envelope: SID, four address bytes, two length bytes; the 63
 * response echoes all four address bytes, then the requested data.
 * This is not ISO 14229 ALFI, a DID, proof of ECU memory mapping, or
 * permission to transmit. Only the seven experimental file windows match.
 */
object E39CalibrationReadTrace {
    data class Field(val editorNumber: Int, val address: Int, val width: Int)
    data class Observation(val field: Field, val unsignedRaw: Long) {
        val vehicleApplicabilityVerified get() = false
        val permitsTransmission get() = false
        val permitsWriting get() = false
    }

    private val fields = listOf(
        Field(201, 0x48328, 1), Field(20220, 0x48329, 1),
        Field(330, 0x29B3E, 1), Field(3145, 0x4831E, 2),
        Field(3146, 0x4831C, 2), Field(3147, 0x48310, 4),
        Field(3148, 0x48314, 4)
    )
    // The acquisition path may select these seven immutable descriptors only.
    // Keep the address/width list shared with the passive trace comparator.
    internal fun referenceFields(): List<Field> = fields.toList()
    internal fun requestPayload(field: Field): ByteArray {
        require(field in fields)
        return byteArrayOf(0x23, (field.address ushr 24).toByte(),
            (field.address ushr 16).toByte(), (field.address ushr 8).toByte(),
            field.address.toByte(), 0, field.width.toByte())
    }
    fun matchesRequest(payload: ByteArray): Boolean =
        request(payload.map { it.toInt() and 255 }) != null

    private fun valid(bytes: List<Int>) = bytes.all { it in 0..255 }
    private fun address(bytes: List<Int>) = bytes.subList(1,5).fold(0L) { v,b -> (v shl 8) or b.toLong() }

    internal fun request(p: List<Int>): Field? {
        if (p.size != 7 || p[0] != 0x23 || !valid(p)) return null
        val width = (p[5] shl 8) or p[6]
        return fields.singleOrNull { it.address.toLong() == address(p) && it.width == width }
    }

    internal fun responseField(p: List<Int>): Field? {
        if (p.size !in 6..9 || p[0] != 0x63 || !valid(p)) return null
        return fields.singleOrNull { it.address.toLong() == address(p) && it.width == p.size-5 }
    }

    internal fun compare(q: List<Int>, r: List<Int>): Observation? {
        val field = request(q) ?: return null
        if (responseField(r) != field || q.subList(1,5) != r.subList(1,5)) return null
        val raw = r.drop(5).fold(0L) { v,b -> (v shl 8) or b.toLong() }
        return Observation(field,raw)
    }
}
