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
