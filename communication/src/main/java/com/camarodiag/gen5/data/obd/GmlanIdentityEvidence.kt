package com.camarodiag.gen5.data.obd

/**
 * Immutable route metadata captured from the same physical adapter session as a GMLAN identity read.
 * This is transport provenance only; it is not an ECU fingerprint or a programming capability.
 */
data class GmlanIdentityRouteMetadata(
    val transportKind: String,
    val adapterKind: String,
    val adapterHardwareId: String?,
    val transportSessionEpoch: Long,
    val protocolNumber: Int,
    val requestCanId: Int,
    val responseCanId: Int,
    val extendedCanId: Boolean
) {
    init {
        require(transportKind in setOf("BLUETOOTH", "BLE", "WIFI", "USB", "J2534_BRIDGE"))
        require(adapterKind in setOf("STN", "ELM_COMPATIBLE", "J2534_BRIDGE"))
        require(adapterHardwareId == null || adapterHardwareId.isNotBlank())
        require(transportSessionEpoch >= 0L)
        require(protocolNumber in 1..255)
        val maxCanId = if (extendedCanId) 0x1FFFFFFF else 0x7FF
        require(requestCanId in 0..maxCanId && responseCanId in 0..maxCanId)
        require(requestCanId != responseCanId)
        require((transportKind == "J2534_BRIDGE") == (adapterKind == "J2534_BRIDGE"))
    }
}

/**
 * Separate physical GM identity observation. An OSID is not a CAL ID, a
 * service part number, or authorization to write an ECU.
 */
@ConsistentCopyVisibility
data class GmlanIdentityEvidence private constructor(
    val vin: String,
    val operatingSystemId: Long,
    val osDid: Int,
    val responseCanId: String
) {
    val flashQualified: Boolean get() = false

    companion object {
        internal fun validate(
            vin: String, osId: Long, osDid: Int, responseId: String,
            expectedResponseId: String, physicalRead: Boolean,
            readOnly: Boolean, flashQualified: Boolean
        ): GmlanIdentityEvidence {
            require(physicalRead && readOnly && !flashQualified) {
                "GMLAN response is not a physical read-only observation."
            }
            require(vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) {
                "Malformed ECU VIN."
            }
            require(osId in 1L..0xFFFFFFFEL && osDid in setOf(0xC1, 0xC9)) {
                "Invalid GM operating-system identifier."
            }
            require(responseId.matches(Regex("[0-9A-F]{3}|[0-9A-F]{8}")) &&
                responseId == expectedResponseId &&
                responseId.toLong(16) <= if (responseId.length == 3) 0x7FFL else 0x1FFFFFFFL
            ) { "GM identity came from a different or invalid physical CAN address." }
            return GmlanIdentityEvidence(vin, osId, osDid, responseId)
        }
    }
}
