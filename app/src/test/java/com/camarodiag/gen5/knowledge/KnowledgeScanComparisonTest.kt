package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdDtcModeRead
import com.camarodiag.gen5.data.obd.ObdMode09IdentityEvidence
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdMode01Observation
import com.camarodiag.gen5.data.obd.ObdMode01Read
import org.junit.Assert.*
import org.junit.Test

class KnowledgeScanComparisonTest {
    private val vin="2G1FA1E3XC0000001"
    private val source="7E8"
    private fun read(mode:Int=3,codes:List<String> = listOf("P0300"),complete:Boolean=true)=
        ObdDtcModeRead(mode,"fixture",mapOf(source to codes.map{ObdDtc(it,"fixture")}),emptySet(),complete)
    private fun report(reads:List<ObdDtcModeRead> = listOf(read()))=ObdScanReport(
        supportedPids=emptySet(),liveData=emptyList(),confirmedDtcs=emptyList(),pendingDtcs=emptyList(),
        permanentDtcs=emptyList(),vin=vin,calibrationIds=emptyList(),calibrationVerificationNumbers=emptyList(),
        ecuNames=emptyList(),readiness=null,freezeFrame=emptyMap(),monitorTestRaw=null,
        adapterInfo=emptyMap(),respondingEcuAddresses=listOf(source),rawLog=emptyList(),
        negotiatedElmProtocol=6,verifiedDtcModes=setOf(3,7,10),dtcModeReads=reads,
        mode09IdentityEvidence=mapOf(2 to ObdMode09IdentityEvidence(recordsByResponder=mapOf(source to listOf(vin)))))
    @Test fun comparesCodesWithinEachModeAndExplicitlyVerifiedEmptyInventory(){
        val before=report(listOf(read(codes=listOf("P0300","P0301")),read(7,listOf("P0302"))))
        val after=report(listOf(read(codes=listOf("P0301","P0303")),read(7,emptyList())))
        val result=requireNotNull(KnowledgeScanComparison.compare(before,after,vin))
        val confirmed=result.changes.single{it.key.mode==3}
        assertEquals(setOf("P0301"),confirmed.persistent)
        assertEquals(setOf("P0303"),confirmed.newlyObserved)
        assertEquals(setOf("P0300"),confirmed.noLongerObserved)
        val pending=result.changes.single{it.key.mode==7}
        assertEquals(setOf("P0302"),pending.noLongerObserved)
        assertTrue(result.unavailable.isEmpty())
    }
    @Test fun missingOrUnverifiedResponseIsNeverInterpretedAsCleared(){
        val before=report(listOf(read(),read(7)))
        val after=report(listOf(read(),read(7,emptyList(),false)))
        val result=requireNotNull(KnowledgeScanComparison.compare(before,after,vin))
        assertEquals(setOf(KnowledgeScanComparison.Key(7,source)),result.unavailable)
        assertTrue(result.changes.single().noLongerObserved.isEmpty())
        val anonymous=read(7,emptyList()).copy(recordsByResponder=emptyMap(),anonymousRecords=emptyList())
        val other=requireNotNull(KnowledgeScanComparison.compare(before,report(listOf(read(),anonymous)),vin))
        assertEquals(result.unavailable,other.unavailable)
        val repeated=report(listOf(read(),read(7),read(7)))
        assertEquals(result.unavailable,requireNotNull(KnowledgeScanComparison.compare(before,repeated,vin)).unavailable)
    }
    @Test fun rejectsDifferentVehicleTransportAndUnattributedIdentity(){
        val before=report()
        assertTrue(KnowledgeScanComparison.eligible(before,vin))
        assertNull(KnowledgeScanComparison.compare(before,before,vin))
        for(invalid in listOf(before.copy(vin=null),before.copy(negotiatedElmProtocol=7),
            before.copy(nativeUsbEvidence="fixture"),
            before.copy(adapterInfo=mapOf("IDENTIFICATION" to "SIMULATED")),
            before.copy(mode09IdentityEvidence=emptyMap()),
            before.copy(mode09IdentityEvidence=mapOf(2 to ObdMode09IdentityEvidence(headerlessValues=listOf(vin)))),
            before.copy(mode09IdentityEvidence=mapOf(2 to ObdMode09IdentityEvidence(
                recordsByResponder=mapOf(source to listOf(vin)),unresolvedResponders=setOf(source))))))
            assertNull(KnowledgeScanComparison.compare(before,invalid,vin))
    }
    @Test fun rejectsCaseAmbiguousIdentityAndUnresolvedResponder(){
        val baseline=report()
        val invalidIdentities=listOf(
            ObdMode09IdentityEvidence(recordsByResponder=mapOf(source to listOf(vin),"7e8" to listOf(vin))),
            ObdMode09IdentityEvidence(recordsByResponder=mapOf(source to listOf(vin)),unresolvedResponders=setOf("7e8"))
        )
        for(identity in invalidIdentities){
            val invalid=baseline.copy(mode09IdentityEvidence=mapOf(2 to identity))
            assertFalse(KnowledgeScanComparison.eligible(invalid,vin))
            assertNull(KnowledgeScanComparison.compare(baseline,invalid,vin))
        }
    }

