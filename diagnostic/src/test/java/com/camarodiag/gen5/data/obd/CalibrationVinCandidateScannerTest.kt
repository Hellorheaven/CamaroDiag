package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class CalibrationVinCandidateScannerTest {
    private const val SYNTHETIC_VIN = "1G1FA1RX5R0123456"
    private const val SYNTHETIC_VIN_X = "1G1FA1RXXR0123453"

    @Test fun findsValidAsciiVinAtOriginalOffsetsAndPreservesRepeatedLocations() {
        val dump = ByteArray(640) { 0xFF.toByte() }
        SYNTHETIC_VIN.toByteArray(Charsets.US_ASCII).copyInto(dump, 17)
        SYNTHETIC_VIN.toByteArray(Charsets.US_ASCII).copyInto(dump, 411)
        val original = dump.copyOf()
        val r = CalibrationVinCandidateScanner.inspect(dump)
        assertEquals(listOf(17, 411), r.candidates.map { it.sourceFileOffset })
        assertEquals(listOf(SYNTHETIC_VIN, SYNTHETIC_VIN), r.candidates.map { it.vin })
        assertFalse(r.truncated)
        assertFalse(r.binaryEncodingVerified)
        assertFalse(r.permitsEcuWrite)
        assertFalse(r.allPossibleVinEncodingsScanned)
        assertTrue(r.candidates.all { !it.installedEcuVerified && !it.writeOffsetVerified })
        assertArrayEquals(original, dump)
    }

    @Test fun acceptsIsoCheckDigitXButRejectsIncorrectDigitsAndForbiddenLetters() {
        val cases = listOf(SYNTHETIC_VIN_X, SYNTHETIC_VIN,
            "1G1FA1RXXR0123456", "1G1FA1RX5R01234I6", "1g1FA1RX5R0123456")
        val bytes = ByteArray(512) { 0xFF.toByte() }
        cases.forEachIndexed { index, vin ->
            vin.toByteArray(Charsets.US_ASCII).copyInto(bytes, index * 64)
        }
        val candidates = CalibrationVinCandidateScanner.inspect(bytes).candidates
        assertEquals(listOf(SYNTHETIC_VIN_X, SYNTHETIC_VIN), candidates.map { it.vin })
        assertEquals(listOf(0, 64), candidates.map { it.sourceFileOffset })
    }

    @Test fun shortenedFirmwareDumpKeepsFileOffsetWithoutSyntheticPrefix() {
        val short = ByteArray(3_145_568) { 0xFF.toByte() }
        SYNTHETIC_VIN.toByteArray(Charsets.US_ASCII).copyInto(short, 160)
        val r = CalibrationVinCandidateScanner.inspect(short)
        assertEquals(listOf(160), r.candidates.map { it.sourceFileOffset })
        assertFalse(r.truncated)
    }

    @Test fun numericPaddingThatPassesCheckDigitIsNotReportedAsVin() {
        for (filler in listOf('0', '3')) {
            val padding = ByteArray(4096) { filler.code.toByte() }
            val report = CalibrationVinCandidateScanner.inspect(padding)
            assertTrue(report.candidates.isEmpty())
            assertFalse(report.truncated)
        }
        // Mixed alphabetic-only and numerics-only strings are not a
        // meaningful General Motors WMI / VIN candidate.
        val numeric = "88888888888800000"
        val bytes = ByteArray(80) { 0xFF.toByte() }
        numeric.toByteArray(Charsets.US_ASCII).copyInto(bytes)
        assertTrue(CalibrationVinCandidateScanner.inspect(bytes).candidates.isEmpty())
    }

    @Test fun aShiftedLeadingZeroVinLookalikeIsNotAccepted() {
        // This is a deliberately fictitious 02G WMI with a valid ISO 3779
        // check digit. The checksum by itself cannot establish a GM VIN.
        val fake = "02G12345478901234"
        val bytes = ByteArray(100) { 0xFF.toByte() }
        fake.toByteArray(Charsets.US_ASCII).copyInto(bytes, 41)
        assertTrue(CalibrationVinCandidateScanner.inspect(bytes).candidates.isEmpty())
    }

    @Test fun repeatedCamaro2014VinProducesOnlyDetachedEngineMetadata() {
        val synthetic = "2G1FJ1EJ5E9000001"
        val dump = ByteArray(640) { 0xFF.toByte() }
        synthetic.toByteArray(Charsets.US_ASCII).copyInto(dump, 17)
        assertNull(CalibrationVinCandidateScanner.inspectCamaro2014Engine(dump))
        synthetic.toByteArray(Charsets.US_ASCII).copyInto(dump, 411)
        val evidence = requireNotNull(CalibrationVinCandidateScanner.inspectCamaro2014Engine(dump))
        assertEquals("L99", evidence.engineRpo)
        assertEquals(2, evidence.candidateRecordCount)
        assertFalse(evidence.calibrationApplicationVerified)
        assertFalse(evidence.toString().contains(synthetic))
        "2G1FJ1EJ7E9000002".toByteArray(Charsets.US_ASCII).copyInto(dump, 411)
        assertNull(CalibrationVinCandidateScanner.inspectCamaro2014Engine(dump))
        "2G1F91EE4E9000003".toByteArray(Charsets.US_ASCII).copyInto(dump, 17)
        "2G1F91EE4E9000003".toByteArray(Charsets.US_ASCII).copyInto(dump, 411)
        assertEquals("LS7", CalibrationVinCandidateScanner.inspectCamaro2014Engine(dump)?.engineRpo)
        SYNTHETIC_VIN.toByteArray(Charsets.US_ASCII).copyInto(dump, 411)
        assertNull(CalibrationVinCandidateScanner.inspectCamaro2014Engine(dump))
    }

    @Test fun noGuessFromShortOrNonAsciiDataAndCancellationIsHonored() {
        assertTrue(CalibrationVinCandidateScanner.inspect(ByteArray(16) { 0x41 }).candidates.isEmpty())
        assertTrue(CalibrationVinCandidateScanner.inspect(ByteArray(512) { 0xFF.toByte() }).candidates.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            CalibrationVinCandidateScanner.inspect(ByteArray(0))
        }
        var checks = 0
        assertThrows(CancellationException::class.java) {
            CalibrationVinCandidateScanner.inspect(ByteArray(24576) { 0xFF.toByte() }) {
                if (++checks == 2) throw CancellationException("cancelled")
            }
        }
        assertEquals(2, checks)
    }
}
