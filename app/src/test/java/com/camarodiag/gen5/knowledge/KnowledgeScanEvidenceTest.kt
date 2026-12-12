package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdDtcModeRead
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdFreezeFrameRead
import com.camarodiag.gen5.data.obd.ObdFreezeTriggerEvidence
import com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus
import org.junit.Assert.*
import org.junit.Test

class KnowledgeScanEvidenceTest {
    private fun read(mode:Int=3,complete:Boolean=true,unresolved:Set<String> = emptySet()) =
        ObdDtcModeRead(mode,"synthetic",mapOf(
            "7E8" to listOf(ObdDtc("P0300","confirmed")),
            "7E9" to listOf(ObdDtc("P0301","confirmed"))),
            unresolved,complete,anonymousRecords=listOf(ObdDtc("P0302","anonymous")))

    @Test fun neverCombinesDifferentRespondersModesOrAnonymousCodes() {
        val groups=KnowledgeScanEvidence.groups(listOf(read(),read(7)),setOf(3,7))
        assertEquals(4,groups.size)
        assertTrue(groups.all { it.codes.size==1 })
        assertEquals(setOf("7E8","7E9"),groups.map { it.responder }.toSet())
        assertFalse(groups.any { "P0302" in it.codes })
        assertEquals(setOf(3,7),groups.map { it.mode }.toSet())
    }

    @Test fun incompleteUnverifiedOrRepeatedModesCannotSupplyCombinedEvidence() {
        assertTrue(KnowledgeScanEvidence.groups(listOf(read(complete=false)),setOf(3)).isEmpty())
        assertTrue(KnowledgeScanEvidence.groups(listOf(read()),emptySet()).isEmpty())
        assertTrue(KnowledgeScanEvidence.groups(listOf(read(),read()),setOf(3)).isEmpty())
        assertEquals(listOf("7E9"),KnowledgeScanEvidence.groups(listOf(read(unresolved=setOf("7E8"))),setOf(3)).map { it.responder })
    }

    @Test fun malformedCodesAndAmbiguousAddressesAreNotAdmitted() {
        val original=read()
        val invalid=original.copy(recordsByResponder=mapOf("7E8" to listOf(ObdDtc("INVALID","confirmed"))))
        assertTrue(KnowledgeScanEvidence.groups(listOf(invalid),setOf(3)).isEmpty())
        val duplicate=original.copy(recordsByResponder=mapOf(
            "7E8" to listOf(ObdDtc("P0300","confirmed")),
            "7e8" to listOf(ObdDtc("P0301","confirmed"))))
        assertTrue(KnowledgeScanEvidence.groups(listOf(duplicate),setOf(3)).isEmpty())
    }
    private fun report()=ObdScanReport(
        supportedPids=emptySet(),liveData=emptyList(),confirmedDtcs=emptyList(),
        pendingDtcs=emptyList(),permanentDtcs=emptyList(),vin=null,
        calibrationIds=emptyList(),calibrationVerificationNumbers=emptyList(),
        ecuNames=emptyList(),readiness=null,freezeFrame=mapOf(5 to listOf(80),12 to listOf(1,2)),
        monitorTestRaw=null,adapterInfo=emptyMap(),respondingEcuAddresses=listOf("7E8","7E9"),
        rawLog=emptyList(),freezeFrameDtc=ObdDtc("P0300","confirmed"),
        freezeFrameResponder="7E8",verifiedDtcModes=setOf(3),dtcModeReads=listOf(read()),
        freezeFrameTriggerEvidence=ObdFreezeTriggerEvidence("synthetic",ObdFreezeTriggerStatus.PRESENT,emptyList(),"7E8"),
        freezeFrameReads=listOf(ObdFreezeFrameRead(5,"synthetic",listOf(80)),ObdFreezeFrameRead(12,"synthetic",listOf(3,4)))
    )

    @Test fun freezeFrameContextRequiresMatchingResponderCodeAndVerifiedMeasurement(){
        val report=report()
        val group=KnowledgeScanGroup(3,"7E8",setOf("P0300"))
        val result=KnowledgeScanEvidence.context(report,group)
        assertTrue(result.freezeFrameMatched)
        assertEquals(setOf(5),result.freezeFramePids)
        assertTrue(result.fuelTrims.isEmpty())
        assertFalse(KnowledgeScanEvidence.context(report,KnowledgeScanGroup(3,"7E9",setOf("P0301"))).freezeFrameMatched)
        assertFalse(KnowledgeScanEvidence.context(report.copy(freezeFrameDtc=ObdDtc("P0302","confirmed")),group).freezeFrameMatched)
        assertFalse(KnowledgeScanEvidence.context(report.copy(freezeFrameTriggerEvidence=null),group).freezeFrameMatched)
        assertFalse(KnowledgeScanEvidence.context(report.copy(unavailableDtcModes=setOf(3)),group).freezeFrameMatched)
        val duplicate=report.copy(freezeFrameReads=report.freezeFrameReads+report.freezeFrameReads.first())
        assertTrue(KnowledgeScanEvidence.context(duplicate,group).freezeFramePids.isEmpty())
    }

}
