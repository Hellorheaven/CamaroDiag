package com.camarodiag.gen5.data.obd

import java.util.Locale

/**
 * ISO 15765-4 payloads are already assembled by J2534. Do not pass them
 * through an ELM line parser: CAN DTC responses contain a count byte.
 * The caller supplies a physical channel and must correlate its CAN ID.
 */
internal object J2534StandardObd {
    fun supportsChannel(request: Int, response: Int, protocol: Int): Boolean {
        if (protocol in setOf(33, 35)) return request in 0x7E0..0x7E7 && response == request + 8
        if (protocol !in setOf(34, 36) || (request and 0xFF00.inv()) != 0x18DA00F1) return false
        val address = (request shr 8) and 0xFF
        return address !in setOf(0xF1, 0xFE, 0xFF) && response == (0x18DAF100 or address)
    }

    fun supportsPrimaryChannel(request: Int, response: Int, protocol: Int): Boolean =
        (protocol in setOf(33, 35) && request == 0x7E0 && response == 0x7E8) ||
            (protocol in setOf(34, 36) && request == 0x18DA10F1 && response == 0x18DAF110)

    /** Bind Mode 09 records to the negotiated physical channel. Reject
     * malformed metadata rather than importing a different ECU fingerprint. */
    fun validateIdentity(
        vin: String?, calibrationIds: List<String>,
        calibrationVerificationNumbers: List<String>, ecuNames: List<String>,
        responseCanId: String, expectedResponseCanId: String
    ): ObdEcuIdentification {
        // A syntactically valid CAN ID is not necessarily a J1979
        // physical response address. Apply the same scope as supportsChannel.
        val responder = responseCanId.takeIf { it.matches(Regex("[0-9A-F]{3}|[0-9A-F]{8}")) }
            ?.toIntOrNull(16)
        val physical = responder != null && if(responseCanId.length==3) {
            supportsChannel(responder-8,responder,33)
        } else {
            supportsChannel(0x18DA00F1 or ((responder and 255) shl 8),responder,34)
        }
        require(responseCanId == expectedResponseCanId && physical) {
            "Mode 09 identity responder differs from the selected physical CAN channel."
        }
        require(vin == null || vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) {
            "Malformed Mode 09 VIN."
        }
        fun printable(value: String, width: Int) =
            value.length in 1..width && value.all { it in ' '..'~' } && value.isNotBlank()
        require(calibrationIds.size<=255 && calibrationVerificationNumbers.size<=255 &&
            ecuNames.size<=1 &&
            calibrationIds.all { printable(it,16) } &&
            ecuNames.all { printable(it,20) } &&
            calibrationVerificationNumbers.all { it.matches(Regex("[0-9A-F]{8}")) }
        ) { "Malformed physical Mode 09 record." }
        require(vin != null || calibrationIds.isNotEmpty() ||
            calibrationVerificationNumbers.isNotEmpty() || ecuNames.isNotEmpty()) {
            "No physical identity records."
        }
        return ObdEcuIdentification(vin = vin, calibrationIds = calibrationIds.toList(),
            calibrationVerificationNumbers = calibrationVerificationNumbers.toList(),
            ecuNames = ecuNames.toList(), respondingEcuAddresses = listOf(responseCanId))
    }

    private fun ByteArray.u(index: Int): Int = this[index].toInt() and 0xFF

