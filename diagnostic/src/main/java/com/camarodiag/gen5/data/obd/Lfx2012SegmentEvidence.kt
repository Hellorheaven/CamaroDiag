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
        val precalibrationDifferentBytes: Int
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

    fun compare(reference: ByteArray, candidate: ByteArray, guard: () -> Unit = {}): Report? {
        guard()
        if (reference.size != candidate.size || reference.size !in setOf(FULL, SHORT)) return null
        val missing = if (reference.size == SHORT) 160 else 0
        val a = knownVariant(reference, missing) ?: return null
        val b = knownVariant(candidate, missing) ?: return null
        val differences = IntArray(windows.size)
        var beforeRegions = 0
        // Every byte belongs to either precalibration or exactly one
        // structurally observed segment. No source bytes or VINs are retained.
        val starts = windows.map { it.logicalStart - missing }
        var segmentIndex = -1
        for (i in reference.indices) {
            if (i % 8192 == 0) guard()
            while (segmentIndex + 1 < starts.size && i >= starts[segmentIndex + 1])
                segmentIndex++
            if (reference[i] != candidate[i]) {
                if (segmentIndex < 0) beforeRegions++
                else differences[segmentIndex]++
            }
        }
        guard()
        return Report(reference.size, missing, a, b,
            windows.mapIndexed { i, window -> Difference(window.name, differences[i]) },
            beforeRegions)
    }
}
