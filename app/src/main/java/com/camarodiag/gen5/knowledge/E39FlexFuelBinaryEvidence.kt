package com.camarodiag.gen5.knowledge

/**
 * Offline evidence for the 2012 LFX experimental BIN set.
 * Offsets are file positions, never ECU memory addresses. No write operation,
 * checksum certification, controller compatibility or vehicle activation is implied.
 */
internal object E39FlexFuelBinaryEvidence {
    const val OS = 12648907L
    const val SIZE = 0x300000
    const val CANDIDATE_MISSING_PREFIX = 160
    const val SHORT_SIZE = SIZE - CANDIDATE_MISSING_PREFIX
    enum class State { DISABLED, ENABLED, UNKNOWN }
    enum class Sensor { VIRTUAL, PHYSICAL, UNKNOWN }
    data class Snapshot(val activation: State, val sensor: Sensor, val diagnostic: State, val defaultFrequencyHz: Double, val compositionThresholdPercent: Double,
        val delayVolumeLiters: Double, val transitionVolumeLiters: Double)
    data class Delta(val offset: Int, val before: Int, val after: Int)
    data class AdditiveRegionCheck(val region: Int, val originalMatches: Boolean, val candidateMatches: Boolean)
    data class Comparison(val before: Snapshot, val after: Snapshot,
        val parameterChanges: List<Delta>, val controlChanges: List<Delta>,
        val unexpectedChangeCount: Int, val additiveChecksumsValid: Boolean,
        val additiveRegions: List<AdditiveRegionCheck> = emptyList(),
        val candidateMissingPrefixBytes: Int = 0) {
        // Applies only to bytes physically present in both files.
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
    // Two independently observed 2012 E39 calibration marker sets under
    // OS 12648907. The same 15 candidate FlexFuel-position bytes occur in
    // all three examined ECM BINs; their FUNCTION remains unverified.
    // The independently examined three 2012 LFX E39 ECM BINs have six
    // jointly observed file markers: System, Fuel, Speedo, EngineDiag,
    // Engine and OS. The two variant-specific triples must remain coherent.
    // OS is at 0xCB010 (0xCAF70 in short source); other markers are start+16.
    // Do not infer ECU memory addresses, controller hardware, firmware age or
    // programming authority from any of these documentary file signatures.
    private fun layoutMatches(bytes: ByteArray, prefix: Int = 0): Boolean =
        asciiAt(bytes, 0x20010 - prefix, "12639121") &&
            asciiAt(bytes, 0x24010 - prefix, "12649183") &&
            asciiAt(bytes, 0xCB010 - prefix, "12648907") &&
            ((asciiAt(bytes, 0x27810 - prefix, "12645286") &&
                asciiAt(bytes, 0x28010 - prefix, "12655337") &&
                asciiAt(bytes, 0x38010 - prefix, "12650588")) ||
                (asciiAt(bytes, 0x27810 - prefix, "12639126") &&
                    asciiAt(bytes, 0x28010 - prefix, "12649180") &&
                    asciiAt(bytes, 0x38010 - prefix, "12650587")))

    // Only the two sizes observed in the research corpus are candidates.
    // The short size and both shifted markers support an offline layout
    // hypothesis, not proof of the actual origin or completeness of a file.
    private fun candidatePrefix(size: Int): Int? = when (size) {
        SIZE -> 0
        SHORT_SIZE -> CANDIDATE_MISSING_PREFIX
        else -> null
    }
    private fun word(bytes: ByteArray, offset: Int) =
        (value(bytes, offset) shl 8) or value(bytes, offset + 1)
    private fun calibrationValue(bytes: ByteArray, offset: Int,
        field: E39FlexFuelCalibrationCodec.Field): Double =
        E39FlexFuelCalibrationCodec.decode(OS, field, bytes.copyOfRange(offset, offset + field.width))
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
        return snapshot(bytes, 0)
    }
    private fun snapshot(bytes: ByteArray, prefix: Int): Snapshot =
        Snapshot(state(value(bytes, 0x48328 - prefix)),
            when(value(bytes, 0x48329 - prefix)) {
                0 -> Sensor.VIRTUAL
                1 -> Sensor.PHYSICAL
                else -> Sensor.UNKNOWN
            }, state(value(bytes, 0x29B3E - prefix)), calibrationValue(bytes, 0x4831E - prefix, E39FlexFuelCalibrationCodec.Field.FREQUENCY),
            calibrationValue(bytes, 0x4831C - prefix, E39FlexFuelCalibrationCodec.Field.COMPOSITION_THRESHOLD),
            calibrationValue(bytes, 0x48310 - prefix, E39FlexFuelCalibrationCodec.Field.DELAY_VOLUME),
            calibrationValue(bytes, 0x48314 - prefix, E39FlexFuelCalibrationCodec.Field.TRANSITION_VOLUME))

