package com.camarodiag.gen5.data.obd

/**
 * Offline candidate interpretation of a 92-byte calibration-history data buffer.
 * Not a diagnostic request, response framing, confirmed ECU profile or flash
 * compatibility check. Source byte order and layout must be selected by the
 * operator; do not infer them from the size or from the current vehicle.
 */
object GdsCalibrationHistoryPreview {
    enum class ByteOrder { BIG_ENDIAN, LITTLE_ENDIAN }
    enum class Layout { PER_SLOT_COUNTER, GLOBAL_EVENT_COUNT }

    data class Slot(
        val index: Int,
        val calibrationNumber: Long,
        val cvn: Long,
        val rawBytesHex: String,
        val trailingByte: Int,
        val counter: Int?
    ) {
        val cvnHex: String get() = cvn.toString(16).uppercase(java.util.Locale.ROOT).padStart(8, '0')
    }
    data class Preview(
        val layout: Layout,
        val byteOrder: ByteOrder,
        val headerHex: String,
        val payloadSha256: String,
        val eventCount: Int?,
        val slots: List<Slot>
    )

    /** Repeated raw CAL references in a candidate history, not deduplicated
     * firmware or proof that any entry represents an installed calibration. */
    data class RepeatedReference(
        val calibrationNumber: Long,
        val slotIndices: List<Int>,
        val distinctCvns: List<Long>
    ) {
        val hasDifferentRawCvns: Boolean get() = distinctCvns.size > 1
        val cvnsHex: List<String> get() = distinctCvns.map {
            it.toString(16).uppercase(java.util.Locale.ROOT).padStart(8, '0')
        }
    }

    /**
     * Preview is an ordinary data class for offline UI. Reconstruct the exact
     * 92-byte source represented by its raw slot strings and re-decode it to
     * reject forged hashes, duplicate/out-of-order indices, invented counters,
     * silently changed layout and numeric fields without needing the original
     * sensitive buffer. This is data consistency, not ECU provenance.
     */
    fun isCanonical(preview: Preview): Boolean {
        if (preview.slots.size != 10 ||
            preview.headerHex.length != 4 ||
            preview.slots.map { it.index } != (1..10).toList() ||
            preview.slots.any { it.rawBytesHex.length != 18 }) return false
        val packed = preview.headerHex +
            preview.slots.joinToString("") { it.rawBytesHex }
        val checked = decodeHex(packed, preview.layout, preview.byteOrder) ?: return false
        return checked == preview
    }

    fun repeatedReferences(preview: Preview): List<RepeatedReference> =
        preview.slots.takeIf { isCanonical(preview) }.orEmpty()
            // Do not mistake zero/all-ones CAL placeholders for a shared reference.
            // CVNs remain raw, including zero and all-ones.
            .filter { it.calibrationNumber in 1L..0xFFFFFFFEL }
            .groupBy { it.calibrationNumber }
            .filterValues { it.size > 1 }
            .map { (cal, slots) ->
                RepeatedReference(cal, slots.map { it.index }, slots.map { it.cvn }.distinct())
            }

    /**
     * Overlap of candidate CAL numbers across TWO raw histories, independent
     * of slot position. This is NOT a calibration-set match, firmware version
     * relationship, OEM CVN conversion or evidence of installed software.
     * Reject inconsistent/forged interpretations just like compare().
     */
    data class SharedReference(
        val calibrationNumber: Long,
        val firstSlotIndices: List<Int>,
        val secondSlotIndices: List<Int>,
        val firstRawCvns: List<Long>,
        val secondRawCvns: List<Long>
    ) {
        val rawCvnsDiffer: Boolean get() = firstRawCvns != secondRawCvns
    }

    fun sharedReferences(first: Preview, second: Preview): List<SharedReference> {
        if (first.layout != second.layout || first.byteOrder != second.byteOrder ||
            !isCanonical(first) || !isCanonical(second)) return emptyList()

        fun referenceGroups(preview: Preview) = preview.slots
            .filter { it.calibrationNumber in 1L..0xFFFFFFFEL }
            .groupBy { it.calibrationNumber }

        val left = referenceGroups(first)
        val right = referenceGroups(second)
        return left.keys.intersect(right.keys).sorted().map { cal ->
            val a = left.getValue(cal)
            val b = right.getValue(cal)
            SharedReference(cal, a.map { it.index }, b.map { it.index },
                a.map { it.cvn }.sorted(), b.map { it.cvn }.sorted())
        }
    }

