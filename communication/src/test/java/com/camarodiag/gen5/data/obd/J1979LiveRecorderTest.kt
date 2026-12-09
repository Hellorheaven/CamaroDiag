package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class J1979LiveRecorderTest {
    private val vin="1G1FA1RXXR0123456"
    private val plan=J1979LivePlan(J1979LiveTarget(6,0x7E8,vin),listOf(5,12),3,500,30000)
    private fun bytes(hex:String)=hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun normal(req:ByteArray):J1979LiveRecorder.Reply {
        val payload=when(ElmJ1979EvapTest.hex(req)){
            "0902"->byteArrayOf(0x49,2,1)+vin.toByteArray(Charsets.US_ASCII)
            "0100"->bytes("410008100000")
            "0105"->bytes("41055A")
            "010C"->bytes("410C0FA0")
            else->error("Unexpected request")
        }
        return J1979LiveRecorder.Reply(payload,ElmJ1979EvapTest.hex(payload))
    }
    @Test fun malformedExtendedRecordNeverProducesNumericSamples()=runBlocking {
        suspend fun record(rawOnly:Boolean,data:String):J1979LiveReport {
            val p=plan.copy(pids=listOf(0xAC),cycles=1,rawOnly=rawOnly)
            return J1979LiveRecorder.run(p,{req,_->
                when(ElmJ1979EvapTest.hex(req)){
                    "0100"->J1979LiveRecorder.Reply(bytes("410000000001"),null)
                    "0120"->J1979LiveRecorder.Reply(bytes("412000000001"),null)
                    "0140"->J1979LiveRecorder.Reply(bytes("414000000001"),null)
                    "0160"->J1979LiveRecorder.Reply(bytes("416000000001"),null)
                    "0180"->J1979LiveRecorder.Reply(bytes("418000000001"),null)
                    "01A0"->J1979LiveRecorder.Reply(bytes("41A000100000"),null)
                    "01AC"->J1979LiveRecorder.Reply(bytes("41AC"+data),null)
                    else->normal(req)
                }
            },{"6"},{})
        }
        val invalid=record(false,"07000000")
        assertFalse(invalid.completed)
        assertTrue(invalid.observations.single().multiSignals.isNullOrEmpty())
        assertTrue(invalid.multiSignalSummary.isEmpty())
        val valid=record(false,"03000000")
        assertTrue(valid.completed)
        assertEquals(0.0,valid.observations.single().multiSignals!!.single().number,0.0)
        val raw=record(true,"07000000")
        assertTrue(raw.completed)
        assertEquals("RAW",raw.observations.single().status)
        assertEquals("41AC07000000",raw.observations.single().responseHex)
        assertTrue(raw.observations.single().multiSignals.isNullOrEmpty())
    }

    @Test fun recordsSelectedPidsAndChecksIdentityBeforeAndAfter()=runBlocking {
        var now=0L
        val sent=mutableListOf<String>()
        val result=J1979LiveRecorder.run(plan,{req,_->
            sent+=ElmJ1979EvapTest.hex(req);now+=50;normal(req)
        },{"6"},{},clock={now},sleep={now+=it})
        assertTrue(result.completed)
        assertEquals(3,result.completedCycles)
        assertEquals(listOf("0902","0100"),sent.take(2))
        assertEquals("0902",sent.last())
        assertEquals(6,result.observations.size)
        assertEquals(50.0,result.summaries[0].mean!!,0.0)
        assertEquals(1000.0,result.summaries[1].minimum!!,0.0)
        assertTrue(result.observations[2].startedElapsedMs-result.observations[0].startedElapsedMs>=500)
        assertFalse(result.wholeVehicleCoverageVerified)
    }
    @Test fun unadvertisedSelectionNeverTransmits()=runBlocking {
        val sent=mutableListOf<String>()
        val result=J1979LiveRecorder.run(plan.copy(pids=listOf(5,13)),{req,_->
            sent+=ElmJ1979EvapTest.hex(req);normal(req)
        },{"6"},{})
        assertEquals("SELECTED_PID_NOT_VERIFIED",result.stopReason)
        assertEquals(listOf("0902","0100"),sent)
    }
    @Test fun gapsDoNotReusePreviousValues()=runBlocking {
        var count=0
        var now=0L
        val result=J1979LiveRecorder.run(plan,{req,_->
            if(req.contentEquals(byteArrayOf(1,5))) {
                count++
                when(count){
                    2->J1979LiveRecorder.Reply(null,"NO DATA")
                    3->J1979LiveRecorder.Reply(bytes("7F0111"),"7F0111")
                    else->normal(req)
                }
            }else normal(req)
        },{"6"},{},clock={now},sleep={now+=it})
        val rows=result.observations.filter { it.pid==5 }
        assertEquals(listOf("PASSED","TIMEOUT","NEGATIVE"),rows.map { it.status })
        assertNull(rows[1].value);assertNull(rows[2].value)
        assertEquals(50.0,result.summaries[0].mean!!,0.0)
    }
    @Test fun wrongProtocolAndFinalVinStopCampaign()=runBlocking {
        val mismatch=J1979LiveRecorder.run(plan,{req,_->normal(req)},{"A6"},{})
        assertEquals("PROTOCOL_UNVERIFIED",mismatch.stopReason)
        assertTrue(mismatch.observations.isEmpty())
        var identity=0
        val final=J1979LiveRecorder.run(plan.copy(cycles=1),{req,_->
            if(req[0]==9.toByte()&&++identity>1)
                J1979LiveRecorder.Reply(byteArrayOf(0x49,2,1)+"1FA6P8TH0L5100000".toByteArray(),null)
            else normal(req)
        },{"6"},{})
        assertEquals("VIN_MISMATCH",final.stopReason)
        assertEquals(2,final.observations.size)
    }
    @Test fun lateAndCancelledResponsesNeverBecomeValues()=runBlocking {
        var now=0L
        val late=J1979LiveRecorder.run(plan.copy(budgetMs=100),{req,timeout->
            if(req.contentEquals(byteArrayOf(1,5)))now+=timeout
            normal(req)
        },{"6"},{},clock={now})
        assertEquals("BUDGET_EXHAUSTED",late.stopReason)
        assertNull(late.observations.single().value)
        val stopped=J1979LiveRecorder.run(plan,{req,_->
            if(req.contentEquals(byteArrayOf(1,12)))throw CancellationException()
            normal(req)
        },{"6"},{})
        assertEquals("CANCELLED",stopped.stopReason)
        assertEquals(2,stopped.observations.size)
        assertEquals(0,stopped.completedCycles)
    }
    @Test fun individualReadDeadlineCannotQualifyMeasurementWithinCampaignBudget()=runBlocking {
        var now=100L
        val sent=mutableListOf<String>()
        val report=J1979LiveRecorder.run(plan,{req,timeout->
            sent+=ElmJ1979EvapTest.hex(req)
            if(req.contentEquals(byteArrayOf(1,5)))now+=timeout
            normal(req)
        },{"6"},{},clock={now},requestTimeout={200})
        assertEquals("EXCHANGE_DEADLINE_EXCEEDED",report.stopReason)
        assertEquals(listOf("0902","0100","0105"),sent)
        assertNull(report.observations.single().value)
        assertEquals("LATE_RESPONSE",report.observations.single().detail)
        assertEquals("41055A",report.observations.single().responseHex)
    }

    @Test fun preDispatchGuardAndStalledClockStopFurtherReads()=runBlocking {
        var current=true
        var sent=0
        val revoked=J1979LiveRecorder.run(plan,{req,_->
            sent++;normal(req)
        },{"6"},{check(current)},clock={100L},requestTimeout={current=false;2500L})
        assertEquals(0,sent)
        assertEquals("TRANSPORT_OR_CONTEXT_ERROR",revoked.stopReason)
        val stalled=J1979LiveRecorder.run(plan,{req,_->normal(req)},{"6"},{},clock={100L},sleep={})
        assertEquals("CLOCK_STALLED",stalled.stopReason)
        assertEquals(1,stalled.completedCycles)
        assertFalse(stalled.completed)
    }

    @Test fun trimLayoutAdmissionAndIndependentBankStatistics()=runBlocking {
        var now=0L
        var reads=0
        val sent=mutableListOf<String>()
        val result=J1979LiveRecorder.run(plan.copy(pids=listOf(6),cycles=2),{req,_->
            val command=ElmJ1979EvapTest.hex(req)
            sent+=command
            now+=10
            when(command){
                "0100"->J1979LiveRecorder.Reply(bytes("410004000008"),null)
                "011D"->J1979LiveRecorder.Reply(bytes("411D30"),null)
                "0106"->J1979LiveRecorder.Reply(bytes(if(++reads==1)"41068090" else "410690"),null)
                else->normal(req)
            }
        },{"6"},{},clock={now},sleep={now+=it})
        assertTrue(result.completed)
        assertEquals(listOf("0902","0100","011D","0106","0106","0902"),sent)
        assertEquals(2,result.multiSignalSummary.size)
        assertEquals(6.25,result.multiSignalSummary[0].mean!!,0.0)
        assertEquals(12.5,result.multiSignalSummary[1].mean!!,0.0)
        assertEquals(1,result.multiSignalSummary[1].missing)
    }
    @Test fun pendingResponseNeverAdvancesToNextDiagnosticRequest()=runBlocking {
        val sent=mutableListOf<String>()
        val report=J1979LiveRecorder.run(plan,{req,_->
            val command=ElmJ1979EvapTest.hex(req)
            sent+=command
            if(command=="0100")J1979LiveRecorder.Reply(bytes("7F0178"),"7F0178")
            else normal(req)
        },{"6"},{})
        assertEquals("PENDING_WITHOUT_FINAL_RESPONSE",report.stopReason)
        assertEquals(listOf("0902","0100"),sent)
        assertTrue(report.observations.isEmpty())
        assertEquals("NOT_TESTED",report.admission.last().status)
    }

    @Test fun normalMeasurementsAlsoRejectOversizedAdapterEvidence()=runBlocking {
        val report=J1979LiveRecorder.run(plan,{req,_->
            J1979LiveRecorder.Reply(normal(req).payload,"X".repeat(16*1024+1))
        },{"6"},{})
        assertEquals("EVIDENCE_LIMIT",report.stopReason)
        assertEquals(1,report.admission.size)
        assertEquals("FAILED",report.admission.single().status)
        assertNull(report.admission.single().rawAdapterResponse)
        assertNull(report.admission.single().responseHex)
        assertTrue(report.observations.isEmpty())
    }

    @Test fun emptyApplicationPreservesAdapterTranscriptAndStopsBeforeNextPid()=runBlocking {
        var now=0L
        val sent=mutableListOf<String>()
        val result=J1979LiveRecorder.run(plan,{req,_->
            sent+=ElmJ1979EvapTest.hex(req)
            if(req.contentEquals(byteArrayOf(1,5)))J1979LiveRecorder.Reply(byteArrayOf(),"EMPTY")
            else normal(req)
        },{"6"},{},clock={now},sleep={now+=it})
        assertEquals("INVALID_APPLICATION_RESPONSE",result.stopReason)
        assertEquals(listOf("0902","0100","0105"),sent)
        val observation=result.observations.single()
        assertEquals("FAILED",observation.status)
        assertNull(observation.responseHex)
        assertEquals("EMPTY",observation.rawAdapterResponse)
        assertNull(observation.value)
    }

    @Test fun oversizedApplicationCannotBeCopiedIntoLiveRecording()=runBlocking {
        var sent=0
        val report=J1979LiveRecorder.run(plan,{_,_->
            sent++
            J1979LiveRecorder.Reply(ByteArray(4096),"oversized")
        },{"6"},{})
        assertEquals(1,sent)
        assertEquals("EVIDENCE_LIMIT",report.stopReason)
        assertNull(report.admission.single().responseHex)
    }

    @Test fun clockRegressionDuringProtocolAdmissionFailsClosed()=runBlocking {
        var now=100L
        val sent=mutableListOf<String>()
        val report=J1979LiveRecorder.run(plan,{req,_->
            sent+=ElmJ1979EvapTest.hex(req)
            normal(req)
        },{ now=99L; "6" },{},clock={now})
        assertEquals("CLOCK_REGRESSED",report.stopReason)
        assertEquals(listOf("0902"),sent)
        assertTrue(report.observations.isEmpty())
    }

    @Test fun clockRegressionDuringSampleInvalidatesMeasurement()=runBlocking {
        var now=100L
        val report=J1979LiveRecorder.run(plan.copy(cycles=1),{req,_->
            when(ElmJ1979EvapTest.hex(req)){
                "0105"->{now=99L;normal(req)}
                else->normal(req)
            }
        },{"6"},{},clock={now},sleep={now+=it})
        assertEquals("CLOCK_REGRESSED",report.stopReason)
        assertFalse(report.completed)
        assertEquals("FAILED",report.observations.single().status)
        assertNull(report.observations.single().value)
    }

    @Test fun unboundedProtocolNegotiationNeverStartsSampling()=runBlocking {
        val sent=mutableListOf<String>()
        val report=J1979LiveRecorder.run(plan,{req,_->
            sent+=ElmJ1979EvapTest.hex(req)
            normal(req)
        },{"6".repeat(4097)},{})
        assertEquals("PROTOCOL_RESPONSE_LIMIT",report.stopReason)
        assertNull(report.protocolResponse)
        assertEquals(listOf("0902"),sent)
        assertTrue(report.observations.isEmpty())
    }

    @Test fun validatesPhysicalAddressAndNumericSelection() {
        assertEquals(0x18DA10F1,J1979LiveTarget(7,0x18DAF110,vin).requestId)
        assertNull(J1979LiveTarget(7,0x7E8,vin).requestId)
        assertNull(J1979LiveTarget(7,0x18DAF1F1,vin).requestId)
        for(pid in listOf(0,1,0x13,0x20,255))assertFalse(J1979LiveRecorder.numericPid(pid))
        assertFalse(plan.copy(pids=listOf(5,5)).valid)
        assertFalse(J1979LiveRecorder.allowed(bytes("04")))
        assertFalse(J1979LiveRecorder.allowed(bytes("0801")))
    }
}
