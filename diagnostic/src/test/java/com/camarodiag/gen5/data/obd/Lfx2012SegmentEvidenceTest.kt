package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class Lfx2012SegmentEvidenceTest {
    private val markerA = listOf("12639121", "12649183", "12639126",
        "12649180", "12650587", "12648907")
    private val markerB = listOf("12639121", "12649183", "12645286",
        "12655337", "12650588", "12648907")

    private fun image(short: Boolean, variantB: Boolean): ByteArray {
        val shift = if (short) 160 else 0
        val bytes = ByteArray(3_145_728 - shift)
        val markers = if (variantB) markerB else markerA
        Lfx2012SegmentEvidence.windows.forEachIndexed { index, window ->
            // The six IDs are present in source BINs, but the OS ID is
            // stored at 0xCB010 rather than in the OS segment header.
            markers[index].encodeToByteArray().copyInto(bytes,
                (if (index == Lfx2012SegmentEvidence.windows.lastIndex)
                    0xCB010 else window.logicalStart + 16) - shift)
        }
        return bytes
    }

    @Test fun identicalSegmentsDoNotMeanIdenticalSourceOrAReflash() {
        val left = image(short = true, variantB = false)
        val right = left.copyOf()
        right[1_000] = 0x7F
        val result = Lfx2012SegmentEvidence.compare(left, right)!!
        assertEquals(160, result.sourcePrefixMissingBytes)
        assertEquals("2012_CAL_A", result.sourceVariantA)
        assertEquals("2012_CAL_A", result.sourceVariantB)
        assertEquals(1, result.precalibrationDifferentBytes)
        assertEquals(15, result.experimentalWindowComparedBytes)
        assertEquals(0, result.experimentalWindowDifferentBytes)
        assertTrue(result.namedRegionsIdentical)
        assertFalse(result.rawFilesIdentical)
        assertFalse(result.permitsEcuWrite)
        assertFalse(result.firmwareRevisionOrderKnown)
        assertFalse(result.ecuHardwareVerified)
    }

    @Test fun eachKnownRegionCountsItsOwnChanges() {
        val left = image(short = true, variantB = true)
        val right = left.copyOf()
        right[131_080 - 160] = 1 // System
        right[150_000 - 160] = 2 // Fuel
        right[163_700 - 160] = 3 // Speedo
        right[180_000 - 160] = 4 // EngineDiag
        right[300_000 - 160] = 5 // Engine
        right[550_000 - 160] = 6 // OS
        val r = Lfx2012SegmentEvidence.compare(left, right)!!
        assertEquals(listOf("System", "Fuel", "Speedo", "EngineDiag", "Engine", "OS"),
            r.namedSegments.map { it.segment })
        assertEquals(List(6) { 1 }, r.namedSegments.map { it.changedBytes })
        assertEquals(0, r.precalibrationDifferentBytes)
        assertFalse(r.namedRegionsIdentical)
    }

    @Test fun equallySizedE39CandidateWindowsAreComparedWithoutInferringFlexFuel() {
        for (short in listOf(false,true)) {
            val left=image(short=short,variantB=false)
            val right=left.copyOf()
            val shift=if(short)160 else 0
            right[0x48329-shift]=1
            right[0x48318-shift]=2 // adjacent to candidate region, not within it
            val comparison=Lfx2012SegmentEvidence.compare(left,right)!!
            assertEquals(15,comparison.experimentalWindowComparedBytes)
            assertEquals(1,comparison.experimentalWindowDifferentBytes)
            assertEquals(2,comparison.namedSegments.single{it.segment=="Engine"}.changedBytes)
            assertFalse(comparison.permitsEcuWrite)
        }
    }

    @Test fun recognizesSeparateKnownCalibrationSetsWithoutAssumingOrder() {
        val left = image(short = true, variantB = false)
        val right = image(short = true, variantB = true)
        val r = Lfx2012SegmentEvidence.compare(left, right)!!
        assertEquals("2012_CAL_A", r.sourceVariantA)
        assertEquals("2012_CAL_B", r.sourceVariantB)
        assertTrue(r.namedSegments.filter { it.segment in setOf("Speedo", "EngineDiag", "Engine") }
            .all { it.changedBytes > 0 })
        assertEquals(0, r.namedSegments.filter { it.segment in setOf("OS", "System", "Fuel") }
            .sumOf { it.changedBytes })
    }

    @Test fun fullAndShortKnown2012SourcesCompareOnlyPhysicalOverlap() {
        val full = image(short = false, variantB = false)
        val short = full.copyOfRange(160, full.size)
        val result = Lfx2012SegmentEvidence.compareCrossLength(full,short)!!
        assertEquals(3_145_728, result.referenceSize)
        assertEquals(3_145_568, result.candidateSize)
        assertEquals(0, result.referenceMissingPrefixBytes)
        assertEquals(160, result.candidateMissingPrefixBytes)
        assertEquals(160, result.commonLogicalStart)
        assertEquals(3_145_568, result.comparedLogicalBytes)
        assertEquals(15, result.experimentalWindowComparedBytes)
        assertEquals(0, result.experimentalWindowDifferentBytes)
        assertEquals(0, result.precalibrationDifferentBytes)
        assertTrue(result.namedRegionsIdentical)
        assertFalse(result.rawFilesIdentical)
        assertFalse(result.missingBytesReconstructed)
        assertFalse(result.compatibleForProgramming)
        assertNull(Lfx2012SegmentEvidence.compare(full,short))
        assertNull(Lfx2012SegmentEvidence.compareCrossLength(full,full))
    }

    @Test fun experimentalFlexFuelByteWindowsAreCountedButNeverAssignedSemantics() {
        val full = image(short=false,variantB=false)
        val short = full.copyOfRange(160,full.size)
        // 2012 candidate sensor/activation positions and one ordinary Engine
        // byte are distinct comparisons; no observed byte defines E85 on/off.
        short[0x48328 - 160] = 1
        short[0x4831F - 160] = 8
        short[0x48320 - 160] = 3
        val report = Lfx2012SegmentEvidence.compareCrossLength(full,short)!!
        assertEquals(15, report.experimentalWindowComparedBytes)
        assertEquals(2, report.experimentalWindowDifferentBytes)
        assertEquals(3, report.namedSegments.single{it.segment=="Engine"}.changedBytes)
        assertFalse(report.compatibleForProgramming)
        assertFalse(report.knownFirmwareRevisionOrder)
        assertFalse(report.rawFilesIdentical)
    }

    @Test fun crossLengthComparisonCountsChangedCalibrationAndPrecalibrationBytes() {
        val full = image(short = false, variantB = false)
        val short = full.copyOfRange(160,full.size)
        short[900 - 160] = 1
        short[180_000 - 160] = 2
        val report = Lfx2012SegmentEvidence.compareCrossLength(short,full)!!
        assertEquals(160,report.referenceMissingPrefixBytes)
        assertEquals(0,report.candidateMissingPrefixBytes)
        assertEquals(1,report.precalibrationDifferentBytes)
        assertEquals(1,report.namedSegments.single{it.segment=="EngineDiag"}.changedBytes)
        assertFalse(report.namedRegionsIdentical)
        assertFalse(report.rawFilesIdentical)
        short[131_072 - 160 + 16] = 'X'.code.toByte()
        assertNull(Lfx2012SegmentEvidence.compareCrossLength(full,short))
    }

    @Test fun unknownMarkersOrMixedSourceSizesCannotBeClassified() {
        val short = image(short = true, variantB = false)
        val full = image(short = false, variantB = false)
        assertNull(Lfx2012SegmentEvidence.compare(short, full))
        assertTrue(Lfx2012SegmentEvidence.compare(short, short)!!.rawFilesIdentical)
        short[131_072 - 160 + 16] = '0'.code.toByte()
        assertNull(Lfx2012SegmentEvidence.compare(short, short))
        assertNull(Lfx2012SegmentEvidence.compare(ByteArray(64), ByteArray(64)))
    }
}
