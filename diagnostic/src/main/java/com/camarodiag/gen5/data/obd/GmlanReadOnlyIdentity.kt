package com.camarodiag.gen5.data.obd

import java.util.Locale

/**
 * Read-only GM VIN observation for the LFX FlexFuel path.
 *
 * The old implementation treated 0x1A C1 as a generic OSID and fell back to
 * 0x1A C9. Those identifiers are module-slot-specific in GM Global A
 * documentation; that documentation alone does not establish which slot is
 * the ECM operating-system identifier for Camaro E39/E39A. Until an exact
 * E39/E39A OEM module-to-DID definition is available, this reader deliberately
 * does not request C1/C9 and never returns an OSID.
 *
 * Callers own the transport, physical TX/RX selection, adapter restoration,
 * vehicle admission and cancellation epoch. A stable VIN is not ECU software
 * identity and cannot qualify an OS-specific FlexFuel acquisition.
 */
object GmlanReadOnlyIdentity {
    data class Snapshot(
        val vin: String,
        /** Null until an E39/E39A-specific OEM definition establishes the OS DID. */
        val osid: Long? = null,
        /** Null until the exact OEM OS DID is established. */
        val osDid: Int? = null
    ) {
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
            return Snapshot(vin = vin)
        }
        val first = pass()
        requireCurrent()
        val second = pass()
        requireCurrent()
        require(first == second) {
            "Two independent GM ECU VIN observations disagree."
        }
        return first
    }
}
