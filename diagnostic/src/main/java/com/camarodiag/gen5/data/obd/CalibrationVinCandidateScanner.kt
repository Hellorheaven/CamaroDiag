package com.camarodiag.gen5.data.obd

/**
 * Read-only scan for *candidate* contiguous uppercase ASCII VINs in a locally
 * selected binary image. A valid ISO 3779 check digit reduces false positives
 * but proves neither that the VIN belongs to an installed ECU nor that its
 * bytes form a writable field. Never send these values to public Knowledge.
 */
object CalibrationVinCandidateScanner {
    const val MAX_FILE_BYTES = 16 * 1024 * 1024
    const val MAX_CANDIDATES = 64
    const val VIN_LENGTH = 17
    private val weights = intArrayOf(8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2)

    data class Candidate(val sourceFileOffset: Int, val vin: String) {
        val installedEcuVerified: Boolean get() = false
        val writeOffsetVerified: Boolean get() = false
    }

    data class Report(val candidates: List<Candidate>, val truncated: Boolean) {
        val binaryEncodingVerified: Boolean get() = false
        val permitsEcuWrite: Boolean get() = false
        val allPossibleVinEncodingsScanned: Boolean get() = false
    }

    /** ISO 3779 transliteration (I, O and Q are explicitly invalid). */
    private fun digit(byte: Int): Int = when (byte) {
        in 0x30..0x39 -> byte - 0x30
        0x41, 0x4A -> 1
        0x42, 0x4B, 0x53 -> 2
        0x43, 0x4C, 0x54 -> 3
        0x44, 0x4D, 0x55 -> 4
        0x45, 0x4E, 0x56 -> 5
        0x46, 0x57 -> 6
        0x47, 0x50, 0x58 -> 7
        0x48, 0x59 -> 8
        0x52, 0x5A -> 9
        else -> -1
    }

    /** Detached engine metadata only. GM 2014 VIN standard, NHTSA ORG9588,
     * printed page 20. Require repeated identical valid ASCII records;
     * a personalized VIN cannot certify the actual calibration or hardware. */
    data class Camaro2014EngineEvidence(val engineRpo: String, val candidateRecordCount: Int) {
        val calibrationApplicationVerified get() = false
    }

    private val camaro2014Pattern = Regex("2G1F[ABCEFGJKSTLZ9][13][DE][EJPW3][0-9X]E9[0-9]{6}")

    fun inspectCamaro2014Engine(bytes: ByteArray, guard: () -> Unit = {}): Camaro2014EngineEvidence? {
        val report = inspectMatching(bytes, true, camaro2014Pattern::matches, guard)
        if (report.truncated || report.candidates.size < 2) return null
        val candidate = report.candidates.map { it.vin }.distinct().singleOrNull() ?: return null
        val rpo = when (candidate[7]) {
            '3' -> "LFX"
            'J' -> "L99"
            'W' -> "LS3"
            'P' -> "LSA"
            'E' -> "LS7"
            else -> return null
        }
        guard()
        return Camaro2014EngineEvidence(rpo, report.candidates.size)
    }

    fun inspect(bytes: ByteArray, guard: () -> Unit = {}): Report =
        inspectMatching(bytes, false, { true }, guard)

    private fun inspectMatching(bytes: ByteArray, camaro2014Only: Boolean,
        accept: (String) -> Boolean, guard: () -> Unit): Report {
        require(bytes.size in 1..MAX_FILE_BYTES)
        val candidates = ArrayList<Candidate>()
        var truncated = false
        // Search only physically present bytes. In particular, do not prepend
        // the hypothetical 160-byte prefix in some E39 source captures.
        for (start in 0..(bytes.size - VIN_LENGTH)) {
            if (start % 8192 == 0) guard()
            if (camaro2014Only && (bytes[start].toInt() != 0x32 ||
                bytes[start + 1].toInt() != 0x47 || bytes[start + 2].toInt() != 0x31 ||
                bytes[start + 3].toInt() != 0x46)) continue
            // A one-byte-shifted window before a genuine Camaro VIN can
            // accidentally satisfy the check digit with WMI "02G".
            // The leading zero is not a Camaro/GM manufacturer identifier.
            if (bytes[start].toInt() == 0x30) continue
            var checksum = 0
            var valid = true
            var hasLetter = false
            var hasDigit = false
            var letterInWmi = false
            var allSame = true
            val first = bytes[start]
            for (position in 0 until VIN_LENGTH) {
                val byte = bytes[start + position].toInt() and 0xFF
                if (byte in 0x41..0x5A) {
                    hasLetter = true
                    if (position < 3) letterInWmi = true
                }
                if (byte in 0x30..0x39) hasDigit = true
                if (bytes[start + position] != first) allSame = false
                val value = digit(bytes[start + position].toInt() and 0xFF)
                if (value < 0) {
                    valid = false
                    break
                }
                checksum += value * weights[position]
            }
            // ISO checksum alone also accepts padding-like numeric runs:
            // a real Camaro/GM VIN has an alphanumeric manufacturer WMI.
            // This intentionally excludes all-numeric VINs from this *GM*
            // research candidate scanner rather than returning hundreds
            // of fake offsets in a calibration BIN.
            if (!valid || !hasLetter || !hasDigit || !letterInWmi || allSame) continue
            val check = checksum % 11
            val expected = if (check == 10) 'X' else ('0'.code + check).toChar()
            if ((bytes[start + 8].toInt() and 0xFF).toChar() != expected) continue
            // The check-digit algorithm does not establish a GM WMI, variant,
            // firmware provenance or field semantics.
            val vin = CharArray(VIN_LENGTH) { index ->
                (bytes[start + index].toInt() and 0xFF).toChar()
            }.concatToString()
            if (!accept(vin)) continue
            if (candidates.size == MAX_CANDIDATES) {
                truncated = true
                break
            }
            candidates += Candidate(start, vin)
        }
        guard()
        return Report(candidates, truncated)
    }
}
