package com.camarodiag.gen5.data.obd

/**
 * Read-only, equal-file-size comparison of differences inside overlapping
 * syntactically valid ASCII VIN candidates versus all other bytes.
 *
 * The resulting residual is an exploratory observation. Only a *full* raw
 * digest / exact-byte match can establish identical source files. A recognized
 * VIN span can still contain unrelated or non-vehicle content, and VINs need
 * not be encoded in plaintext. Never use this report as a firmware dedup or
 * programming permission.
 */
object CalibrationVinResidualComparer {
    data class Report(
        val fileSizeBytes: Int,
        val rawDifferentBytes: Int,
        val candidateVinDifferentBytes: Int,
        val remainingDifferentBytes: Int,
        /** Zero-based physical file offsets, no VIN strings. */
        val commonCandidateOffsets: List<Int>,
        val eitherVinScanTruncated: Boolean
    ) {
        val rawIdentical: Boolean get() = rawDifferentBytes == 0
        val candidateOnlyInterpretation: Boolean get() = true
        val compatibleForProgramming: Boolean get() = false
        val confirmedVinField: Boolean get() = false
    }

    /** Requires exact same file size. Never pads, shifts or reconstructs
     * known short E39 dump prefixes without independent explicit alignment. */
    fun compare(reference: ByteArray, candidate: ByteArray,
        guard: () -> Unit = {}): Report? {
        guard()
        if (reference.size != candidate.size ||
            reference.size !in 1..CalibrationVinCandidateScanner.MAX_FILE_BYTES) return null
        val left = CalibrationVinCandidateScanner.inspect(reference, guard)
        val right = CalibrationVinCandidateScanner.inspect(candidate, guard)
        // The capped scanner does not certify that it found every candidate.
        if (left.truncated || right.truncated) return null
        val rightOffsets = right.candidates.map { it.sourceFileOffset }.toSet()
        val common = left.candidates.map { it.sourceFileOffset }
            .filter { it in rightOffsets }.distinct().sorted()

        var rawChanges = 0
        var candidateChanges = 0
        var windowIndex = 0
        for (i in reference.indices) {
            if (i % 8192 == 0) guard()
            if (reference[i] == candidate[i]) continue
            rawChanges++
            while (windowIndex < common.size &&
                i >= common[windowIndex] + CalibrationVinCandidateScanner.VIN_LENGTH) {
                windowIndex++
            }
            if (windowIndex < common.size && i >= common[windowIndex]) {
                candidateChanges++
            }
        }
        guard()
        return Report(reference.size, rawChanges, candidateChanges,
            rawChanges - candidateChanges, common, false)
    }
}
