package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class Lfx2012CalibrationReferenceMatchTest {
    private val os = 12648907L
    private val a = listOf("12639121", "12649183", "12639126", "12649180", "12650587")
    private val b = listOf("12639121", "12649183", "12645286", "12655337", "12650588")
    private fun cvns(vararg values: Int) = values.map { it.toString(16).uppercase().padStart(8, '0') }
    private val ac = cvns(43842, 8051, 51791, 24872, 4728)
    private val bc = cvns(43842, 8051, 8259, 14511, 32453)

    @Test fun matchesBothKnownIndependentInventoriesWithoutPairingByIndex() {
        val x = Lfx2012CalibrationReferenceMatch.compareInventories(os, a.reversed(), ac)
        val y = Lfx2012CalibrationReferenceMatch.compareInventories(os, b + os.toString(), bc + cvns(32270))
        assertEquals(Lfx2012CalibrationReferenceMatch.Finding.KNOWN_CAL_AND_CVN_INVENTORIES, x.finding)
        assertEquals(Lfx2012CalibrationReferenceMatch.Variant.A, x.variant)
        assertEquals("12649180", x.engineDiagCalId)
        assertEquals(Lfx2012CalibrationReferenceMatch.Finding.KNOWN_CAL_AND_CVN_INVENTORIES, y.finding)
        assertEquals(Lfx2012CalibrationReferenceMatch.Variant.B, y.variant)
        assertEquals("12650588", y.engineCalId)
        assertFalse(x.ecuWriteAuthorized)
        assertFalse(y.hardwareVerified)
        assertFalse(y.flexFuelStateVerified)
    }

    @Test fun rejectsOtherOsPartialAndMixedSets() {
        val match = Lfx2012CalibrationReferenceMatch
        assertEquals(Lfx2012CalibrationReferenceMatch.Finding.OTHER_OS, match.compareInventories(12655008L, a, ac).finding)
        assertEquals(Lfx2012CalibrationReferenceMatch.Finding.INCOMPLETE_OR_UNSUPPORTED_INVENTORY, match.compareInventories(os, a.dropLast(1), ac.dropLast(1)).finding)
        assertEquals(Lfx2012CalibrationReferenceMatch.Finding.UNKNOWN_CALIBRATION_SET, match.compareInventories(os, a.dropLast(1) + b.last(), ac).finding)
        assertEquals(Lfx2012CalibrationReferenceMatch.Finding.UNKNOWN_CALIBRATION_SET, match.compareInventories(os, a.dropLast(1) + a.first(), ac).finding)
    }

    @Test fun differentCvnIsNotSilentlyTruncatedOrAccepted() {
        val x = Lfx2012CalibrationReferenceMatch.compareInventories(os, a, ac.dropLast(1) + "ABCD1278")
        assertEquals(Lfx2012CalibrationReferenceMatch.Finding.KNOWN_CAL_IDS_DIFFERENT_CVN_INVENTORY, x.finding)
        assertFalse(x.ecuWriteAuthorized)
        assertEquals(Lfx2012CalibrationReferenceMatch.Finding.IDENTITY_UNAVAILABLE_OR_DIFFERENT,
            Lfx2012CalibrationReferenceMatch.compare(null, null).finding)
    }
}
