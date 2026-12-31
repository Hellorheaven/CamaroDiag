package com.camarodiag.gen5.data.obd

/**
 * Read-only, 2012 LFX E39 OS 12648907 segment comparison based on six
 * independently observed logical file windows from the research corpus.
 *
 * Requires exact known segment marker sets in BOTH local source BINs.
 * A short dump omits 160 source bytes; that omission is only an analytical
 * coordinate mapping. Unlike a programmer, this inspector never fills,
 * rewrites, exports or claims an ECU memory address. Only equal-sized BINs
 * are comparable, and two matching calibration regions are NOT duplicate
 * firmware dumps or proof of a safe flash.
 */
object Lfx2012SegmentEvidence {
    private const val FULL = 3_145_728
    private const val SHORT = FULL - 160

    data class Segment(val name: String, val logicalStart: Int, val logicalEndExclusive: Int)
    data class Difference(val segment: String, val changedBytes: Int)
    data class Report(
        val fileSize: Int,
        val sourcePrefixMissingBytes: Int,
        val sourceVariantA: String,
        val sourceVariantB: String,
        val namedSegments: List<Difference>,
        val precalibrationDifferentBytes: Int,
        val experimentalWindowComparedBytes: Int = 0,
        val experimentalWindowDifferentBytes: Int = 0
    ) {
        val namedRegionsIdentical: Boolean get() = namedSegments.all { it.changedBytes == 0 }
        val rawFilesIdentical: Boolean get() =
            namedRegionsIdentical && precalibrationDifferentBytes == 0
        // Deduplication of sources remains governed by full-file cryptographic
        // digests and retained provenance; these metrics never authorize deletion.
        val ecuHardwareVerified: Boolean get() = false
        val firmwareRevisionOrderKnown: Boolean get() = false
        val permitsEcuWrite: Boolean get() = false
    }

    val windows = listOf(
        Segment("System", 131_072, 147_456),
        Segment("Fuel", 147_456, 161_792),
        Segment("Speedo", 161_792, 163_840),
        Segment("EngineDiag", 163_840, 229_376),
        Segment("Engine", 229_376, 524_288),
        Segment("OS", 524_288, FULL)
    )
    /** Fifteen structurally observed 2012 E39 candidate bytes.
     * Their equality across a pair is evidence of no variation at these file
     * positions, NOT proof of FlexFuel field names, activation or scaling.
     * Never surface the physical offsets as ECU memory addresses. */
    private val experimentalCandidateLogicalOffsets =
        setOf(0x48328,0x48329,0x29B3E,0x4831E,0x4831F,0x4831C,0x4831D) +
            (0x48310..0x48317).toSet()

    private val markerA = listOf(
        "12639121", "12649183", "12639126", "12649180", "12650587", "12648907"
    )
    private val markerB = listOf(
        "12639121", "12649183", "12645286", "12655337", "12650588", "12648907"
    )

    private fun knownVariant(file: ByteArray, missingPrefix: Int): String? {
        fun matches(ids: List<String>): Boolean = windows.indices.all { i ->
            // The OS ASCII ID is at logical 0xCB010, not OS start + 16.
            // Checked on all three corpus BIN blobs, using physical offsets
            // 0xCB010 (full) and 0xCAF70 (160-byte-short images).
            val start = (if (i == windows.lastIndex) 0xCB010 else
                windows[i].logicalStart + 16) - missingPrefix
            val id = ids[i]
            start >= 0 && start + id.length <= file.size && id.indices.all { j ->
                (file[start + j].toInt() and 0xFF) == id[j].code
            }
        }
        return when {
            matches(markerA) -> "2012_CAL_A"
            matches(markerB) -> "2012_CAL_B"
            else -> null
        }
    }

