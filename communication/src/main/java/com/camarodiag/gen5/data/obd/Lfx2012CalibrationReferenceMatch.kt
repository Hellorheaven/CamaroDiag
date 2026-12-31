package com.camarodiag.gen5.data.obd

/**
 * Documentary comparison against the two coherent calibration sets in
 * CamaroDiag-Knowledge gen5-e39-verified-segments-3-os.json (OS 12648907).
 * It compares independent Mode 09 inventories, never pairs CALID/CVN by index.
 * A match is not a hardware identification, a module-transfer definition,
 * proof of unmodified firmware, FlexFuel state, or ECU write permission.
 */
object Lfx2012CalibrationReferenceMatch {
    const val REFERENCE_OS = 12648907L

    enum class Finding {
        IDENTITY_UNAVAILABLE_OR_DIFFERENT,
        OTHER_OS,
        INCOMPLETE_OR_UNSUPPORTED_INVENTORY,
        UNKNOWN_CALIBRATION_SET,
        KNOWN_CAL_IDS_DIFFERENT_CVN_INVENTORY,
        KNOWN_CAL_AND_CVN_INVENTORIES
    }

    enum class Variant { A, B }

    data class Result(val finding: Finding, val variant: Variant? = null,
        val engineCalId: String? = null, val engineDiagCalId: String? = null) {
        val hardwareVerified get() = false
        val flexFuelStateVerified get() = false
        val ecuWriteAuthorized get() = false
    }

    private data class Reference(val variant: Variant, val ids: List<String>,
        val cvns: List<Int>, val engine: String, val engineDiag: String)

    // Source is the verified offline segment index, not an SPS module map.
    private val references = listOf(
        Reference(Variant.A,
            listOf("12639121", "12649183", "12639126", "12649180", "12650587"),
            listOf(43842, 8051, 51791, 24872, 4728), "12650587", "12649180"),
        Reference(Variant.B,
            listOf("12639121", "12649183", "12645286", "12655337", "12650588"),
            listOf(43842, 8051, 8259, 14511, 32453), "12650588", "12655337")
    )

    fun compare(fingerprint: Lfx2012IdentityComparison.Capture?,
        os: Lfx2012IdentityComparison.OperatingSystemCapture?): Result {
        if (fingerprint == null || os == null ||
            fingerprint.vin != os.identity.vin ||
            fingerprint.responder != os.identity.responseCanId ||
            fingerprint.capturedAtUtcMillis <= 0L || os.capturedAtUtcMillis <= 0L)
            return Result(Finding.IDENTITY_UNAVAILABLE_OR_DIFFERENT)
        return compareInventories(os.identity.operatingSystemId,
            fingerprint.calibrationIds, fingerprint.cvns)
    }

    // Only the two exact documented inventory forms are accepted. Some tools
    // include the OS in the inventory; others may report five CAL IDs only.
    // Do not truncate wider CVNs or assume a missing value is zero.
    internal fun compareInventories(osId: Long, ids: List<String>, cvns: List<String>): Result {
        if (osId != REFERENCE_OS) return Result(Finding.OTHER_OS)
        if (ids.size !in 5..6 || ids.size != cvns.size ||
            ids.any { !it.matches(Regex("[0-9]{8}")) } ||
            cvns.any { !it.matches(Regex("[0-9A-F]{8}")) })
            return Result(Finding.INCOMPLETE_OR_UNSUPPORTED_INVENTORY)

        val includeOs = ids.size == 6
        if (includeOs != ids.contains(REFERENCE_OS.toString()))
            return Result(Finding.INCOMPLETE_OR_UNSUPPORTED_INVENTORY)
        val matching = references.singleOrNull { reference ->
            val expected = reference.ids + if (includeOs) listOf(REFERENCE_OS.toString()) else emptyList()
            ids.sorted() == expected.sorted()
        } ?: return Result(Finding.UNKNOWN_CALIBRATION_SET)

        val expectedCvns = matching.cvns + if (includeOs) listOf(32270) else emptyList()
        val actualCvns = cvns.map { it.toLong(16) }.sorted()
        val same = actualCvns == expectedCvns.map { it.toLong() }.sorted()
        return Result(
            if (same) Finding.KNOWN_CAL_AND_CVN_INVENTORIES
            else Finding.KNOWN_CAL_IDS_DIFFERENT_CVN_INVENTORY,
            matching.variant, matching.engine, matching.engineDiag)
    }
}
