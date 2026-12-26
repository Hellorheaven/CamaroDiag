package com.camarodiag.gen5.data.obd

import com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.ByteOrder
import com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.Layout
import org.junit.Assert.*
import org.junit.Test

class GdsCalibrationHistoryPreviewTest {
    @Test fun crossPlatform92ByteZeroFingerprintRemainsStable() {
        val expected = "62b14867e4e79d50673d2f7474335229f54c478f56d2a910235e1953c6d29206"
        val bytes = ByteArray(GdsCalibrationHistoryPreview.BUFFER_SIZE)
        val a = GdsCalibrationHistoryPreview.decode(
            bytes, Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        val b = GdsCalibrationHistoryPreview.decode(
            bytes, Layout.GLOBAL_EVENT_COUNT, ByteOrder.LITTLE_ENDIAN)!!
        assertEquals(expected, a.payloadSha256)
        assertEquals(expected, b.payloadSha256)
        val diff = GdsCalibrationHistoryPreview.compare(a,a)!!
        assertEquals(expected, diff.firstPayloadSha256)
        assertEquals(expected, diff.secondPayloadSha256)
        assertNull(GdsCalibrationHistoryPreview.compare(a,b))
    }

    @Test fun exactLengthAndExplicitByteOrder() {
        val bytes = ByteArray(92)
        bytes[0] = 3
        bytes[1] = 0x55
        byteArrayOf(1, 2, 3, 4, 0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0x98.toByte(), 7)
            .copyInto(bytes, 2)
        bytes[91] = 9
        val be = GdsCalibrationHistoryPreview.decode(bytes, Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        assertEquals("0355", be.headerHex)
        assertEquals(64, be.payloadSha256.length)
        assertEquals(be.payloadSha256, GdsCalibrationHistoryPreview.decode(
            bytes, Layout.GLOBAL_EVENT_COUNT, ByteOrder.LITTLE_ENDIAN)!!.payloadSha256)
        assertEquals(be.payloadSha256, GdsCalibrationHistoryPreview.decodeHex(
            bytes.joinToString(" ") { (it.toInt() and 0xff).toString(16).padStart(2, '0') },
            Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!.payloadSha256)
        assertNull(be.eventCount)
        assertEquals(10, be.slots.size)
        assertEquals(0x01020304L, be.slots.first().calibrationNumber)
        assertEquals(0xFEDCBA98L, be.slots.first().cvn)
        assertEquals("FEDCBA98", be.slots.first().cvnHex)
        assertEquals("01020304FEDCBA9807", be.slots.first().rawBytesHex)
        assertEquals(7, be.slots.first().counter)
        assertEquals(9, be.slots.last().counter)
        val le = GdsCalibrationHistoryPreview.decode(bytes, Layout.GLOBAL_EVENT_COUNT, ByteOrder.LITTLE_ENDIAN)!!
        assertEquals(3, le.eventCount)
        assertEquals(0x04030201L, le.slots.first().calibrationNumber)
        assertEquals(0x98BADCFEL, le.slots.first().cvn)
        assertNull(le.slots.first().counter)
        assertEquals(7, le.slots.first().trailingByte)
    }

    @Test fun preservesZerosAndAllOnesWithoutDeclaringAValidHistory() {
        val zero = GdsCalibrationHistoryPreview.decodeHex("00 ".repeat(92), Layout.GLOBAL_EVENT_COUNT, ByteOrder.BIG_ENDIAN)!!
        assertEquals(0, zero.eventCount)
        assertEquals(10, zero.slots.size)
        assertEquals("00000000", zero.slots.first().cvnHex)
        val ones = GdsCalibrationHistoryPreview.decodeHex("FF".repeat(92), Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        assertEquals(0xFFFFFFFFL, ones.slots.first().cvn)
        assertEquals("FFFFFFFF", ones.slots.last().cvnHex)
    }

    @Test fun repeatedReferencesRetainFullWidthCvnsAndSlotOrder() {
        val hex = "0000" + "010203040000ACC000" + "010203040001ACC000" +
            "010203040000ACC001" + "050607080000000000" + "05060708FFFFFFFF00" +
            "000000000000000000".repeat(3) + "FFFFFFFFFFFFFFFF00".repeat(2)
        val p = GdsCalibrationHistoryPreview.decodeHex(hex, Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        val groups = GdsCalibrationHistoryPreview.repeatedReferences(p)
        assertEquals(2, groups.size)
        assertEquals(0x01020304L, groups[0].calibrationNumber)
        assertEquals(listOf(1, 2, 3), groups[0].slotIndices)
        assertEquals(listOf("0000ACC0", "0001ACC0"), groups[0].cvnsHex)
        assertTrue(groups[0].hasDifferentRawCvns)
        assertEquals(listOf("00000000", "FFFFFFFF"), groups[1].cvnsHex)
        assertTrue(groups[1].hasDifferentRawCvns)
    }

    @Test fun identicalRawCvnsAreNotReportedAsDifferent() {
        val p = GdsCalibrationHistoryPreview.decodeHex(
            "0000" + "010203040000ACC000".repeat(2) + "000000000000000000".repeat(8),
            Layout.GLOBAL_EVENT_COUNT, ByteOrder.BIG_ENDIAN)!!
        val group = GdsCalibrationHistoryPreview.repeatedReferences(p).single()
        assertEquals(listOf(1, 2), group.slotIndices)
        assertEquals(listOf(0xACC0L), group.distinctCvns)
        assertFalse(group.hasDifferentRawCvns)
    }

    @Test fun slotwiseComparisonKeepsCalibrationCvnAndTrailingChangesSeparate() {
        val firstBytes = ByteArray(92)
        firstBytes[2] = 1
        firstBytes[6] = 3
        val secondBytes = firstBytes.copyOf()
        secondBytes[0] = 1 // header, not a proven event
        secondBytes[2] = 2 // slot 1 CAL reference
        secondBytes[6] = 4 // slot 1 CVN
        secondBytes[19] = 5 // slot 2 trailing byte
        val first = GdsCalibrationHistoryPreview.decode(firstBytes,
            Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        val second = GdsCalibrationHistoryPreview.decode(secondBytes,
            Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        val diff = GdsCalibrationHistoryPreview.compare(first, second)!!
        assertEquals(first.payloadSha256, diff.firstPayloadSha256)
        assertEquals(second.payloadSha256, diff.secondPayloadSha256)
        assertTrue(diff.headerChanged)
        assertNotEquals(first.payloadSha256, second.payloadSha256)
        assertFalse(diff.identicalRawLayout)
        assertEquals(listOf(1, 2), diff.slotDifferences.map { it.index })
        assertEquals(listOf(1), diff.changedCalibrationSlots)
        assertEquals(listOf(1), diff.changedCvnSlots)
        assertEquals(listOf(2), diff.changedTrailingSlots)
        val identical = GdsCalibrationHistoryPreview.compare(first, first)!!
        assertTrue(identical.identicalRawLayout)
        assertTrue(identical.slotDifferences.isEmpty())
    }

    @Test fun slotReorderingDoesNotBecomeAFalseCalibrationChange() {
        val first = ByteArray(92)
        val a = byteArrayOf(0,0,0,1, 0,0,0,2, 3)
        val b = byteArrayOf(0,0,0,4, 0,0,0,5, 6)
        a.copyInto(first,2)
        b.copyInto(first,11)
        val second=first.copyOf()
        b.copyInto(second,2)
        a.copyInto(second,11)
        val p=GdsCalibrationHistoryPreview.decode(first,Layout.PER_SLOT_COUNTER,ByteOrder.BIG_ENDIAN)!!
        val q=GdsCalibrationHistoryPreview.decode(second,Layout.PER_SLOT_COUNTER,ByteOrder.BIG_ENDIAN)!!
        val moved=GdsCalibrationHistoryPreview.compare(p,q)!!
        assertEquals(listOf(1,2),moved.changedCalibrationSlots)
        assertEquals(listOf(1,2),moved.changedCvnSlots)
        assertEquals(listOf(1,2),moved.changedTrailingSlots)
        assertTrue(moved.sameSlotRecordsRegardlessOfOrder)
        assertTrue(moved.reorderedRecordsOnly)
        assertFalse(moved.identicalRawLayout)

        second[20] = 9
        val changed=GdsCalibrationHistoryPreview.compare(p,
            GdsCalibrationHistoryPreview.decode(second,Layout.PER_SLOT_COUNTER,ByteOrder.BIG_ENDIAN)!!)!!
        assertFalse(changed.sameSlotRecordsRegardlessOfOrder)
        assertFalse(changed.reorderedRecordsOnly)
    }

    @Test fun rejectsInventedCounterHashAndSlotIndexesBeforeComparingHistory() {
        val raw = ByteArray(92)
        raw[2] = 1
        raw[6] = 2
        val valid = GdsCalibrationHistoryPreview.decode(raw,
            Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        assertTrue(GdsCalibrationHistoryPreview.isCanonical(valid))
        assertTrue(GdsCalibrationHistoryPreview.compare(valid, valid)!!.identicalRawLayout)

        val forged = listOf(
            valid.copy(payloadSha256 = "0".repeat(64)),
            valid.copy(headerHex = "FFFF"),
            valid.copy(slots = valid.slots.toMutableList().also { it[1] = it[1].copy(index = 1) }),
            valid.copy(slots = valid.slots.toMutableList().also { it[0] = it[0].copy(cvn = 99L) }),
            valid.copy(slots = valid.slots.toMutableList().also { it[0] = it[0].copy(trailingByte = 99) }),
            valid.copy(slots = valid.slots.toMutableList().also { it[0] = it[0].copy(rawBytesHex = "FF".repeat(9)) }),
            valid.copy(slots = valid.slots.toMutableList().also { it[0] = it[0].copy(counter = null) })
        )
        for (invalid in forged) {
            assertFalse(GdsCalibrationHistoryPreview.isCanonical(invalid))
            assertNull(GdsCalibrationHistoryPreview.compare(valid, invalid))
            assertTrue(GdsCalibrationHistoryPreview.repeatedReferences(invalid).isEmpty())
        }
        // Identical 92 bytes with a different operator-selected interpretation
        // form another internally valid preview, never a compatible comparison.
        val other = GdsCalibrationHistoryPreview.decode(raw,
            Layout.GLOBAL_EVENT_COUNT, ByteOrder.BIG_ENDIAN)!!
        assertTrue(GdsCalibrationHistoryPreview.isCanonical(other))
        assertNull(GdsCalibrationHistoryPreview.compare(valid, other))
    }

    @Test fun commonCalReferencesRemainPositionalEvidenceNotFirmwareIdentity() {
        fun slot(number: Int, rawCvn: Int) = byteArrayOf(
            0, 0, 0, number.toByte(), 0, 0, 0, rawCvn.toByte(), 0
        )
        val a = ByteArray(92)
        val b = ByteArray(92)
        slot(42, 1).copyInto(a, 2)   // first slot
        slot(42, 2).copyInto(a, 11)  // repeated CAL, distinct raw CVN
        slot(42, 1).copyInto(b, 20)  // moved to third
        slot(42, 4).copyInto(b, 38)  // moved to fifth, changed CVN
        slot(43, 3).copyInto(b, 47)  // never matched to a different CAL
        val first = GdsCalibrationHistoryPreview.decode(
            a, Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        val second = GdsCalibrationHistoryPreview.decode(
            b, Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        val shared = GdsCalibrationHistoryPreview.sharedReferences(first, second)
        assertEquals(1, shared.size)
        assertEquals(42L, shared.single().calibrationNumber)
        assertEquals(listOf(1, 2), shared.single().firstSlotIndices)
        assertEquals(listOf(3, 5), shared.single().secondSlotIndices)
        assertEquals(listOf(1L, 2L), shared.single().firstRawCvns)
        assertEquals(listOf(1L, 4L), shared.single().secondRawCvns)
        assertTrue(shared.single().rawCvnsDiffer)

        // Same raw records in a different order do not imply a new CVN.
        val reordered = a.copyOf()
        slot(42, 2).copyInto(reordered, 2)
        slot(42, 1).copyInto(reordered, 11)
        val reversed = GdsCalibrationHistoryPreview.decode(
            reordered, Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        assertFalse(GdsCalibrationHistoryPreview.sharedReferences(first, reversed)
            .single().rawCvnsDiffer)

        val incompatible = GdsCalibrationHistoryPreview.decode(
            b, Layout.GLOBAL_EVENT_COUNT, ByteOrder.BIG_ENDIAN)!!
        assertTrue(GdsCalibrationHistoryPreview.sharedReferences(first, incompatible).isEmpty())
        assertTrue(GdsCalibrationHistoryPreview.sharedReferences(
            first, second.copy(payloadSha256 = "0".repeat(64))).isEmpty())
        assertTrue(GdsCalibrationHistoryPreview.sharedReferences(
            first, second.copy(slots = second.slots.reversed())).isEmpty())
        assertTrue(GdsCalibrationHistoryPreview.sharedReferences(
            GdsCalibrationHistoryPreview.decode(
                ByteArray(92), Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!,
            GdsCalibrationHistoryPreview.decode(
                ByteArray(92), Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!).isEmpty())
    }

    @Test fun comparisonRefusesIncompatibleExplicitInterpretations() {
        val bytes = ByteArray(92)
        val big = GdsCalibrationHistoryPreview.decode(bytes,
            Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN)!!
        val little = GdsCalibrationHistoryPreview.decode(bytes,
            Layout.PER_SLOT_COUNTER, ByteOrder.LITTLE_ENDIAN)!!
        val global = GdsCalibrationHistoryPreview.decode(bytes,
            Layout.GLOBAL_EVENT_COUNT, ByteOrder.BIG_ENDIAN)!!
        assertNull(GdsCalibrationHistoryPreview.compare(big, little))
        assertNull(GdsCalibrationHistoryPreview.compare(big, global))
    }

    @Test fun rejectsIncompleteExtraFramedOrMalformedInput() {
        for (hex in listOf("", "00".repeat(91), "00".repeat(93), "0x" + "00".repeat(92),
            "GG" + "00".repeat(91), "00".repeat(92) + " ".repeat(1025))) {
            assertNull(GdsCalibrationHistoryPreview.decodeHex(hex, Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN))
        }
        assertNull(GdsCalibrationHistoryPreview.decode(ByteArray(91), Layout.PER_SLOT_COUNTER, ByteOrder.BIG_ENDIAN))
    }
}
