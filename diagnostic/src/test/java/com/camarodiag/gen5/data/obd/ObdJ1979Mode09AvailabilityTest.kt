package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdJ1979Mode09AvailabilityTest {
    private val parser = ObdJ1979Mode09Availability

    @Test fun exactFirstAndExtendedPages() {
        val first = requireNotNull(parser.decode("0900", "490080000001"))
        assertEquals(0, first.baseInfoType)
        assertEquals(listOf(1, 32), first.supportedInfoTypes)
        assertTrue(first.hasNextPage)
        val next = requireNotNull(parser.decode("0920", "492080000000"))
        assertEquals(listOf(33), next.supportedInfoTypes)
        assertFalse(next.hasNextPage)
        val last = requireNotNull(parser.decode("09e0", "49e080000000"))
        assertEquals(listOf(225), last.supportedInfoTypes)
        assertFalse(last.hasNextPage)
        assertEquals("09E0", last.requestHex)
        assertEquals("49E080000000", last.responseHex)
    }

    @Test fun rejectsMalformedAndUnrelatedApplicationFrames() {
        for ((request, response) in listOf(
            "0920" to "490080000000", // wrong page echo
            "0921" to "492180000000", // not a support-page request
            "09E0" to "49E000000001", // InfoType 0x100 overflow
            "0920" to "7F0912000000", // negative ECU response
            "0920" to "49208000000",  // truncated
            "0920" to "49208000000000", // extra bytes
            "0920" to "49208000ZZ00",
            "0900" to "4900000001", // wrong bitmap width
            "0100" to "410080000000" // different diagnostic mode
        ))
            assertNull("$request/$response", parser.decode(request, response))
        assertNull(parser.decode("0900", null))
    }

    @Test fun independentReplayRecordsExactTxRx() {
        val result = parser.replay(listOf(
            ObdJ1979Mode09Availability.Observation("0900", "490080000001", "PASSED"),
            ObdJ1979Mode09Availability.Observation("0920", "492080000000", "PASSED")
        ))
        assertEquals("COMPLETE", result.status)
        assertNull(result.reason)
        assertEquals(listOf(1, 32, 33), result.supportedInfoTypes)
        assertEquals(listOf("0900", "0920"), result.pages.map { it.requestHex })
        assertEquals(listOf("490080000001", "492080000000"),
            result.pages.map { it.responseHex })
        assertFalse(result.physicalVehicleVerified)
        assertFalse(result.ecuIdentityVerified)
        assertFalse(result.permitsProgramming)
    }

    @Test fun noFabricatedContinuationOrAbsentEcu() {
        assertEquals("NOT_TESTED", parser.replay(emptyList()).status)
        val incomplete = parser.replay(listOf(
            ObdJ1979Mode09Availability.Observation("0900", "490080000001", "PASSED")
        ))
        assertEquals("PARTIAL", incomplete.status)
        assertEquals("CONTINUATION_NOT_OBSERVED", incomplete.reason)
        assertEquals(listOf(1,32), incomplete.supportedInfoTypes)
        assertEquals("UNAVAILABLE", parser.replay(listOf(
            ObdJ1979Mode09Availability.Observation("0900", null, "TIMEOUT")
        )).status)
    }

    @Test fun rejectsWrongAndDuplicatePages() {
        val first = ObdJ1979Mode09Availability.Observation("0900", "490080000001", "PASSED")
        val other = ObdJ1979Mode09Availability.Observation("0940", "494080000000", "PASSED")
        val duplicate = listOf(first, first)
        assertEquals("INVALID", parser.replay(duplicate).status)
        assertEquals("INVALID", parser.replay(listOf(first, other)).status)
        val completed = ObdJ1979Mode09Availability.Observation("0900", "490080000000", "PASSED")
        assertEquals("INVALID", parser.replay(listOf(completed,
            ObdJ1979Mode09Availability.Observation("0920", "492080000000", "PASSED"))).status)
    }

    @Test fun failedContinuationCannotHideSubsequentPageEvidence() {
        val first = ObdJ1979Mode09Availability.Observation("0900", "490080000001", "PASSED")
        val missing = ObdJ1979Mode09Availability.Observation("0920", null, "TIMEOUT")
        val later = ObdJ1979Mode09Availability.Observation("0940", "494080000000", "PASSED")
        val partial = parser.replay(listOf(first,missing))
        assertEquals("PARTIAL",partial.status)
        assertEquals(listOf(1,32),partial.supportedInfoTypes)
        val invalid = parser.replay(listOf(first,missing,later))
        assertEquals("INVALID",invalid.status)
        assertEquals("PAGE_AFTER_FAILED_CONTINUATION",invalid.reason)
        assertEquals(listOf(1,32),invalid.supportedInfoTypes)
        assertEquals("INVALID",parser.replay(listOf(first,missing,missing)).status)
        assertEquals("INVALID",parser.replay(listOf(
            ObdJ1979Mode09Availability.Observation("0900",null,"TIMEOUT"),first)).status)
    }

    @Test fun callerCannotMutateObservationsOrInventTypes() {
        val report = parser.replay(listOf(
            ObdJ1979Mode09Availability.Observation("0900", "490080000000", "PASSED")))
        try {
            @Suppress("UNCHECKED_CAST")
            (report.supportedInfoTypes as MutableList<Int>).clear()
            fail("Mode 09 observations unexpectedly mutable")
        } catch (_: UnsupportedOperationException) {}
        try {
            @Suppress("UNCHECKED_CAST")
            (report.pages as MutableList<ObdJ1979Mode09Availability.Page>).clear()
            fail("Mode 09 pages unexpectedly mutable")
        } catch (_: UnsupportedOperationException) {}
        assertEquals(listOf(1), report.supportedInfoTypes)
    }

    @Test fun availabilityNeverRepresentsHardwareQualification() {
        val report = parser.replay(listOf(
            ObdJ1979Mode09Availability.Observation("0900", "490080000000", "PASSED")))
        assertEquals("COMPLETE", report.status)
        assertFalse(report.physicalVehicleVerified)
        assertFalse(report.permitsProgramming)
    }
}
