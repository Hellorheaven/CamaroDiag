package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GmlanFlexFuelCandidateReadTest {
    private val vin="2G1FA1E3XC0000001"
    private fun bytes(vararg v:Int)=v.map(Int::toByte).toByteArray()
    private inner class Wire:UdsPayloadTransport {
        val requests=mutableListOf<List<Int>>()
        var pending=false
        var wrongOs=false
        var wrongEcho=false
        var oversized=false
        var changedFinalVin=false
        var vinReads=0
        override suspend fun exchange(payload:ByteArray, timeoutMs:Long):ByteArray {
            val p=payload.map{it.toInt() and 255}
            requests.add(p)
            return when(p) {
                listOf(0x1A,0x90) -> {
                    vinReads++
                    bytes(0x5A,0x90)+(if(changedFinalVin&&vinReads>2) vin.dropLast(1)+"2" else vin).toByteArray(Charsets.US_ASCII)
                }
                listOf(0x1A,0xC1) -> {
                    val os=if(wrongOs) 12648908 else 12648907
                    bytes(0x5A,0xC1,os ushr 24,os ushr 16,os ushr 8,os)
                }
                listOf(0x22,0x20,0xA3) -> when {
                    pending -> bytes(0x7F,0x22,0x78)
                    oversized -> bytes(0x62,0x20,0xA3,90,0)
                    wrongEcho -> bytes(0x62,0x20,0xA4,90)
                    else -> bytes(0x62,0x20,0xA3,90)
                }
                listOf(0x22,0x4D,0x04) -> bytes(0x7F,0x22,0x31)
                else -> error("Unexpected request")
            }
        }
        override suspend fun observeRead(payload:ByteArray,timeoutMs:Long)=exchange(payload,timeoutMs)
        override suspend fun sendOnly(payload:ByteArray,timeoutMs:Long) { error("No send-only service") }
        fun client()=UdsClient(this,UdsAccessPolicy.readOnly(GmlanFlexFuelCandidateRead.readDids),5000)
    }
    @Test fun exactOsAndEchoDoNotEstablishSemanticsOrWritePermission()=runBlocking {
        val wire=Wire()
        val r=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
        assertTrue(r.finalIdentityMatched)
        assertFalse(r.permitsWriting)
        assertFalse(r.parameterSemanticsVerified)
        assertEquals("5A",r.observations.first().bytesHex)
        assertEquals(0x31,r.observations.last().negativeCode)
        assertEquals(10,wire.requests.size)
        assertTrue(wire.requests.all { it.first() in setOf(0x1A,0x22) })
    }
    @Test fun pendingOrWrongEchoStopsBeforeSecondRequest()=runBlocking {
        for(wire in listOf(Wire().apply{pending=true},Wire().apply{wrongEcho=true},Wire().apply{oversized=true})) {
            val r=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
            assertTrue(r.stoppedOnUnresolvedResponse)
            assertFalse(r.finalIdentityMatched)
            assertEquals(5,wire.requests.size)
            assertEquals(1,r.observations.size)
        }
    }
    @Test fun runtimeProjectionPreservesQuantizationAndSaturation()=runBlocking {
        val subject=GmlanFlexFuelCandidateRead
        val report=subject.acquire(Wire().client(),vin){}
        assertEquals(718..725,subject.referenceSourceRange(report))
        assertNull(subject.referenceSourceRange(report.copy(finalIdentityMatched=false)))
        assertNull(subject.referenceSourceRange(report.copy(osid=12648908L)))
        assertNull(subject.referenceSourceRange(report.copy(observations=report.observations.drop(1))))
        var next=0
        for(code in 0..255) {
            val row=report.observations.first().copy(bytesHex=code.toString(16).padStart(2,'0'))
            val range=requireNotNull(subject.referenceSourceRange(report.copy(observations=listOf(row))))
            assertEquals(next,range.first)
            for(raw in range) assertEquals(code,minOf(255,raw*256/2040))
            next=range.last+1
        }
        assertEquals(65536,next)
    }
    @Test fun wrongOsOrChangedVinCannotProduceCompletedReport()=runBlocking {
        val wrong=Wire().apply{wrongOs=true}
        assertTrue(runCatching{GmlanFlexFuelCandidateRead.acquire(wrong.client(),vin){}}.isFailure)
        assertEquals(4,wrong.requests.size)
        val changed=Wire().apply{changedFinalVin=true}
        assertTrue(runCatching{GmlanFlexFuelCandidateRead.acquire(changed.client(),vin){}}.isFailure)
    }
}