    @Test fun physicallySelectedScanCannotIncludePeerInventory(){
        val peer="7E9"
        fun physical(peerCode:String)=report().copy(
            physicalCanResponder=source,
            mode09IdentityEvidence=mapOf(2 to ObdMode09IdentityEvidence(
                recordsByResponder=mapOf(source to listOf(vin),peer to listOf(vin)))),
            dtcModeReads=listOf(read().copy(recordsByResponder=mapOf(
                source to listOf(ObdDtc("P0300","fixture")),
                peer to listOf(ObdDtc(peerCode,"fixture"))))))
        val first=physical("P0301")
        val second=physical("P0302")
        val result=requireNotNull(KnowledgeScanComparison.compare(first,second,vin))
        assertEquals(listOf(KnowledgeScanComparison.Key(3,source)),result.changes.map{it.key})
        assertTrue(result.unavailable.isEmpty())
        val peerOnly=second.copy(dtcModeReads=second.dtcModeReads.map{
            it.copy(recordsByResponder=it.recordsByResponder.filterKeys{key->key==peer})
        })
        assertFalse(KnowledgeScanComparison.eligible(peerOnly,vin))
        assertNull(KnowledgeScanComparison.compare(first,peerOnly,vin))
    }

    @Test fun comparesOnlyCommonVerifiedMeasurementsAndExcludesEncodingLimits(){
        fun sample(pid:Int,raw:String,bytes:List<Int>)=
            ObdMode01Read(pid,raw,listOf(ObdMode01Observation(source,bytes,true,1)))
        val first=report().copy(supportedPidsByResponder=mapOf(source to setOf(5,12,15)),
            mode01Reads=listOf(sample(5,"7E8 03 41 05 82",listOf(130)),
                sample(12,"7E8 04 41 0C 0C 80",listOf(12,128)),
                sample(15,"7E8 03 41 0F 50",listOf(80))))
        val second=report().copy(supportedPidsByResponder=mapOf(source to setOf(5,12,15)),
            mode01Reads=listOf(sample(5,"7E8 03 41 05 FF",listOf(255)),
                sample(12,"7E8 04 41 0C 0B B8",listOf(11,184))))
        val result=requireNotNull(KnowledgeScanComparison.compare(first,second,vin))
        val row=result.measurements.single()
        assertEquals(12,row.pid);assertEquals(800.0,row.reference,0.001)
        assertEquals(750.0,row.current,0.001);assertEquals(-50.0,row.delta,0.001)
    }