    /** Two local snapshots interpreted with the SAME explicit candidate layout.
     * Slot indices are compared positionally, never paired by inferred chronology
     * or treated as a GM supersession/reflash record. No vehicle identifiers. */
    data class SlotDifference(
        val index: Int,
        val calibrationChanged: Boolean,
        val cvnChanged: Boolean,
        val trailingByteChanged: Boolean
    )

    data class Comparison(
        val headerChanged: Boolean,
        val slotDifferences: List<SlotDifference>,
        /** Multiset equality of all ten 9-byte candidate slots, ignoring order. */
        val sameSlotRecordsRegardlessOfOrder: Boolean,
        val firstPayloadSha256: String,
        val secondPayloadSha256: String
    ) {
        // A reordering hypothesis, never an OEM event counter interpretation.
        val reorderedRecordsOnly: Boolean get() =
            !headerChanged && sameSlotRecordsRegardlessOfOrder && slotDifferences.isNotEmpty()
        val changedCalibrationSlots: List<Int> get() =
            slotDifferences.filter { it.calibrationChanged }.map { it.index }
        val changedCvnSlots: List<Int> get() =
            slotDifferences.filter { it.cvnChanged }.map { it.index }
        val changedTrailingSlots: List<Int> get() =
            slotDifferences.filter { it.trailingByteChanged }.map { it.index }
        val identicalRawLayout: Boolean get() = !headerChanged && slotDifferences.isEmpty()
    }

    fun compare(first: Preview, second: Preview): Comparison? {
        if (first.layout != second.layout || first.byteOrder != second.byteOrder ||
            !isCanonical(first) || !isCanonical(second)) return null
        val changes = first.slots.zip(second.slots).mapNotNull { (a, b) ->
            if (a.index != b.index || a.index !in 1..10) return null
            val calibrationChanged = a.calibrationNumber != b.calibrationNumber
            val cvnChanged = a.cvn != b.cvn
            val trailingChanged = a.trailingByte != b.trailingByte
            if (!calibrationChanged && !cvnChanged && !trailingChanged) null
            else SlotDifference(a.index, calibrationChanged, cvnChanged, trailingChanged)
        }
        val sameRecords = first.slots.groupingBy { it.rawBytesHex }.eachCount() ==
            second.slots.groupingBy { it.rawBytesHex }.eachCount()
        return Comparison(first.headerHex != second.headerHex, changes, sameRecords,
            first.payloadSha256, second.payloadSha256)
    }

    const val BUFFER_SIZE = 92
    const val MAX_INPUT_LENGTH = 1024

    /** Accept only an explicitly supplied data payload, not a CAN/ISO-TP frame. */
    fun decodeHex(input: String, layout: Layout, byteOrder: ByteOrder): Preview? {
        if (input.length > MAX_INPUT_LENGTH) return null
        val compact = input.filterNot { it == ' ' || it == '\t' || it == '\r' || it == '\n' }
        if (compact.length != BUFFER_SIZE * 2 || compact.any { it !in "0123456789abcdefABCDEF" }) return null
        val bytes = ByteArray(BUFFER_SIZE) { i -> compact.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        return decode(bytes, layout, byteOrder)
    }

    fun decode(bytes: ByteArray, layout: Layout, byteOrder: ByteOrder): Preview? {
        if (bytes.size != BUFFER_SIZE) return null
        fun u8(offset: Int) = bytes[offset].toInt() and 0xff
        fun u32(offset: Int): Long {
            var value = 0L
            for (i in 0..3) {
                val index = if (byteOrder == ByteOrder.BIG_ENDIAN) i else 3 - i
                value = (value shl 8) or u8(offset + index).toLong()
            }
            return value
        }
        fun hex(offset: Int, length: Int): String =
            (offset until offset + length).joinToString("") {
                u8(it).toString(16).uppercase(java.util.Locale.ROOT).padStart(2, '0')
            }

        return Preview(
            layout = layout,
            byteOrder = byteOrder,
            headerHex = hex(0, 2),
            payloadSha256 = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { b ->
                (b.toInt() and 0xff).toString(16).padStart(2, '0')
            },
            eventCount = if (layout == Layout.GLOBAL_EVENT_COUNT) u8(0) else null,
            slots = List(10) { i ->
                val base = 2 + i * 9
                val tail = u8(base + 8)
                // Never discard zero/all-ones values or narrow a CVN to 16 bits.
                // Some OEM displays apply a separate conversion; retain evidence.
                Slot(i + 1, u32(base), u32(base + 4), hex(base, 9), tail,
                    if (layout == Layout.PER_SLOT_COUNTER) tail else null)
            }
        )
    }
}
