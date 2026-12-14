package com.camarodiag.gen5.knowledge

/**
 * Offline evidence for the 2012 LFX experimental BIN set.
 * Offsets are file positions, never ECU memory addresses. No write operation,
 * checksum certification, controller compatibility or vehicle activation is implied.
 */
internal object E39FlexFuelBinaryEvidence {
    const val OS = 12648907L
    const val SIZE = 0x300000
    enum class State { DISABLED, ENABLED, UNKNOWN }
    enum class Sensor { VIRTUAL, PHYSICAL, UNKNOWN }
    data class Snapshot(val activation: State, val sensor: Sensor, val diagnostic: State, val defaultFrequencyHz: Double, val compositionThresholdPercent: Double,
        val delayVolumeLiters: Double, val transitionVolumeLiters: Double)
    data class Delta(val offset: Int, val before: Int, val after: Int)
    data class AdditiveRegionCheck(val region: Int, val originalMatches: Boolean, val candidateMatches: Boolean)
    data class Comparison(val before: Snapshot, val after: Snapshot,
        val parameterChanges: List<Delta>, val controlChanges: List<Delta>,
        val unexpectedChangeCount: Int, val additiveChecksumsValid: Boolean,
        val additiveRegions: List<AdditiveRegionCheck> = emptyList()) {
        val expectedOffsetsOnly get() = unexpectedChangeCount == 0
        val checksumVerified get() = false
        val executionAuthorized get() = false
    }
    private val parameters = setOf(0x48328, 0x48329, 0x29B3E, 0x4831E, 0x4831F, 0x4831C, 0x4831D) + (0x48310..0x48317)
    private val controls = setOf(0x28000, 0x28001, 0x28020, 0x28021,
        0x38000, 0x38001, 0x38020, 0x38021)
    private fun supported(bytes: ByteArray, os: Long, family: String): Boolean =
        bytes.size == SIZE && os == OS && family.equals("E39", ignoreCase = true)
    private fun value(bytes: ByteArray, offset: Int) = bytes[offset].toInt() and 0xff
    private fun state(value: Int) = when(value) {
        0 -> State.DISABLED
        1 -> State.ENABLED
        else -> State.UNKNOWN
    }
    private fun asciiAt(bytes: ByteArray, offset: Int, expected: String): Boolean =
        expected.indices.all { value(bytes, offset + it) == expected[it].code }
    // Segment IDs observed in the controlled Camaro experiment; reject other
    // calibration layouts even if their advertised OS is identical.
    private fun layoutMatches(bytes: ByteArray): Boolean =
        asciiAt(bytes, 0x28010, "12655337") && asciiAt(bytes, 0x38010, "12650588")
    private fun word(bytes: ByteArray, offset: Int) =
        (value(bytes, offset) shl 8) or value(bytes, offset + 1)
    private fun unsignedDword(bytes: ByteArray, offset: Int): Long =
        (word(bytes, offset).toLong() shl 16) or word(bytes, offset + 2).toLong()
    private fun additiveValid(bytes: ByteArray, start: Int, end: Int, guard: () -> Unit = {}): Boolean {
        var sum = 0
        for (i in start until end step 2) {
            if ((i and 0x3fff) == 0) guard()
            sum = (sum + word(bytes, i)) and 0xffff
        }
        guard()
        return sum == 0
    }
    fun additiveChecksumsValid(bytes: ByteArray, os: Long, family: String): Boolean =
        supported(bytes, os, family) && layoutMatches(bytes) &&
            additiveValid(bytes, 0x28000, 0x38000) && additiveValid(bytes, 0x38000, 0x80000)
    fun inspect(bytes: ByteArray, os: Long, family: String): Snapshot? {
        if (!supported(bytes, os, family) || !layoutMatches(bytes)) return null
        return Snapshot(state(value(bytes, 0x48328)),
            when(value(bytes, 0x48329)) {
                0 -> Sensor.VIRTUAL
                1 -> Sensor.PHYSICAL
                else -> Sensor.UNKNOWN
            }, state(value(bytes, 0x29B3E)), word(bytes, 0x4831E) / 8.0,
            word(bytes, 0x4831C) * 100.0 / 65536.0,
            unsignedDword(bytes, 0x48310) / 4194304.0,
            unsignedDword(bytes, 0x48314) / 4194304.0)
    }
    /** Single-file offline observation. Neither the layout markers nor the
     * two arithmetic sums establish ECU compatibility or a complete checksum. */
    data class LayoutObservation(val snapshot:Snapshot,val regionMatches:List<Boolean>) {
        val checksumVerified get()=false
        val executionAuthorized get()=false
    }
    fun inspectCandidateLayout(bytes:ByteArray,guard:()->Unit={}):LayoutObservation? {
        guard()
        val snapshot=inspect(bytes,OS,"E39")?:return null
        val regions=listOf(additiveValid(bytes,0x28000,0x38000,guard),
            additiveValid(bytes,0x38000,0x80000,guard))
        guard()
        return LayoutObservation(snapshot,regions)
    }

    /** Candidate layout recognition only, with no assertion of the actual OS or family.
     * Intended for local archive comparisons where a file's provenance is unknown. */
    fun compareCandidateLayout(original: ByteArray, candidate: ByteArray,
        guard: () -> Unit = {}): Comparison? =
        compare(original, candidate, OS, "E39", guard)

    fun compare(original: ByteArray, candidate: ByteArray, os: Long, family: String,
        guard: () -> Unit = {}): Comparison? {
        guard()
        val before = inspect(original, os, family) ?: return null
        val after = inspect(candidate, os, family) ?: return null
        val parameterChanges = mutableListOf<Delta>()
        val controlChanges = mutableListOf<Delta>()
        var unexpected = 0
        for (i in original.indices) {
            if ((i and 0x3fff) == 0) guard()
            if (original[i] == candidate[i]) continue
            when(i) {
                in parameters -> parameterChanges.add(Delta(i, value(original,i), value(candidate,i)))
                in controls -> controlChanges.add(Delta(i, value(original,i), value(candidate,i)))
                else -> unexpected++
            }
        }
        // Evaluate both regions independently even when the first one fails:
        // the report must distinguish a damaged reference from a changed candidate.
        val regions = listOf(0x28000 to 0x38000, 0x38000 to 0x80000).mapIndexed { index, (start, end) ->
            AdditiveRegionCheck(index + 1, additiveValid(original, start, end, guard),
                additiveValid(candidate, start, end, guard))
        }
        guard()
        return Comparison(before, after, parameterChanges, controlChanges, unexpected,
            regions.all { it.originalMatches && it.candidateMatches }, regions)
    }
}
