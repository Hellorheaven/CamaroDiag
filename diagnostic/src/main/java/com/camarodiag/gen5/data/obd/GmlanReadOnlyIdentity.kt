package com.camarodiag.gen5.data.obd

import java.util.Locale

/**
 * Native GM 0x1A/0x5A ECU identity read over the existing selected UDS/ISO-TP
 * transport. No external GDS2 process, diagnostic session transition, security
 * access, ECU write, guessed CAN address or memory service.
 *
 * Callers own the transport, physical TX/RX selection, adapter restoration,
 * vehicle admission and cancellation epoch. Each identity pass independently
 * reads VIN and OSID; a stable result is documentary identity evidence only.
 */
object GmlanReadOnlyIdentity {
    data class Snapshot(val vin: String, val osid: Long, val osDid: Int) {
        val hardwareFamilyVerified: Boolean get() = false
        val gdsHistoryLayoutVerified: Boolean get() = false
        val programmingAuthorized: Boolean get() = false
    }

    private fun validVin(raw: ByteArray?): String {
        require(raw != null && raw.size == 17) { "GM ECU VIN is missing or malformed." }
        val text = raw.toString(Charsets.US_ASCII)
        require(text.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) { "GM ECU VIN has invalid characters." }
        return text
    }

    private fun osid(raw: ByteArray?): Long? {
        if (raw == null) return null
        require(raw.size == 4) { "GM ECU operating-system field has invalid length." }
        var result = 0L
        raw.forEach { result = (result shl 8) or (it.toLong() and 0xFFL) }
        return result.takeIf { it in 1L..0xFFFFFFFEL }
    }

    suspend fun readStable(
        client: UdsClient,
        expectedVin: String,
        requireCurrent: () -> Unit = {}
    ): Snapshot {
        val expected = expectedVin.trim().uppercase(Locale.ROOT)
        require(expected.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) {
            "A selected 17-character vehicle VIN is required."
        }
        suspend fun pass(): Snapshot {
            requireCurrent()
            val vin = validVin(client.readGmlanIdentityIdentifier(0x90))
            requireCurrent()
            require(vin == expected) { "GM ECU VIN differs from the selected vehicle." }
            for (did in listOf(0xC1, 0xC9)) {
                requireCurrent()
                val observed = osid(client.readGmlanIdentityIdentifier(did))
                requireCurrent()
                if (observed != null) return Snapshot(vin, observed, did)
            }
            error("GM ECU did not expose a usable read-only OS identifier.")
        }
        val first = pass()
        requireCurrent()
        val second = pass()
        requireCurrent()
        require(first == second) {
            "Two independent GM ECU identity passes disagree on VIN, OSID or DID."
        }
        return first
    }
}