    /** Single-file offline observation. Neither the layout markers nor the
     * two arithmetic sums establish ECU compatibility or a complete checksum. */
    data class LayoutObservation(val snapshot:Snapshot,val regionMatches:List<Boolean>,
        val candidateMissingPrefixBytes: Int = 0) {
        val checksumVerified get()=false
        val executionAuthorized get()=false
    }
    fun inspectCandidateLayout(bytes:ByteArray,guard:()->Unit={}):LayoutObservation? {
        guard()
        val prefix = candidatePrefix(bytes.size) ?: return null
        if (!layoutMatches(bytes, prefix)) return null
        val observation = snapshot(bytes, prefix)
        val regions=listOf(additiveValid(bytes,0x28000-prefix,0x38000-prefix,guard),
            additiveValid(bytes,0x38000-prefix,0x80000-prefix,guard))
        guard()
        return LayoutObservation(observation,regions,prefix)
    }

    /** Candidate layout recognition only, with no assertion of the actual OS or family.
     * Intended for local archive comparisons where a file's provenance is unknown. */
    fun compareCandidateLayout(original: ByteArray, candidate: ByteArray,
        guard: () -> Unit = {}): Comparison? {
        guard()
        if (original.size != candidate.size) return null
        val prefix = candidatePrefix(original.size) ?: return null
        // Never pad the missing prefix, compare mixed-size images, or report
        // unknown bytes as unchanged. Both files need the exact shifted markers.
        return compareAligned(original, candidate, prefix, guard)
    }

    fun compare(original: ByteArray, candidate: ByteArray, os: Long, family: String,
        guard: () -> Unit = {}): Comparison? {
        guard()
        if (!supported(original, os, family) || !supported(candidate, os, family)) return null
        return compareAligned(original, candidate, 0, guard)
    }

    /** Cross-OS structural matching on actual, independently supplied file
     * contents. Never reuse 2012 offsets on a different OS without anchors.
     * Known segment-ID triples are from the ten-image corpus index. */
    data class AnchorField(val key: String, val candidateFileOffset: Int, val equalBytes: Int, val length: Int)
    data class AnchorWindow(val region: String, val matchCounts: List<Int>,
        val candidateWindowOffset: Int?, val equalWindowBytes: Int?, val windowBytes: Int,
        val fields: List<AnchorField>)
    data class CrossOsAnchorReport(val candidateOs: Long, val referenceIsFirst: Boolean,
        val windows: List<AnchorWindow>) {
        val matchedFieldCount get() = windows.sumOf { it.fields.size }
        val executionAuthorized get() = false
        val semanticIdentityVerified get() = false
    }

    private data class SegmentSignature(val os: Long, val diag: String, val engine: String)
    private val otherOsSignatures = listOf(
        SegmentSignature(12655008L, "12655334", "12656648"),
        SegmentSignature(12655008L, "12655333", "12656646"),
        SegmentSignature(12644447L, "12654295", "12659865"),
        SegmentSignature(12644447L, "12663232", "12663230"),
        SegmentSignature(12644447L, "12654296", "12659866"),
        SegmentSignature(12654753L, "12661085", "12661080")
    )

