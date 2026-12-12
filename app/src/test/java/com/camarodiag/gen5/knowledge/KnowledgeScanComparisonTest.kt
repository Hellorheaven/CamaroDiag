package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdDtcModeRead
import com.camarodiag.gen5.data.obd.ObdMode09IdentityEvidence
import com.camarodiag.gen5.data.obd.ObdScanReport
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
}
