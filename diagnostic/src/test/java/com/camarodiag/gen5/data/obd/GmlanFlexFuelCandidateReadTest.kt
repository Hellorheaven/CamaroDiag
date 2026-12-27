package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class GmlanFlexFuelCandidateReadTest {
    private val vin="2G1FA1E3XC0000001"
    private fun bytes(vararg v:Int)=v.map(Int::toByte).toByteArray()
    private inner class Wire(
        private val requestId:Int=0x7E0,
        private val responseId:Int=0x7E8,
        private val extended:Boolean?=false
    ):UdsPayloadTransport {
        override val physicalRequestCanId:Int? get()=requestId
        override val physicalResponseCanId:Int? get()=responseId
        override val physicalCanIdExtended:Boolean? get()=extended
        val requests=mutableListOf<List<Int>>()
        var pending=false
        var wrongOs=false
        var wrongEcho=false
        var oversized=false
        var vat4d04Positive=false
        var changedFinalVin=false
        var vinReads=0
        var bootSupport=false
        var bootMode=0
        var bootCalls=0
        var bootTimeout=false
        var didTimeout=false
        var finalVinTimeout=false
        private suspend fun timedOutReply():ByteArray = withTimeout(1L) { awaitCancellation() }
        override val supportsE39BootPartRead get()=bootSupport
        override suspend fun observeE39BootPartRead(expectedVin:String,timeoutMs:Long):ByteArray {
            check(bootSupport&&expectedVin==vin)
            requests.add(listOf(0x1A,0xC0))
            bootCalls++
            if(bootTimeout) return timedOutReply()
            return when(bootMode) {
                2 -> if(bootCalls==1) bytes(0x7F,0x1A,0x31)
                    else bytes(0x5A,0xC0,0,0xC0,0xC0,0xDE)
                3 -> bytes(0x7F,0x1A,0x78)
                4 -> bytes(0x5A,0xC1,0,0xC0,0xC0,0xDE)
                6 -> bytes(0x5A,0xC0,0,0,0,0)
                7 -> bytes(0x5A,0xC0,0xFF,0xFF,0xFF,0xFF)
                else -> bytes(0x5A,0xC0,0,0xC0,0xC0,if(bootMode==1||(bootMode==5&&bootCalls==2))0xDF else 0xDE)
            }
        }
        override suspend fun exchange(payload:ByteArray, timeoutMs:Long):ByteArray {
            val p=payload.map{it.toInt() and 255}
            requests.add(p)
            return when(p) {
                listOf(0x1A,0x90) -> {
                    vinReads++
                    if(finalVinTimeout && vinReads>2) return timedOutReply()
                    bytes(0x5A,0x90)+(if(changedFinalVin&&vinReads>2) vin.dropLast(1)+"2" else vin).toByteArray(Charsets.US_ASCII)
                }
                listOf(0x1A,0xC1) -> {
                    val os=if(wrongOs) 12648908 else 12648907
                    bytes(0x5A,0xC1,os ushr 24,os ushr 16,os ushr 8,os)
                }
                listOf(0x22,0x20,0xA3) -> {
                    if(didTimeout) return timedOutReply()
                    when {
                    pending -> bytes(0x7F,0x22,0x78)
                    oversized -> bytes(0x62,0x20,0xA3,90,0)
                    wrongEcho -> bytes(0x62,0x20,0xA4,90)
                    else -> bytes(0x62,0x20,0xA3,90)
                    }
                }
                listOf(0x22,0x4D,0x04) -> if(vat4d04Positive) bytes(0x62,0x4D,0x04,0x11,0x22,0x33) else bytes(0x7F,0x22,0x31)
                else -> error("Unexpected request")
            }
        }
        override suspend fun observeRead(payload:ByteArray,timeoutMs:Long)=exchange(payload,timeoutMs)
        override suspend fun sendOnly(payload:ByteArray,timeoutMs:Long) { error("No send-only service") }
        fun client()=UdsClient(this,UdsAccessPolicy.readOnly(GmlanFlexFuelCandidateRead.readDids),5000)
    }
    @Test fun reportRetainsExplicitAcquisitionTimestamp() {
        val report=GmlanFlexFuelCandidateRead.Report(
            vin="1G1FA1RX0C0000001",osid=12648907L,observations=emptyList(),
            finalIdentityMatched=false,stoppedOnUnresolvedResponse=true,
            capturedAtEpochMillis=1_797_000_000_000L,
            requestCanId=0x7E0,responseCanId=0x7E8,protocolNumber=33)
        assertEquals(1_797_000_000_000L,report.capturedAtEpochMillis)
        assertEquals(0x7E0,report.requestCanId)
        assertEquals(0x7E8,report.responseCanId)
        assertEquals(33,report.protocolNumber)
    }

    @Test fun exactOsAndEchoDoNotEstablishSemanticsOrWritePermission()=runBlocking {
        val wire=Wire()
        val r=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
        assertTrue(r.finalIdentityMatched)
        assertEquals(0x7E0,r.requestCanId)
        assertEquals(0x7E8,r.responseCanId)
        assertEquals(false,r.extendedCanId)
        assertFalse(r.permitsWriting)
        assertFalse(r.parameterSemanticsVerified)
        assertEquals("5A",r.observations.first().bytesHex)
        assertEquals(0x31,r.observations.last().negativeCode)
        assertEquals(listOf("2220A3","224D04"),r.observations.map { it.requestHex })
        assertEquals(listOf("6220A390","7F2231"),r.observations.map { it.responseHex })
        assertEquals(10,wire.requests.size)
        assertFalse(r.bootPartTransportAvailable)
        assertNull(r.bootPartMatchesReference)
        assertEquals(GmlanFlexFuelCandidateRead.MemoryReadDisposition.NOT_ATTEMPTED_NO_VERIFIED_ECU_ADDRESS_MAP,
            r.memoryReadDisposition)
        assertTrue(wire.requests.all { it.first() in setOf(0x1A,0x22) })
    }
    @Test fun reportPreservesExtendedPhysicalCanEndpointWithoutGuessingProtocol()=runBlocking {
        val wire=Wire(requestId=0x18DA10F1,responseId=0x18DAF110,extended=true)
        val report=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
        assertTrue(report.finalIdentityMatched)
        assertEquals(0x18DA10F1,report.requestCanId)
        assertEquals(0x18DAF110,report.responseCanId)
        assertEquals(true,report.extendedCanId)
        assertNull(report.protocolNumber)
    }

    @Test fun vatCandidatePositiveReplyPreservesUnknownWidthWithoutAssigningSemantics()=runBlocking {
        val wire=Wire().apply{vat4d04Positive=true}
        val report=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
        val row=report.observations.single { it.did==0x4D04 }
        assertEquals(GmlanFlexFuelCandidateRead.Status.POSITIVE,row.status)
        assertEquals("112233",row.bytesHex)
        assertEquals("224D04",row.requestHex)
        assertEquals("624D04112233",row.responseHex)
        assertFalse(report.parameterSemanticsVerified)
        assertFalse(report.permitsWriting)
        assertEquals(10,wire.requests.size)
    }
    @Test fun scopedBootPartReadBracketsAllCandidatesAndPreservesReferenceDifference()=runBlocking {
        for(mode in 0..7) {
            val wire=Wire().apply{bootSupport=true;bootMode=mode}
            val r=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
            assertTrue(r.bootPartTransportAvailable)
            assertFalse(r.permitsWriting)
            assertFalse(r.parameterSemanticsVerified)
            val unresolved=mode in setOf(3,4,6,7)
            assertEquals(!unresolved&&mode!=5,r.finalIdentityMatched)
            assertEquals(unresolved,r.stoppedOnUnresolvedResponse)
            assertEquals(mode==5,r.bootPartChanged)
            assertEquals(mode in 0..1,r.bootPartStable)
            assertEquals(when(mode){0->true;1->false;else->null},r.bootPartMatchesReference)
            assertEquals("1AC0",r.bootPartBefore?.requestHex)
            assertEquals(when(mode) {
                1 -> "5AC000C0C0DF"
                2 -> "7F1A31"
                3 -> "7F1A78"
                4 -> "5AC100C0C0DE"
                6 -> "5AC000000000"
                7 -> "5AC0FFFFFFFF"
                else -> "5AC000C0C0DE"
            },r.bootPartBefore?.responseHex)
            if(!unresolved) {
                assertEquals("1AC0",r.bootPartAfter?.requestHex)
                assertEquals(if(mode in setOf(1,5)) "5AC000C0C0DF" else "5AC000C0C0DE",
                    r.bootPartAfter?.responseHex)
            } else assertNull(r.bootPartAfter)
            assertEquals(if(unresolved)1 else 2,wire.bootCalls)
            assertEquals(listOf(0x1A,0xC0),wire.requests[4])
            if(unresolved) {
                assertEquals(5,wire.requests.size)
                assertTrue(wire.requests.none { it.firstOrNull()==0x23 })
            } else {
                assertEquals(listOf(0x1A,0xC0),wire.requests[7])
                assertEquals(if(mode==5)8 else 12,wire.requests.size)
                assertTrue(wire.requests.none { it.firstOrNull()==0x23 })
            }
        }
        val wrong=Wire().apply{bootSupport=true;wrongOs=true}
        assertTrue(runCatching { GmlanFlexFuelCandidateRead.acquire(wrong.client(),vin){} }.isFailure)
        assertEquals(0,wrong.bootCalls)
    }
    @Test fun pendingOrWrongEchoStopsBeforeSecondRequest()=runBlocking {
        for(wire in listOf(Wire().apply{pending=true},Wire().apply{wrongEcho=true},Wire().apply{oversized=true})) {
            val r=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
            assertTrue(r.stoppedOnUnresolvedResponse)
            assertFalse(r.finalIdentityMatched)
            assertEquals(5,wire.requests.size)
            assertEquals(1,r.observations.size)
            assertEquals("2220A3",r.observations.single().requestHex)
            assertEquals(when {
                wire.pending -> "7F2278"
                wire.wrongEcho -> "6220A490"
                else -> "6220A39000"
            },r.observations.single().responseHex)
        }
    }
    @Test fun referenceProjectionRejectsUnconfirmedOrDifferentBootPart()=runBlocking {
        val subject=GmlanFlexFuelCandidateRead
        for(mode in 0..2) {
            val report=subject.acquire(Wire().apply{bootSupport=true;bootMode=mode}.client(),vin){}
            if(mode==0) assertEquals(718..725,subject.referenceSourceRange(report))
            else assertNull(subject.referenceSourceRange(report))
        }
        // Older transports still permit the explicitly documentary projection.
        val legacy=subject.acquire(Wire().client(),vin){}
        assertEquals(718..725,subject.referenceSourceRange(legacy))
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

    @Test fun requestTimeoutRetainsTheBoundedDidReportAndStopsTheSequence()=runBlocking {
        val wire=Wire().apply{didTimeout=true}
        val report=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
        assertFalse(report.finalIdentityMatched)
        assertTrue(report.stoppedOnUnresolvedResponse)
        assertEquals(1,report.observations.size)
        assertEquals(GmlanFlexFuelCandidateRead.Status.PENDING,report.observations.single().status)
        assertEquals(5,wire.requests.size)
        assertFalse(report.permitsWriting)
    }

    @Test fun bootPartTimeoutIsReportedBeforeStartingCandidateReads()=runBlocking {
        val wire=Wire().apply{bootSupport=true;bootTimeout=true}
        val report=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
        assertFalse(report.finalIdentityMatched)
        assertTrue(report.stoppedOnUnresolvedResponse)
        assertEquals(GmlanFlexFuelCandidateRead.Status.PENDING,report.bootPartBefore?.status)
        assertTrue(report.observations.isEmpty())
        assertEquals(1,wire.bootCalls)
        assertEquals(5,wire.requests.size)
    }

    @Test fun finalIdentityTimeoutRetainsAllCandidateObservationsAsUnconfirmed()=runBlocking {
        val wire=Wire().apply{finalVinTimeout=true}
        val report=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
        assertFalse(report.finalIdentityMatched)
        assertTrue(report.stoppedOnUnresolvedResponse)
        assertEquals(GmlanFlexFuelCandidateRead.FinalIdentityStatus.UNCONFIRMED,report.finalIdentityStatus)
        assertEquals(listOf("2220A3","224D04"),report.observations.map{it.requestHex})
        assertFalse(report.permitsWriting)
    }

    @Test fun cancellationBetweenCandidateDidsNeverStartsTheNextRequest()=runBlocking {
        val wire=Wire()
        var guardCalls=0
        val failure=runCatching {
            GmlanFlexFuelCandidateRead.acquire(wire.client(),vin) {
                guardCalls++
                if(guardCalls==12) throw CancellationException("vehicle or transport context changed")
            }
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertEquals(5,wire.requests.size)
        assertEquals(listOf("2220A3"),wire.requests.filter { it.firstOrNull()==0x22 }
            .map { it.joinToString("") { byte -> "%02X".format(byte) } })
    }

    @Test fun calibrationBinOffsetsAreNeverSentAsEcuMemoryAddresses()=runBlocking {
        val wire=Wire()
        val report=GmlanFlexFuelCandidateRead.acquire(wire.client(),vin){}
        assertTrue(report.finalIdentityMatched)
        assertEquals(GmlanFlexFuelCandidateRead.MemoryReadDisposition.NOT_ATTEMPTED_NO_VERIFIED_ECU_ADDRESS_MAP,
            report.memoryReadDisposition)
        assertTrue(wire.requests.none { it.firstOrNull()==0x23 })
        assertEquals(10,wire.requests.size)
    }

    @Test fun wrongOsOrChangedVinCannotProduceCompletedReport()=runBlocking {
        val wrong=Wire().apply{wrongOs=true}
        assertTrue(runCatching{GmlanFlexFuelCandidateRead.acquire(wrong.client(),vin){}}.isFailure)
        assertEquals(4,wrong.requests.size)
        val changed=Wire().apply{changedFinalVin=true}
        val partial=GmlanFlexFuelCandidateRead.acquire(changed.client(),vin){}
        assertFalse(partial.finalIdentityMatched)
        assertTrue(partial.stoppedOnUnresolvedResponse)
        assertEquals(GmlanFlexFuelCandidateRead.FinalIdentityStatus.UNCONFIRMED,
            partial.finalIdentityStatus)
        assertEquals(listOf("2220A3","224D04"),partial.observations.map { it.requestHex })
        assertEquals(7,changed.requests.size)
    }
}