    @Test fun contributionDraftContainsOnlyNonReobservedConfirmedCodesAndNoIdentifiers(){
        val key=KnowledgeScanComparison.Key(3,source)
        val change=KnowledgeScanComparison.Change(key,emptySet(),emptySet(),setOf("P0301","P0300"))
        fun readyReview(c:KnowledgeScanComparison.Change)=KnowledgeRepairReview.evaluate(
            mapOf(c.key to c.noLongerObserved),
            listOf(3,7,10).associate{KnowledgeScanComparison.Key(it,c.key.responder) to emptySet<String>()}
        ){KnowledgeRepairReview.MonitorState(false,0,KnowledgeRepairReview.Readiness.COMPLETE)}.single()
        val result=KnowledgeScanComparison.Result(listOf(change),emptySet(),repairReview=listOf(readyReview(change)))
        assertTrue(KnowledgeScanComparison.contributionDrafts(result.copy(repairReview=emptyList())).isEmpty())
        assertTrue(KnowledgeScanComparison.contributionDrafts(result.copy(repairReview=result.repairReview.map{
            it.copy(status=KnowledgeRepairReview.Status.TARGET_PENDING_OR_PERMANENT)
        })).isEmpty())
        val draft=KnowledgeScanComparison.contributionDrafts(result).single()
        assertEquals(listOf("P0300","P0301"),draft.codes)
        assertTrue(draft.observation.fr.contains("non retrouvés"))
        assertTrue(draft.observation.en.contains("not reobserved"))
        for(text in listOf(draft.observation.fr,draft.observation.en)){
            assertFalse(text.contains(vin));assertFalse(text.contains(source))
        }
        for(invalid in listOf(change.copy(persistent=setOf("P0302")),
            change.copy(newlyObserved=setOf("P0302")),
            change.copy(key=key.copy(mode=7)),
            change.copy(noLongerObserved=emptySet()),
            change.copy(noLongerObserved=(0..8).map{"P030"+it}.toSet()))){
            assertTrue(KnowledgeScanComparison.contributionDrafts(result.copy(changes=listOf(invalid))).isEmpty())
        }
        assertTrue(KnowledgeScanComparison.contributionDrafts(result.copy(
            unavailable=setOf(KnowledgeScanComparison.Key(7,source)))).isEmpty())
        val peer=change.copy(key=key.copy(responder="7E9"),noLongerObserved=setOf("P0420"))
        assertEquals(listOf(listOf("P0300","P0301"),listOf("P0420")),
            KnowledgeScanComparison.contributionDrafts(result.copy(changes=listOf(change,peer),
                repairReview=listOf(readyReview(change),readyReview(peer)))).map{it.codes})
    }


    @Test fun assistantAndRepairReferenceUseTheSamePerEcuVinAdmission(){
        val peer="7E9"
        val baseline=report().copy(dtcModeReads=listOf(read().copy(recordsByResponder=mapOf(
            source to listOf(ObdDtc("P0300","fixture")),
            peer to listOf(ObdDtc("P0301","fixture"))))))
        val groups=KnowledgeScanComparison.groups(baseline,vin)
        assertEquals(listOf(KnowledgeScanGroup(3,source,setOf("P0300"))),groups)
        assertTrue(KnowledgeScanComparison.eligibleReferenceForFault(baseline,vin,"P0300",source))
        assertFalse(KnowledgeScanComparison.eligibleReferenceForFault(baseline,vin,"P0300",peer))
        assertFalse(KnowledgeScanComparison.eligibleReferenceForFault(baseline,vin,"P0301"))
        assertTrue(KnowledgeScanComparison.groups(baseline.copy(mode09IdentityEvidence=emptyMap()),vin).isEmpty())
        val pendingOnly=report(listOf(read(7,listOf("P0300"))))
        assertTrue(KnowledgeScanComparison.groups(pendingOnly,vin,"P0300").isNotEmpty())
        assertFalse(KnowledgeScanComparison.eligibleReferenceForFault(pendingOnly,vin,"P0300"))
    }

    @Test fun mixedAnonymousAndAddressedDtcReplyCannotBeACompletePhysicalInventory(){
        val row=read().copy(anonymousRecords=listOf(ObdDtc("P0301","fixture")))
        val mixed=report(listOf(row))
        assertFalse(KnowledgeScanComparison.eligible(mixed,vin))
        assertTrue(KnowledgeScanComparison.groups(mixed,vin).isEmpty())
        assertNull(KnowledgeScanComparison.compare(report(),mixed,vin))
    }
}