    /** Comparison only over file coordinates present in BOTH recognized source
     * dumps. The 160-byte missing prefix is never padded or called identical.
     * This is analytical alignment, not an ECU memory map or a flash format.
     */
    data class CrossLengthReport(
        val referenceSize: Int,
        val candidateSize: Int,
        val referenceMissingPrefixBytes: Int,
        val candidateMissingPrefixBytes: Int,
        val commonLogicalStart: Int,
        val comparedLogicalBytes: Int,
        val referenceVariant: String,
        val candidateVariant: String,
        val precalibrationDifferentBytes: Int,
        val namedSegments: List<Difference>,
        val experimentalWindowComparedBytes: Int = 0,
        val experimentalWindowDifferentBytes: Int = 0
    ) {
        val namedRegionsIdentical: Boolean get() = namedSegments.all { it.changedBytes == 0 }
        // Differently sized source files are never raw-byte-identical, even if
        // their six named regions and the compared prefix entirely agree.
        val rawFilesIdentical: Boolean get() = false
        val missingBytesReconstructed: Boolean get() = false
        val compatibleForProgramming: Boolean get() = false
        val knownFirmwareRevisionOrder: Boolean get() = false
    }

    /** Refuse same-size images; callers should use compare() in that case.
     * Matching all six file-layout markers is mandatory in each source. */
    fun compareCrossLength(
        reference: ByteArray,
        candidate: ByteArray,
        guard: () -> Unit = {}
    ): CrossLengthReport? {
        guard()
        if (reference.size == candidate.size ||
            reference.size !in setOf(FULL, SHORT) ||
            candidate.size !in setOf(FULL, SHORT)) return null
        val referenceMissing = FULL - reference.size
        val candidateMissing = FULL - candidate.size
        val a = knownVariant(reference, referenceMissing) ?: return null
        val b = knownVariant(candidate, candidateMissing) ?: return null
        val logicalStart = maxOf(referenceMissing, candidateMissing)
        val counts = IntArray(windows.size)
        var precalibration = 0
        var experimentalDifferent = 0
        var region = -1
        for (logical in logicalStart until FULL) {
            if ((logical and 8191) == 0) guard()
            while (region + 1 < windows.size && logical >= windows[region + 1].logicalStart)
                region++
            if (reference[logical - referenceMissing] != candidate[logical - candidateMissing]) {
                if (logical in experimentalCandidateLogicalOffsets) experimentalDifferent++
                if (region < 0) precalibration++ else counts[region]++
            }
        }
        guard()
        return CrossLengthReport(
            referenceSize = reference.size,
            candidateSize = candidate.size,
            referenceMissingPrefixBytes = referenceMissing,
            candidateMissingPrefixBytes = candidateMissing,
            commonLogicalStart = logicalStart,
            comparedLogicalBytes = FULL - logicalStart,
            referenceVariant = a,
            candidateVariant = b,
            precalibrationDifferentBytes = precalibration,
            namedSegments = windows.mapIndexed { i, window -> Difference(window.name, counts[i]) },
            experimentalWindowComparedBytes = experimentalCandidateLogicalOffsets.size,
            experimentalWindowDifferentBytes = experimentalDifferent
        )
    }

    fun compare(reference: ByteArray, candidate: ByteArray, guard: () -> Unit = {}): Report? {
        guard()
        if (reference.size != candidate.size || reference.size !in setOf(FULL, SHORT)) return null
        val missing = if (reference.size == SHORT) 160 else 0
        val a = knownVariant(reference, missing) ?: return null
        val b = knownVariant(candidate, missing) ?: return null
        val differences = IntArray(windows.size)
        var beforeRegions = 0
        var experimentalDifferent = 0
        // Every byte belongs to either precalibration or exactly one
        // structurally observed segment. No source bytes or VINs are retained.
        val starts = windows.map { it.logicalStart - missing }
        var segmentIndex = -1
        for (i in reference.indices) {
            if (i % 8192 == 0) guard()
            while (segmentIndex + 1 < starts.size && i >= starts[segmentIndex + 1])
                segmentIndex++
            if (reference[i] != candidate[i]) {
                if (i + missing in experimentalCandidateLogicalOffsets) experimentalDifferent++
                if (segmentIndex < 0) beforeRegions++
                else differences[segmentIndex]++
            }
        }
        guard()
        return Report(reference.size, missing, a, b,
            windows.mapIndexed { i, window -> Difference(window.name, differences[i]) },
            beforeRegions, experimentalCandidateLogicalOffsets.size, experimentalDifferent)
    }
}
