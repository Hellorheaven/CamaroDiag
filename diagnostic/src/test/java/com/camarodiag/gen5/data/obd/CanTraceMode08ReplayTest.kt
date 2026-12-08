package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class CanTraceMode08ReplayTest {
    private fun analyze(vararg rows:String)=CanTraceAnalyzer.analyze(
        rows.joinToString("\n"),"mode08.asc")
    @Test fun physicalCaptureRetainsPendingAndTerminalNrcSeparately(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 03 7F 08 78 00 00 00 00",
            "0.300 1 7E8 Rx d 8 03 7F 08 22 00 00 00 00",
            "0.400 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
            "0.500 1 7E8 Rx d 8 03 7F 08 31 00 00 00 00"
        )
        val events=report.mode08Observations
        assertEquals(listOf(0x78,0x22,0x31),events.map { it.event.nrc })
        assertEquals(listOf(2,2,3),events.map { it.event.tid })
        assertEquals("7F0831",events.last().event.rawResponse)
        assertEquals(ObdMode08Definition.TidStatus.SPEC_INCOMPLETE,events.last().event.status)
        assertTrue(events.all { it.correlated&&!it.executionAuthorized&&!it.event.retryAllowed })
        assertEquals(listOf(3,0x7f,8,0x31,0,0,0,0),report.frames.last().data)
    }
    @Test fun positiveEnvelopeIsNotAnExecutionOrSupportProof(){
        val report=analyze(
            "0.100 1 18DA10F1x Tx d 8 02 08 03 00 00 00 00 00",
            "0.200 1 18DAF110x Rx d 8 03 48 03 AA 00 00 00 00"
        )
        val row=report.mode08Observations.single()
        assertTrue(row.correlated)
        assertEquals("POSITIVE_ENVELOPE_OBSERVED",row.event.reason)
        assertEquals("4803AA",row.event.rawResponse)
        assertEquals(ObdMode08Definition.TidStatus.UNKNOWN,row.event.status)
        assertFalse(row.executionAuthorized)
    }
    @Test fun ambiguousAndForeignRepliesCannotAssignNrcToTid(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
            "0.300 1 7E9 Rx d 8 03 7F 08 31 00 00 00 00",
            "0.400 1 7E8 Rx d 8 04 7F 08 13 AA 00 00 00"
        )
        assertEquals(listOf("SUPERSEDED_BY_REQUEST","UNCORRELATED_RESPONSE"),
            report.mode08Observations.map { it.event.reason })
        assertTrue(report.mode08Observations.none { it.correlated||it.event.nrc!=null })
    }
    @Test fun reassembledMultiFrameResponseRetainsUnknownManufacturerBytes(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 10 09 48 03 AA BB CC DD",
            "0.210 1 7E0 Tx d 8 30 00 00 00 00 00 00 00",
            "0.220 1 7E8 Rx d 4 21 EE FF 01"
        )
        val row=report.mode08Observations.single()
        assertTrue(row.correlated)
        assertEquals("4803AABBCCDDEEFF01",row.event.rawResponse)
        assertEquals(4,report.frames.size)
        assertEquals(listOf(0x10,9,0x48,3,0xaa,0xbb,0xcc,0xdd),report.frames[1].data)
        assertFalse(row.executionAuthorized)
    }
    @Test fun broadcastCannotSupplyNrcForAnOutstandingPhysicalRequest(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 1 7DF Tx d 8 02 08 03 00 00 00 00 00",
            "0.300 1 7E8 Rx d 8 03 7F 08 11 00 00 00 00"
        )
        val row=report.mode08Observations.single()
        assertEquals("SUPERSEDED_BY_BROADCAST",row.event.reason)
        assertNull(row.event.nrc)
        assertFalse(row.correlated)
    }
    @Test fun functionalAndUnknownDirectionDoNotBecomePhysicalEvidence(){
        val functional=analyze(
            "0.100 1 7DF Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 03 7F 08 11 00 00 00 00"
        )
        assertTrue(functional.mode08Observations.isEmpty())
        val elm=CanTraceAnalyzer.analyze("7E0 8 02 08 02 00 00 00 00 00\n7E8 8 03 7F 08 11 00 00 00 00","trace.log")
        assertTrue(elm.mode08Observations.isEmpty())
        assertEquals(2,elm.frames.size)
    }
}