    /** Mode 09 PID 02 on a physical ISO-TP channel has a single VIN record. */
    fun vinData(reply: ByteArray): String? {
        if (isExplicitlyUnsupported(9, reply)) return null
        if (reply.size != 20 || reply.u(0) != 0x49 || reply.u(1) != 2 || reply.u(2) != 1)
            return null
        return reply.copyOfRange(3, 20).toString(Charsets.US_ASCII)
            .takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }
    }

    fun stableOdometerVin(before: String?, after: String?): String? {
        check(before == null || after == null || before == after) {
            "Vehicle VIN changed during odometer read."
        }
        return before?.takeIf { it == after }
    }

    fun pidData(pid: Int, reply: ByteArray): ByteArray {
        require(pid in 0..255)
        require(reply.size >= 3 && reply.u(0) == 0x41 && reply.u(1) == pid) {
            "Invalid or negative Mode 01 response."
        }
        // Use the diagnostic catalogue for every transport. In particular,
        // A+B fuel-trim responses and long multi-signal payloads must be
        // admitted by the same rules as ELM/STN, not a stale local table.
        require(SafeObdRequestPolicy.acceptsMode01DataWidth(pid,reply.size-2)) {
            "Invalid Mode 01 data length for PID 0x" + "%02X".format(Locale.ROOT,pid)
        }
        return reply.copyOfRange(2, reply.size)
    }

    /** The caller's account, vehicle and transport scope must still be valid
     * before each request and before accepting its response. */
    suspend fun discoverSupportedPids(requireCurrent: () -> Unit,
        exchange: suspend (Int) -> ByteArray): Set<Int> {
        val supported = linkedSetOf<Int>()
        for (base in 0..0xE0 step 32) {
            requireCurrent()
            val response = exchange(base)
            requireCurrent()
            val (pids, next) = supportPage(base, response)
            supported.addAll(pids)
            if (!next) break
        }
        requireCurrent()
        return supported.toSet()
    }

    data class OdometerSupport(val supported:Set<Int>,val firstUnresolvedPid:Int?){
        val inventoryComplete get()=firstUnresolvedPid==null
    }

    /** Keep earlier, validated support pages when a later continuation is
     * rejected or malformed. Never infer support from the failed page.
     * Transport failures and scope changes are deliberately not caught. */
    suspend fun discoverOdometerSupport(requireCurrent:()->Unit,
        exchange:suspend(Int)->ByteArray):OdometerSupport =
        discoverPartialSupport(0xE0,requireCurrent,exchange)

    /** Stop at the last page relevant to the requested survey. A deliberately
     * unvisited continuation remains unresolved, not evidence of absence. */
    suspend fun discoverPartialSupport(lastPage:Int,requireCurrent:()->Unit,
        exchange:suspend(Int)->ByteArray):OdometerSupport{
        require(lastPage in 0..0xE0 && lastPage%32==0)
        val supported=linkedSetOf<Int>()
        for(base in 0..lastPage step 32){
            requireCurrent()
            val response=exchange(base)
            requireCurrent()
            val page=try{supportPage(base,response)}catch(_:IllegalArgumentException){
                return OdometerSupport(supported.toSet(),base)
            }
            supported.addAll(page.first)
            if(!page.second)return OdometerSupport(supported.toSet(),null)
            if(base==lastPage)return OdometerSupport(supported.toSet(),base+32)
        }
        error("PID continuation outside one-byte range")
    }

    /**
     * Preserve an exact terminal ECU refusal as raw odometer evidence.
     * A pending or malformed acknowledgement is not a completed observation.
     * This does not relax validation for ordinary telemetry.
     */
    fun validateOdometerPidEvidence(pid: Int, reply: ByteArray) {
        require(pid == 0xA6 || pid == 0xD3) { "Not an odometer observation PID." }
        if (reply.size == 3 && reply.u(0) == 0x7F && reply.u(1) == 0x01 &&
            reply.u(2) !in setOf(0, 0x78)) return
        pidData(pid, reply)
    }

    /** Bit 31 announces another support bitmap, not a sensor PID. */
    fun supportPage(base: Int, reply: ByteArray): Pair<Set<Int>, Boolean> {
        require(base in 0..0xE0 && base % 32 == 0)
        val bitmap = pidData(base, reply)
        require(bitmap.size == 4) { "Mode 01 support bitmap must be exactly four bytes." }
        val pids = (0 until 31).filter { index ->
            bitmap.u(index / 8) and (1 shl (7 - index % 8)) != 0
        }.map { base + it + 1 }.toSet()
        val continuation = bitmap.u(3) and 1 != 0
        require(base < 0xE0 || !continuation) { "PID support continuation exceeds the one-byte PID space." }
        return pids to continuation
    }

    fun dtcs(mode: Int, reply: ByteArray): List<ObdDtc> {
        val status = when (mode) {
            3 -> "confirmed"
            7 -> "pending"
            10 -> "permanent"
            else -> throw IllegalArgumentException("Unsupported DTC read mode.")
        }
        require(reply.size >= 2 && reply.u(0) == mode + 0x40) {
            "Invalid or negative CAN DTC response."
        }
        val count = reply.u(1)
        require(reply.size == 2 + count * 2) { "CAN DTC count does not match payload length." }
        return List(count) { index ->
            val hi = reply.u(2 + 2 * index)
            val lo = reply.u(3 + 2 * index)
            require(hi != 0 || lo != 0) { "Zero DTC inside a declared CAN DTC record." }
            val code = "%c%d%X%02X".format(Locale.ROOT, "PCBU"[hi shr 6], (hi shr 4) and 3, hi and 15, lo)
            ObdDtc(code, status)
        }
    }

    /** Optional modes may explicitly be unsupported; never treat malformed or
     * other negative responses as successful empty records. */
    fun optionalDtcs(mode: Int, reply: ByteArray): List<ObdDtc>? =
        if (mode in setOf(7,10) && isExplicitlyUnsupported(mode,reply)) null
        else dtcs(mode,reply)

    /** Inventory all three modes independently. Explicit refusal is unavailable,
     * while malformed replies and other NRCs remain errors. */
    fun evidenceDtcs(mode: Int, reply: ByteArray): List<ObdDtc>? {
        require(mode in setOf(3, 7, 10))
        return if (isExplicitlyUnsupported(mode, reply)) null else dtcs(mode, reply)
    }

    fun isExplicitlyUnsupported(mode: Int, reply: ByteArray): Boolean =
        reply.size == 3 && reply.u(0) == 0x7F && reply.u(1) == mode &&
            reply.u(2) in setOf(0x11, 0x12, 0x31)
}
