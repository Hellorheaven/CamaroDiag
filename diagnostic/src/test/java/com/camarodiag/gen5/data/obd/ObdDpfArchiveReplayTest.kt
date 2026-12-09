package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdDpfArchiveReplayTest {
    private val vin="1G1FA1RXXR0123456"
    private val source="7E8"
    private val vinPdu="7E8 490201"+vin.map { "%02X".format(it.code) }.joinToString("")
    private val support="7E8 480040000000"
    // 0D is the only supported Mode 01 PID.
    private val pidPage="7E8 410000080000"
    private val speed="7E8 410D00"

    private fun replay(first:String?="NO DATA",readFirst:String?="NO DATA",
        recordedFirst:String?=first,recordedReadFirst:String?=readFirst,
        extraLog:List<String> = emptyList()):
        ObdMode08Definition.DpfComparisonSnapshot {
        val log=mutableListOf("> ATDPN -> A6","> 0100 -> $pidPage","> 0902 -> $vinPdu")
        first?.let { log+="> 0800 -> $it" }
        log+="> 0800 -> $support"
        readFirst?.let { log+="> 010D -> $it" }
        log+="> 010D -> $speed"
        log+=extraLog
        val pdu=listOf(0x48,0,0x40,0,0,0)
        val page=ObdMode08Page(0,"0800",support,listOf(pdu),mapOf(source to pdu),
            listOfNotNull(recordedFirst,support))
        val mode=ObdMode08Inventory(setOf(2),true,listOf(page),null,mapOf(source to setOf(2)))
        val identity=ObdMode09IdentityEvidence(recordsByResponder=mapOf(source to listOf(vin)),
            physicalResponse=vinPdu,physicalAttributionIncomplete=false)
        val read=ObdMode01Read(0x0D,speed,listOf(ObdMode01Observation(source,listOf(0),true,1,1)),
            listOfNotNull(recordedReadFirst,speed))
        return ObdDpfArchiveReplay.replay(vin,null,6,log,identity,mapOf(source to setOf(0x0D)),mode,listOf(read))
    }
    @Test fun directAddressedPdusAndExplicitNoDataRetriesReplay() {
        for(snapshot in listOf(replay(),replay(null,null))){
            assertEquals(vin,snapshot.vin)
            assertEquals("ELM:6",snapshot.transportScope)
            assertEquals("ADVERTISED",snapshot.byResponder.getValue(source).support)
            assertEquals(0,snapshot.byResponder.getValue(source).speedKmh)
            assertFalse(snapshot.byResponder.getValue(source).activationAuthorized)
        }
    }
    @Test fun rawLogCannotHideAdditionalDpfRequests() {
        for (extra in listOf("> 0151 -> 7E8 415104","> 018B -> NO DATA",
            "> 010D -> 7E8 410D01","> 010C -> 7E8 410C0000")) {
            assertThrows(IllegalArgumentException::class.java) { replay(extraLog=listOf(extra)) }
        }
        // Unrelated read-only diagnostic records do not become DPF evidence.
        assertEquals(0,replay(extraLog=listOf("> 0105 -> 7E8 41055A")).byResponder.getValue(source).speedKmh)
    }
    @Test fun retryCannotEraseContradictoryOrUnrecordedEvidence(){
        for(bad in listOf("7E8 7F0822","7E8 480080000000","CAN ERROR")){
            assertThrows(IllegalArgumentException::class.java){replay(first=bad)}
        }
        for(bad in listOf("7E8 7F0122","7E8 410D01","CAN ERROR")){
            assertThrows(IllegalArgumentException::class.java){replay(readFirst=bad)}
        }
        assertThrows(IllegalArgumentException::class.java){replay(recordedFirst=null)}
        assertThrows(IllegalArgumentException::class.java){replay(recordedReadFirst=null)}
    }
}
