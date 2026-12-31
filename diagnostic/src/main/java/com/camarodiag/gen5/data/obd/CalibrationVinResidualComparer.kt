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

    /** VIN-candidate exclusion strictly inside the independently recognized
     * full/short 2012 LFX logical overlap. No VIN text leaves this method.
     * Sources with other lengths or missing six-marker recognition are refused.
     */
    data class CrossLengthResidual(
        val referenceSizeBytes: Int,
        val candidateSizeBytes: Int,
        val comparedLogicalBytes: Int,
        val commonCandidateLogicalOffsets: List<Int>,
        val rawDifferentBytes: Int,
        val candidateVinDifferentBytes: Int,
        val remainingDifferentBytes: Int
    ) {
        val rawFilesIdentical: Boolean get() = false
        val candidateOnlyInterpretation: Boolean get() = true
        val confirmedVinStorageFields: Boolean get() = false
        val compatibleForProgramming: Boolean get() = false
    }

    fun compareCrossLength2012(
        reference: ByteArray,
        candidate: ByteArray,
        guard: () -> Unit = {}
    ): CrossLengthResidual? {
        guard()
        val alignment = Lfx2012SegmentEvidence.compareCrossLength(reference,candidate,guard)
            ?: return null
        val left = CalibrationVinCandidateScanner.inspect(reference,guard)
        val right = CalibrationVinCandidateScanner.inspect(candidate,guard)
        if (left.truncated || right.truncated) return null
        // Restrict only this Camaro-2012 research path to its expected WMI and
        // model-year syntax. A VIN checksum alone does not establish a GM VIN.
        fun candidates(
            rows: List<CalibrationVinCandidateScanner.Candidate>,
            missing: Int
        ): Set<Int> = rows.asSequence()
            .filter { it.vin.startsWith("2G1") && it.vin.getOrNull(9) == 'C' }
            .map { it.sourceFileOffset + missing }
            .filter { it >= alignment.commonLogicalStart &&
                it + CalibrationVinCandidateScanner.VIN_LENGTH <= 3_145_728 }
            .toSet()
        val common = (candidates(left.candidates,alignment.referenceMissingPrefixBytes) intersect
            candidates(right.candidates,alignment.candidateMissingPrefixBytes)).sorted()
        // Avoid counting an overlapping candidate byte twice.
        val disjoint = mutableListOf<Int>()
        for (start in common) if (disjoint.isEmpty() ||
            start >= disjoint.last() + CalibrationVinCandidateScanner.VIN_LENGTH) disjoint += start
        var changed = 0
        var vinChanged = 0
        var candidateIndex = 0
        val refPrefix = alignment.referenceMissingPrefixBytes
        val otherPrefix = alignment.candidateMissingPrefixBytes
        for (logical in alignment.commonLogicalStart until 3_145_728) {
            if ((logical and 8191) == 0) guard()
            if (reference[logical - refPrefix] == candidate[logical - otherPrefix]) continue
            changed++
            while (candidateIndex < disjoint.size &&
                logical >= disjoint[candidateIndex] + CalibrationVinCandidateScanner.VIN_LENGTH)
                candidateIndex++
            if (candidateIndex < disjoint.size && logical >= disjoint[candidateIndex])
                vinChanged++
        }
        guard()
        // The independent segment pass covers every physically present
        // overlap byte exactly once. Disagreement means evidence corruption,
        // concurrent source mutation, or a regression: never publish counts.
        val segmentTotal = alignment.precalibrationDifferentBytes +
            alignment.namedSegments.sumOf { it.changedBytes }
        if (changed != segmentTotal) return null
        return CrossLengthResidual(
            reference.size,candidate.size,alignment.comparedLogicalBytes,
            disjoint,changed,vinChanged,changed-vinChanged)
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
