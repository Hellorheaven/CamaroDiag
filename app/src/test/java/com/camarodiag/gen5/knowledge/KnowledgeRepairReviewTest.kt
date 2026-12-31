package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.ObdMode01Observation
import com.camarodiag.gen5.data.obd.ObdMode01Read
import com.camarodiag.gen5.data.obd.ObdScanReport
import org.junit.Assert.*
import org.junit.Test

class KnowledgeRepairReviewTest {
    private val source="7E8"
    private val target="P0300"
    private fun key(mode:Int,responder:String=source)=KnowledgeScanComparison.Key(mode,responder)
    private val reference=mapOf(key(3) to setOf(target))
    private val emptyCurrent=listOf(3,7,10).associate{key(it) to emptySet<String>()}
    private val ready=KnowledgeRepairReview.MonitorState(false,0,KnowledgeRepairReview.Readiness.COMPLETE)
    private fun review(current:Map<KnowledgeScanComparison.Key,Set<String>>,
        monitors:KnowledgeRepairReview.MonitorState?=ready)=
        KnowledgeRepairReview.evaluate(reference,current){monitors}.single()

    @Test fun requiresAllModesAndReadinessBeforeReportingTargetNotReobserved(){
        val complete=review(emptyCurrent)
        assertEquals(KnowledgeRepairReview.Status.TARGET_NOT_REOBSERVED,complete.status)
        assertFalse(complete.repairConfirmed)
        assertFalse(complete.publicationAuthorized)
        for(mode in listOf(3,7,10)){
            val missing=review(emptyCurrent-key(mode))
            assertEquals(KnowledgeRepairReview.Status.EVIDENCE_INCOMPLETE,missing.status)
            assertEquals(setOf(mode),missing.missingModes)
            assertFalse(missing.currentByMode.containsKey(mode))
        }
        assertEquals(KnowledgeRepairReview.Status.EVIDENCE_INCOMPLETE,review(emptyCurrent,null).status)
    }

    @Test fun retainsConfirmedPendingPermanentAndUnrelatedCodes(){
        assertEquals(KnowledgeRepairReview.Status.STILL_CONFIRMED,
            review(emptyCurrent+(key(3) to setOf(target))).status)
        for(mode in listOf(7,10))assertEquals(KnowledgeRepairReview.Status.TARGET_PENDING_OR_PERMANENT,
            review(emptyCurrent+(key(mode) to setOf(target))).status)
        val unrelated=review(emptyCurrent+(key(7) to setOf("P0301")))
        assertEquals(KnowledgeRepairReview.Status.OTHER_CODES_OBSERVED,unrelated.status)
        assertEquals(setOf("P0301"),unrelated.otherCurrentCodes)
    }

    @Test fun neverUsesPeerResponsesToCompleteSelectedEcu(){
        val result=review(emptyCurrent-key(10)+(key(10,"7E9") to emptySet()))
        assertEquals(KnowledgeRepairReview.Status.EVIDENCE_INCOMPLETE,result.status)
        assertEquals(setOf(10),result.missingModes)
        assertTrue(KnowledgeRepairReview.evaluate(mapOf(key(7) to setOf(target)),emptyCurrent){ready}.isEmpty())
    }

    @Test fun milCountAndIncompleteMonitorsPreventOptimisticConclusion(){
        for(monitor in listOf(ready.copy(milOn=true),ready.copy(reportedDtcCount=1),
            ready.copy(readiness=KnowledgeRepairReview.Readiness.UNKNOWN),
            ready.copy(readiness=KnowledgeRepairReview.Readiness.NO_SUPPORTED_MONITORS),
            ready.copy(readiness=KnowledgeRepairReview.Readiness.INCOMPLETE))){
            assertEquals(KnowledgeRepairReview.Status.MIL_OR_MONITORS_REQUIRE_REVIEW,review(emptyCurrent,monitor).status)
        }
    }

    private fun report(bytes:List<Int>,raw:String,source:String="7E8")=ObdScanReport(
        supportedPids=setOf(1),liveData=emptyList(),confirmedDtcs=emptyList(),pendingDtcs=emptyList(),
        permanentDtcs=emptyList(),vin=null,calibrationIds=emptyList(),calibrationVerificationNumbers=emptyList(),
        ecuNames=emptyList(),readiness=null,freezeFrame=emptyMap(),monitorTestRaw=null,adapterInfo=emptyMap(),
        respondingEcuAddresses=listOf(source),rawLog=emptyList(),supportedPidsByResponder=mapOf(source to setOf(1)),
        mode01Reads=listOf(ObdMode01Read(1,raw,listOf(ObdMode01Observation(source,bytes,true,1)))))
    @Test fun decodesReadinessOnlyFromMatchingRawPid01(){
        val clean=report(listOf(0,7,1,0),"7E8 06 41 01 00 07 01 00")
        assertEquals(ready,KnowledgeRepairReview.monitorState(clean,source))
        val incomplete=report(listOf(0,0x17,1,1),"7E8 06 41 01 00 17 01 01")
        assertEquals(KnowledgeRepairReview.Readiness.INCOMPLETE,
            KnowledgeRepairReview.monitorState(incomplete,source)?.readiness)
        val lamp=report(listOf(0x81,7,1,0),"7E8 06 41 01 81 07 01 00")
        assertEquals(ready.copy(milOn=true,reportedDtcCount=1),KnowledgeRepairReview.monitorState(lamp,source))
        for(invalid in listOf(clean.copy(supportedPidsByResponder=emptyMap()),
            clean.copy(mode01Reads=clean.mode01Reads+clean.mode01Reads),
            clean.copy(physicalCanResponder="7E9"),
            report(listOf(0,7,1,0),"7E9 06 41 01 00 07 01 00"),
            report(listOf(0,7,1,0),"41 01 00 07 01 00"),
            report(listOf(0,7,1,0),"7E8 06 41 01 01 07 01 00"))){
            assertNull(KnowledgeRepairReview.monitorState(invalid,source))
        }
    }
}