    fun compareCrossOsAnchors(first: ByteArray, second: ByteArray,
        guard: () -> Unit = {}): CrossOsAnchorReport? {
        guard()
        val firstPrefix = candidatePrefix(first.size) ?: return null
        val secondPrefix = candidatePrefix(second.size) ?: return null
        val firstReference = layoutMatches(first, firstPrefix)
        val secondReference = layoutMatches(second, secondPrefix)
        if (firstReference == secondReference) return null
        val reference = if (firstReference) first else second
        val candidate = if (firstReference) second else first
        val rp = if (firstReference) firstPrefix else secondPrefix
        val cp = if (firstReference) secondPrefix else firstPrefix
        val signature = otherOsSignatures.singleOrNull {
            asciiAt(candidate, 0xCB010 - cp, it.os.toString()) &&
                asciiAt(candidate, 0x28010 - cp, it.diag) &&
                asciiAt(candidate, 0x38010 - cp, it.engine)
        } ?: return null
        val fields = E39FlexFuelCandidateInventory.fields
        val windows = listOf(
            findAnchors("Engine", reference, candidate, rp, cp, 0x48310, 26,
                0x38000, 0x80000, fields.filter { it.key != "diagnostic" }, guard),
            findAnchors("EngineDiag", reference, candidate, rp, cp, 0x29B3E, 1,
                0x28000, 0x38000, fields.filter { it.key == "diagnostic" }, guard)
        )
        guard()
        return CrossOsAnchorReport(signature.os, firstReference, windows)
    }

    private fun findAnchors(region: String, reference: ByteArray, candidate: ByteArray,
        rp: Int, cp: Int, logicalStart: Int, length: Int, logicalMin: Int, logicalMax: Int,
        fields: List<E39FlexFuelCandidateInventory.CandidateField>,
        guard: () -> Unit): AnchorWindow {
        val start = logicalStart - rp
        val counts = mutableListOf<Int>()
        val uniqueOffsets = mutableListOf<Int?>()
        for (flank in listOf(16, 32, 64)) {
            var count = 0
            var unique: Int? = null
            // Padding-only flanks cannot identify an independent calibration window.
            val leftInformative = (start - flank until start).any { value(reference, it) !in setOf(0, 255) }
            val rightInformative = (start + length until start + length + flank)
                .any { value(reference, it) !in setOf(0, 255) }
            if (leftInformative && rightInformative) {
                for (offset in (logicalMin - cp + flank)..(logicalMax - cp - length - flank)) {
                    if ((offset and 0xfff) == 0) guard()
                    if ((1..flank).all { reference[start - it] == candidate[offset - it] } &&
                        (0 until flank).all { reference[start + length + it] == candidate[offset + length + it] }) {
                        count++
                        unique = offset
                    }
                }
            }
            counts.add(count)
            uniqueOffsets.add(if (count == 1) unique else null)
        }
        val matched = uniqueOffsets.firstOrNull()?.takeIf { offset -> uniqueOffsets.all { it == offset } }
        if (matched == null) return AnchorWindow(region, counts, null, null, length, emptyList())
        val equal = (0 until length).count { reference[start + it] == candidate[matched + it] }
        val observedFields = fields.map { field ->
            val relative = field.fileStart - logicalStart
            require(relative >= 0 && relative + field.length <= length)
            AnchorField(field.key, matched + relative,
                (0 until field.length).count { reference[start + relative + it] == candidate[matched + relative + it] },
                field.length)
        }
        return AnchorWindow(region, counts, matched, equal, length, observedFields)
    }

    private fun compareAligned(original: ByteArray, candidate: ByteArray, prefix: Int,
        guard: () -> Unit): Comparison? {
        if (!layoutMatches(original, prefix) || !layoutMatches(candidate, prefix)) return null
        val before = snapshot(original, prefix)
        val after = snapshot(candidate, prefix)
        val parameterChanges = mutableListOf<Delta>()
        val controlChanges = mutableListOf<Delta>()
        var unexpected = 0
        for (i in original.indices) {
            if ((i and 0x3fff) == 0) guard()
            if (original[i] == candidate[i]) continue
            // Classify using the candidate logical layout, but always report
            // the actual file offset i, never an address from a padded image.
            when(i + prefix) {
                in parameters -> parameterChanges.add(Delta(i, value(original,i), value(candidate,i)))
                in controls -> controlChanges.add(Delta(i, value(original,i), value(candidate,i)))
                else -> unexpected++
            }
        }
        // Evaluate both regions independently even when the first one fails:
        // the report must distinguish a damaged reference from a changed candidate.
        val regions = listOf(0x28000 to 0x38000, 0x38000 to 0x80000).mapIndexed { index, (start, end) ->
            AdditiveRegionCheck(index + 1, additiveValid(original, start-prefix, end-prefix, guard),
                additiveValid(candidate, start-prefix, end-prefix, guard))
        }
        guard()
        return Comparison(before, after, parameterChanges, controlChanges, unexpected,
            regions.all { it.originalMatches && it.candidateMatches }, regions, prefix)
    }
}
