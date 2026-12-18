package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class CalibrationVinResidualComparerTest {
    private const val A = "1G1FA1RX5R0123456"
    private const val B = "1G1FA1RXXR0123453"

    @Test fun onlyCorroboratedCandidateOffsetsAreSeparatedFromOtherChanges() {
        val before = ByteArray(512) { 0xFF.toByte() }
        A.toByteArray(Charsets.US_ASCII).copyInto(before, 128)
        val after = before.copyOf()
        B.toByteArray(Charsets.US_ASCII).copyInto(after, 128)
        after[430] = 0x01
        val original = before.copyOf()
        val changed = after.copyOf()
        val report = requireNotNull(CalibrationVinResidualComparer.compare(before, after))
        assertEquals(512, report.fileSizeBytes)
        assertEquals(listOf(128), report.commonCandidateOffsets)
        assertEquals(1, report.remainingDifferentBytes)
        assertTrue(report.candidateVinDifferentBytes > 0)
        assertEquals(report.rawDifferentBytes,
            report.candidateVinDifferentBytes + report.remainingDifferentBytes)
        assertFalse(report.rawIdentical)
        assertFalse(report.compatibleForProgramming)
        assertFalse(report.confirmedVinField)
        assertArrayEquals(original, before)
        assertArrayEquals(changed, after)
    }

    @Test fun relocatedOrUnqualifiedVinCandidatesAreNeverSilentlyMasked() {
        val reference = ByteArray(512) { 0xFF.toByte() }
        val relocated = reference.copyOf()
        A.toByteArray(Charsets.US_ASCII).copyInto(reference, 20)
        B.toByteArray(Charsets.US_ASCII).copyInto(relocated, 80)
        val report = requireNotNull(CalibrationVinResidualComparer.compare(reference, relocated))
        assertTrue(report.commonCandidateOffsets.isEmpty())
        assertEquals(0, report.candidateVinDifferentBytes)
        assertEquals(report.rawDifferentBytes, report.remainingDifferentBytes)
    }

    @Test fun verifiedLfx2012CrossSizeResidualExcludesOnlyAlignedGmVinCandidateBytes() {
        val full = ByteArray(3_145_728)
        for ((offset,id) in listOf(
            0x20010 to "12639121",0x24010 to "12649183",
            0x27810 to "12639126",0x28010 to "12649180",
            0x38010 to "12650587",0xCB010 to "12648907"
        )) id.toByteArray(Charsets.US_ASCII).copyInto(full,offset)
        val a = "2G1FA1E31C0000001"
        val b = "2G1FA1E33C0000002"
        a.toByteArray(Charsets.US_ASCII).copyInto(full,115_844)
        val short = full.copyOfRange(160,full.size)
        b.toByteArray(Charsets.US_ASCII).copyInto(short,115_844-160)
        short[900-160] = 0x33
        val report = CalibrationVinResidualComparer.compareCrossLength2012(full,short)!!
        assertEquals(listOf(115_844),report.commonCandidateLogicalOffsets)
        assertEquals(3_145_568,report.comparedLogicalBytes)
        assertEquals(2,report.candidateVinDifferentBytes)
        assertEquals(1,report.remainingDifferentBytes)
        assertEquals(3,report.rawDifferentBytes)
        val segment = Lfx2012SegmentEvidence.compareCrossLength(full,short)!!
        assertEquals(segment.precalibrationDifferentBytes +
            segment.namedSegments.sumOf { it.changedBytes },report.rawDifferentBytes)
        assertFalse(report.rawFilesIdentical)
        assertFalse(report.confirmedVinStorageFields)
        assertFalse(report.compatibleForProgramming)
        assertNull(CalibrationVinResidualComparer.compare(full,short))

        // Without exact known segment marker agreement, do not align sizes.
        short[0x20010-160] = 0
        assertNull(CalibrationVinResidualComparer.compareCrossLength2012(full,short))
    }

    @Test fun neverGuessesMissingPrefixForDifferentLengthDumps() {
        val reference = ByteArray(1024)
        val short = ByteArray(864)
        assertNull(CalibrationVinResidualComparer.compare(reference, short))
        assertNull(CalibrationVinResidualComparer.compare(short, reference))
        assertThrows(IllegalArgumentException::class.java) {
            CalibrationVinCandidateScanner.inspect(ByteArray(0))
        }
    }

    @Test fun identicalRawInputRemainsIdenticalAndCancellationStops() {
        val data = ByteArray(16384) { 0xFF.toByte() }
        val report = requireNotNull(CalibrationVinResidualComparer.compare(data, data.copyOf()))
        assertTrue(report.rawIdentical)
        assertEquals(0, report.candidateVinDifferentBytes)
        assertEquals(0, report.remainingDifferentBytes)
        var calls = 0
        assertThrows(CancellationException::class.java) {
            CalibrationVinResidualComparer.compare(data, data) {
                if (++calls == 3) throw CancellationException("cancelled")
            }
        }
        assertEquals(3, calls)
    }
}
