package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdDtcModeRead
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdCanMonitorRecords
import com.camarodiag.gen5.data.obd.ObdCanMode06Read
import com.camarodiag.gen5.data.obd.ObdCanMode06Report
import com.camarodiag.gen5.data.obd.ObdMode01Read
import com.camarodiag.gen5.data.obd.ObdMode01Observation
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

    @Test fun liveTrimContextNeverMixesRespondersOrUnverifiedUpperBanks(){
        fun trim(source:String,raw:String,bytes:List<Int>)=
            ObdMode01Read(6,raw,listOf(ObdMode01Observation(source,bytes,true,1)))
        val first=trim("7E8","7E8 04 41 06 80 90",listOf(128,144))
        val peer=trim("7E9","7E9 04 41 06 90 90",listOf(144,144))
        val layout=ObdMode01Read(0x1D,"7E8 03 41 1D 30",
            listOf(ObdMode01Observation("7E8",listOf(48),true,1)))
        val report=report().copy(
            mode01Reads=listOf(first,peer,layout),
            supportedPidsByResponder=mapOf("7E8" to setOf(6,0x1D),"7E9" to setOf(6)))
        val group=KnowledgeScanGroup(3,"7E8",setOf("P0300"))
        val signals=KnowledgeScanEvidence.context(report,group).fuelTrims
        assertEquals(listOf(1,3),signals.map{it.bank})
        assertEquals(listOf(0.0,12.5),signals.map{it.number})
        val other=KnowledgeScanEvidence.context(report,KnowledgeScanGroup(3,"7E9",setOf("P0301"))).fuelTrims
        assertEquals(listOf(1),other.map{it.bank})
        assertEquals(listOf(12.5),other.map{it.number})
        assertTrue(KnowledgeScanEvidence.context(report.copy(mode01Reads=listOf(first,first,layout)),group).fuelTrims.isEmpty())
        val anonymous=first.copy(rawResponse="41 06 80 90",observations=listOf(ObdMode01Observation(null,listOf(128,144),true,1)))
        assertTrue(KnowledgeScanEvidence.context(report.copy(mode01Reads=listOf(anonymous)),group).fuelTrims.isEmpty())
    }

    @Test fun scalarContextDecodesOnlyAttributedExactWidthMeasurements(){
        fun sample(pid:Int,source:String,raw:String,bytes:List<Int>)=
            ObdMode01Read(pid,raw,listOf(ObdMode01Observation(source,bytes,true,1)))
        val coolant=sample(5,"7E8","7E8 03 41 05 82",listOf(130))
        val rpm=sample(12,"7E8","7E8 04 41 0C 0C 80",listOf(12,128))
        val peer=sample(15,"7E9","7E9 03 41 0F 50",listOf(80))
        val extreme=sample(0x46,"7E8","7E8 03 41 46 FF",listOf(255))
        val truncated=sample(0x10,"7E8","7E8 03 41 10 01",listOf(1))
        val r=report().copy(mode01Reads=listOf(coolant,rpm,peer,extreme,truncated),
            supportedPidsByResponder=mapOf("7E8" to setOf(5,12,15,0x46,0x10),"7E9" to setOf(15)))
        val group=KnowledgeScanGroup(3,"7E8",setOf("P0300"))
        val result=KnowledgeScanEvidence.context(r,group)
        assertEquals(listOf(5,12,0x46),result.liveMeasurements.map{it.pid})
        assertEquals(listOf(90.0,800.0,215.0),result.liveMeasurements.map{it.value})
        assertTrue(result.liveMeasurements.last().encodingLimit)
        assertEquals(listOf(40.0),result.frozenMeasurements.map{it.value})
        assertEquals(setOf(15,0x10),result.advertisedWithoutVerifiedMeasurement)
        assertFalse(0x33 in result.advertisedWithoutVerifiedMeasurement)
        val duplicate=r.copy(mode01Reads=listOf(coolant,coolant,rpm))
        assertEquals(listOf(12),KnowledgeScanEvidence.context(duplicate,group).liveMeasurements.map{it.pid})
        val inconsistent=coolant.copy(rawResponse="7E8 03 41 05 80")
        assertTrue(KnowledgeScanEvidence.context(r.copy(mode01Reads=listOf(inconsistent)),group).liveMeasurements.isEmpty())
        val anonymous=coolant.copy(rawResponse="41 05 82")
        assertTrue(KnowledgeScanEvidence.context(r.copy(mode01Reads=listOf(anonymous)),group).liveMeasurements.isEmpty())
        assertEquals(listOf(90.0),KnowledgeScanEvidence.context(r.copy(mode01Reads=listOf(anonymous),physicalCanResponder="7E8"),group).liveMeasurements.map{it.value})
    }

    @Test fun mode06ContextUsesOnlyCompleteAttributedStandardTests(){
        val counter=ObdCanMonitorRecords.Result(0xA2,0x0C,0x24,12,0,10)
        val oxygen=ObdCanMonitorRecords.Result(1,1,0x0A,200,100,300)
        val unknown=ObdCanMonitorRecords.Result(1,0x80,0x0A,200,100,300)
        val read=ObdCanMode06Read(0xA2,"synthetic",setOf("7E8"),
            mapOf("7E8" to listOf(counter)),emptyList(),emptySet(),true)
        val sensor=ObdCanMode06Read(1,"synthetic",setOf("7E8","7E9"),
            mapOf("7E8" to listOf(oxygen,unknown),"7E9" to listOf(oxygen.copy(value=300))),
            emptyList(),emptySet(),true)
        val scan=ObdCanMode06Report(setOf(1,2,0xA2),
            mapOf("7E8" to setOf(1,2,0xA2),"7E9" to setOf(1)),true,emptyList(),
            listOf(read,sensor),null)
        val group=KnowledgeScanGroup(3,"7E8",setOf("P0300"))
        val result=KnowledgeScanEvidence.context(report().copy(canMode06=scan),group).monitors
        assertEquals(listOf(1,0xA2),result.measurements.map{it.mid})
        assertEquals(listOf("WITHIN","ABOVE"),result.measurements.map{it.numericRelation})
        assertEquals("misfire-cycle-count",result.measurements.last().test)
        assertEquals(setOf(2),result.missingAdvertisedMids)
        assertFalse(result.inventoryComplete)
        val peer=KnowledgeScanEvidence.context(report().copy(canMode06=scan),
            KnowledgeScanGroup(3,"7E9",setOf("P0301"))).monitors
        assertEquals(listOf(1),peer.measurements.map{it.mid})
        assertTrue(peer.inventoryComplete)
        val invalid=read.copy(complete=false)
        val missing=KnowledgeScanEvidence.context(report().copy(canMode06=scan.copy(reads=listOf(invalid,sensor))),group).monitors
        assertEquals(setOf(2,0xA2),missing.missingAdvertisedMids)
        val duplicate=KnowledgeScanEvidence.context(report().copy(canMode06=scan.copy(reads=listOf(read,read,sensor))),group).monitors
        assertEquals(listOf(1),duplicate.measurements.map{it.mid})
        val anonymous=read.copy(recordsByResponder=emptyMap(),anonymousRecords=listOf(counter))
        assertEquals(listOf(1),KnowledgeScanEvidence.context(report().copy(canMode06=scan.copy(reads=listOf(anonymous,sensor))),group).monitors.measurements.map{it.mid})
    }

}
