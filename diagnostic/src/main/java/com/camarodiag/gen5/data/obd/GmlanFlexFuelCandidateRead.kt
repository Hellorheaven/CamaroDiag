package com.camarodiag.gen5.data.obd

/**
 * Explicit, bounded physical qualification of TWO documentary VAT read
 * candidates. A positive 0x62 echo establishes only support for that request
 * on the observed endpoint; it does not identify a calibration field, prove
 * the label, or authorize a write. No automatic sweep or fallback service.
 */
object GmlanFlexFuelCandidateRead {
    const val REFERENCE_OS = 12648907L
    val readDids: Set<Int> get() = setOf(0x20A3, 0x4D04)
    // The fingerprinted reference BIN has a single-byte 20A3 handler.
    // 4D04 is absent from that static table. Preserve its explicit VAT
    // observation separately, without assigning a source width or unit.
    private const val TABLE_DID = 0x20A3
    enum class Status { POSITIVE, NEGATIVE, MALFORMED, PENDING }
    data class Observation(val did: Int, val status: Status,
        val bytesHex: String? = null, val negativeCode: Int? = null)
    data class Report(val vin: String, val osid: Long, val observations: List<Observation>,
        val finalIdentityMatched: Boolean, val stoppedOnUnresolvedResponse: Boolean) {
        val parameterSemanticsVerified get() = false
        val permitsWriting get() = false
    }

    /**
     * File-based hypothesis for the reference image only. The handler
     * compresses a runtime halfword to min(255, floor(raw * 256 / 2040)).
     * Invert to the entire interval, including saturation. Never present
     * it as the default-frequency setting or as a physical measurement.
     */
    fun referenceSourceRange(report: Report): IntRange? {
        if (report.osid != REFERENCE_OS || !report.finalIdentityMatched ||
            report.stoppedOnUnresolvedResponse) return null
        val row = report.observations.singleOrNull { it.did == TABLE_DID } ?: return null
        if (row.status != Status.POSITIVE || row.negativeCode != null) return null
        val hex = row.bytesHex?.takeIf { it.matches(Regex("[0-9A-Fa-f]{2}")) } ?: return null
        val code = hex.toInt(16)
        fun first(n: Int) = (n * 2040 + 255) / 256
        return first(code)..(if (code == 255) 65535 else first(code + 1) - 1)
    }

    private fun classify(did: Int, reply: ByteArray): Observation {
        val sid=reply.firstOrNull()?.toInt()?.and(255)
        if (sid==0x7F && reply.size==3 && reply[1]==0x22.toByte()) {
            val nrc=reply[2].toInt() and 255
            if (nrc==0x78) return Observation(did,Status.PENDING,negativeCode=nrc)
            if (nrc!=0) return Observation(did,Status.NEGATIVE,negativeCode=nrc)
        }
        if (sid==0x62 && reply.size in 4..67 && (did != TABLE_DID || reply.size == 4) &&
            (reply[1].toInt() and 255)==did ushr 8 && (reply[2].toInt() and 255)==(did and 255)) {
            return Observation(did,Status.POSITIVE,
                reply.copyOfRange(3,reply.size).joinToString("") { "%02X".format(java.util.Locale.ROOT,it.toInt() and 255) })
        }
        return Observation(did,Status.MALFORMED)
    }

    suspend fun acquire(client:UdsClient, expectedVin:String, requireCurrent:()->Unit):Report {
        val before=GmlanReadOnlyIdentity.readStable(client,expectedVin,requireCurrent)
        require(before.osid==REFERENCE_OS) { "This candidate read is scoped to OS 12648907." }
        val observations=ArrayList<Observation>(2)
        for(did in readDids.sorted()) {
            requireCurrent()
            val reply=client.observeDataByIdentifier(did,5_000)
            requireCurrent()
            val result=try { classify(did,reply) } finally { reply.fill(0) }
            observations.add(result)
            // Do not start another exchange while a pending/invalid PDU
            // could still belong to the preceding request.
            if(result.status==Status.PENDING || result.status==Status.MALFORMED)
                return Report(before.vin,before.osid,observations.toList(),false,true)
        }
        val after=GmlanReadOnlyIdentity.readStable(client,expectedVin,requireCurrent)
        requireCurrent()
        require(after==before) { "ECU identity changed during candidate reads." }
        return Report(before.vin,before.osid,observations.toList(),true,false)
    }
}
