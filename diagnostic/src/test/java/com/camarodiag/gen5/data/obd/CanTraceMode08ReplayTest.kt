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
    @Test fun documentedTid02AckRequiresExactRequestAndReply(){
        fun replay(request:String,response:String)=analyze(
            "0.100 1 7E0 Tx d 8 $request",
            "0.200 1 7E8 Rx d 8 $response"
        ).mode08Observations.single()
        val accepted=replay("02 08 02 00 00 00 00 00","02 48 02 00 00 00 00 00")
        assertTrue(accepted.correlated)
        assertEquals("TID_02_ACKNOWLEDGED",accepted.event.reason)
        assertTrue(accepted.wireFormatDocumented)
        assertTrue(replay("03 08 02 00 00 00 00 00","02 48 02 00 00 00 00 00").wireFormatDocumented)
        assertFalse(replay("02 08 03 00 00 00 00 00","02 48 03 00 00 00 00 00").wireFormatDocumented)
        assertEquals(ObdMode08Definition.TidStatus.UNKNOWN,accepted.event.status)
        assertFalse(accepted.executionAuthorized)
        assertFalse(accepted.event.retryAllowed)
        for(invalid in listOf(
            replay("03 08 02 00 00 00 00 00","02 48 02 00 00 00 00 00"),
            replay("02 08 02 00 00 00 00 00","03 48 02 00 00 00 00 00")
        )){
            assertTrue(invalid.correlated)
            assertEquals("TID_02_INVALID_WIRE_FORMAT",invalid.event.reason)
            assertFalse(invalid.executionAuthorized)
        }
    }

    @Test fun unresolvedInventoryOrEvapCannotSupplyTid02OrTid03Nrc(){
        for(previous in listOf("00","01","20")) {
            for(target in listOf("02","03")) {
                val row=analyze(
                    "0.100 1 7E0 Tx d 8 02 08 $previous 00 00 00 00 00",
                    "0.200 1 7E0 Tx d 8 02 08 $target 00 00 00 00 00",
                    "0.300 1 7E8 Rx d 8 03 7F 08 11 00 00 00 00"
                ).mode08Observations.single()
                assertFalse(row.correlated)
                assertNull(row.event.nrc)
                assertEquals("UNCORRELATED_RESPONSE",row.event.reason)
            }
        }
        val completed=analyze(
            "0.100 1 7E0 Tx d 8 02 08 00 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 06 48 00 60 00 00 00 00",
            "0.300 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
            "0.400 1 7E8 Rx d 8 03 7F 08 22 00 00 00 00"
        ).mode08Observations.single()
        assertTrue(completed.correlated)
        assertEquals(0x22,completed.event.nrc)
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
    @Test fun differentAscBusesNeverShareNrcOrIsoTpFragments(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 2 7E8 Rx d 8 03 7F 08 31 00 00 00 00",
            "0.300 1 7E8 Rx d 8 03 7F 08 22 00 00 00 00"
        )
        assertEquals(listOf("1","2","1"),report.frames.map { it.busChannel })
        val row=report.mode08Observations.single()
        assertTrue(row.correlated)
        assertEquals(0x22,row.event.nrc)
        assertEquals("1",row.response?.busChannel)
        assertEquals(1,report.exchanges.single().responses.size)
        val fragmented=analyze(
            "0.100 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 10 09 48 03 AA BB CC DD",
            "0.210 2 7E8 Rx d 4 21 EE FF 01",
            "0.220 1 7E8 Rx d 4 21 11 22 33"
        )
        assertEquals("4803AABBCCDD112233",fragmented.mode08Observations.single().event.rawResponse)
        assertTrue(fragmented.errors.any { it.contains("no matching first frame") })
    }

    @Test fun broadcastsOnlySupersedeRequestsOnTheirOwnBus(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 2 7DF Tx d 8 02 08 03 00 00 00 00 00",
            "0.300 1 7E8 Rx d 8 03 7F 08 22 00 00 00 00"
        )
        assertEquals(0x22,report.mode08Observations.single().event.nrc)
        assertTrue(report.mode08Observations.single().correlated)
    }

    @Test fun csvBusColumnSeparatesIdenticalCanIds(){
        val csv="timestamp,bus,can_id,direction,data\n"+
            "0.1,A,7E0,TX,02 08 02 00 00 00 00 00\n"+
            "0.2,B,7E8,RX,03 7F 08 31 00 00 00 00\n"+
            "0.3,A,7E8,RX,03 7F 08 22 00 00 00 00"
        val report=CanTraceAnalyzer.analyze(csv,"mode08.csv")
        assertEquals(listOf("A","B","A"),report.frames.map { it.busChannel })
        assertEquals(0x22,report.mode08Observations.single().event.nrc)
    }

    @Test fun abandonedMode08CannotSupplyLateNrcAfterInterveningService(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 1 7E0 Tx d 8 02 01 0C 00 00 00 00 00",
            "0.300 1 7E8 Rx d 8 04 41 0C 00 00 00 00 00",
            "0.400 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
            "0.500 1 7E8 Rx d 8 03 7F 08 22 00 00 00 00",
            "0.600 1 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.700 1 7E8 Rx d 8 02 48 02 00 00 00 00 00"
        )
        assertEquals(listOf("SUPERSEDED_BY_REQUEST","UNCORRELATED_RESPONSE","UNCORRELATED_RESPONSE"),
            report.mode08Observations.map { it.event.reason })
        assertTrue(report.mode08Observations.none { it.correlated||it.event.nrc!=null||it.executionAuthorized })
    }

    @Test fun earlierMode08BroadcastPreventsUniquePhysicalAttributionOnSameBusOnly(){
        val report=analyze(
            "0.100 1 7DF Tx d 8 02 08 00 00 00 00 00 00",
            "0.200 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
            "0.300 1 7E8 Rx d 8 03 7F 08 22 00 00 00 00",
            "0.400 2 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.500 2 7E8 Rx d 8 02 48 02 00 00 00 00 00"
        )
        assertEquals(listOf("UNCORRELATED_RESPONSE","TID_02_ACKNOWLEDGED"),
            report.mode08Observations.map { it.event.reason })
        assertFalse(report.mode08Observations.first().correlated)
        assertTrue(report.mode08Observations.last().correlated)
    }

    @Test fun unresolvedChannelDoesNotContaminateAnotherPhysicalEcu(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
            "0.300 1 7E8 Rx d 8 03 7F 08 22 00 00 00 00",
            "0.400 1 7E1 Tx d 8 02 08 02 00 00 00 00 00",
            "0.500 1 7E9 Rx d 8 02 48 02 00 00 00 00 00"
        )
        assertEquals(listOf(false,false,true),report.mode08Observations.map { it.correlated })
        assertEquals("TID_02_ACKNOWLEDGED",report.mode08Observations.last().event.reason)
    }

    @Test fun unsolicitedMode08EnvelopesInvalidateOnlyTheirOwnPhysicalChannel(){
        for(orphan in listOf("03 7F 08 22 00 00 00 00","02 48 03 00 00 00 00 00")){
            val rows=analyze(
                "0.100 1 7E8 Rx d 8 $orphan",
                "0.200 1 7E0 Tx d 8 02 08 03 00 00 00 00 00",
                "0.300 1 7E8 Rx d 8 03 7F 08 31 00 00 00 00",
                "0.400 1 7E1 Tx d 8 02 08 02 00 00 00 00 00",
                "0.500 1 7E9 Rx d 8 02 48 02 00 00 00 00 00",
                "0.600 2 7E0 Tx d 8 02 08 02 00 00 00 00 00",
                "0.700 2 7E8 Rx d 8 02 48 02 00 00 00 00 00"
            ).mode08Observations
            assertEquals(listOf(false,true,true),rows.map { it.correlated })
            assertNull(rows.first().event.nrc)
            assertEquals("UNCORRELATED_RESPONSE",rows.first().event.reason)
        }
    }

    @Test fun lateDuplicateTerminalReplyDoesNotEstablishNewSession(){
        val rows=analyze(
            "0.100 1 18DA10F1x Tx d 8 02 08 02 00 00 00 00 00",
            "0.200 1 18DAF110x Rx d 8 02 48 02 00 00 00 00 00",
            "0.300 1 18DAF110x Rx d 8 02 48 02 00 00 00 00 00",
            "0.400 1 18DA10F1x Tx d 8 02 08 03 00 00 00 00 00",
            "0.500 1 18DAF110x Rx d 8 03 7F 08 22 00 00 00 00"
        ).mode08Observations
        assertEquals(listOf(true,false),rows.map { it.correlated })
        assertNull(rows.last().event.nrc)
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
