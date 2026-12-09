package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ObdMode08DiscoveryTest {
    @Test fun bitmapValidationMatchesCanAndHistoricalLayouts() {
        val def=ObdMode08Definition
        for(legacy in listOf(false,true)){
            fun page(base:Int,bitmap:List<Int>)=listOf(0x48,base)+(if(legacy)listOf(0) else emptyList())+bitmap
            val first=page(0,listOf(0xE0,0,0,0))
            for(tid in 1..31)assertEquals(tid<=3,def.bitmapSupport(tid,0,legacy,first))
            assertNull(def.bitmapSupport(1,0,!legacy,first))
            assertNull(def.bitmapSupport(1,0,legacy,first+0))
            assertNull(def.bitmapSupport(1,0,legacy,first.dropLast(1)+256))
            assertNull(def.bitmapSupport(1,0,legacy,first.dropLast(1)+(-1)))
            assertEquals(true,def.bitmapSupport(255,0xE0,legacy,page(0xE0,listOf(0,0,0,2))))
            assertNull(def.bitmapSupport(256,0xE0,legacy,page(0xE0,listOf(0,0,0,1))))
            assertNull(def.bitmapSupport(225,0xE0,legacy,page(0xE0,listOf(0x80,0,0,1))))
            assertNull(def.bitmapSupport(1,Int.MAX_VALUE,legacy,first))
        }
        assertNull(def.bitmapSupport(1,0,true,listOf(0x48,0,1,0x80,0,0,0)))
    }

    @Test fun forgedOutOfRangeAdvertisedIdsCannotBecomeInventoryEvents() = runBlocking {
        val inventory=ObdMode08Discovery.discover(false){_,_->"7E8 4800E0000000"}
        val forged=inventory.copy(supportedTestsByResponder=mapOf("7E8" to
            setOf(1,2,3,256,257,Int.MAX_VALUE,-1)))
        val rows=ObdMode08Definition.inventoryEvents(forged)
        assertEquals(setOf(1,2,3),rows.map { it.tid }.toSet())
        assertTrue(rows.none { it.executionAuthorized })
    }

    @Test fun provisionalStatusAndCorrelatedNrcNeverAuthorizeOrRetry() {
        val def=ObdMode08Definition
        for(tid in 1..3){
            assertEquals(ObdMode08Definition.TidStatus.UNKNOWN,def.status(tid,null))
            assertEquals(ObdMode08Definition.TidStatus.UNSUPPORTED,def.status(tid,false))
        }
        assertEquals(ObdMode08Definition.TidStatus.SUPPORTED_VERIFIED,def.status(1,true))
        for(tid in 2..3){
            val initial=ObdMode08Definition.TidStatus.PROVISIONAL_UNVERIFIED
            assertEquals(initial,def.status(tid,true))
            for(nrc in listOf(0x11,0x12,0x13,0x31,0x22,0x33,0x78)){
                val raw="7E8 03 7F 08 %02X".format(nrc)
                val event=def.observeTid(tid,true,raw,listOf(0x7f,8,nrc),"7E8",true)
                assertEquals(raw,event.rawResponse)
                assertEquals(nrc,event.nrc)
                assertFalse(event.retryAllowed)
                assertFalse(event.executionAuthorized)
                assertEquals(when(nrc){
                    0x11,0x12->ObdMode08Definition.TidStatus.UNSUPPORTED
                    0x13,0x31->ObdMode08Definition.TidStatus.SPEC_INCOMPLETE
                    else->initial
                },event.status)
                assertNull(def.observeTid(tid,true,raw,listOf(0x7f,8,nrc)).nrc)
            }
        }
    }

    @Test fun inventoryStatusSeparatesRespondersAndNeverInfersAbsenceFromMissingPage() = runBlocking {
        val inventory=ObdMode08Discovery.discover(false){_,_->
            "7E8 480060000000\n7E9 480080000000"
        }
        val rows=ObdMode08Definition.inventoryEvents(inventory)
        assertEquals(ObdMode08Definition.TidStatus.PROVISIONAL_UNVERIFIED,
            rows.single { it.tid==2&&it.responder=="7E8" }.status)
        assertEquals(ObdMode08Definition.TidStatus.UNSUPPORTED,
            rows.single { it.tid==2&&it.responder=="7E9" }.status)
        assertTrue(rows.none { it.executionAuthorized||it.retryAllowed })
        val missing=ObdMode08Discovery.discover(false){_,_->"NO DATA"}
        assertTrue(ObdMode08Definition.inventoryEvents(missing).all {
            it.status==ObdMode08Definition.TidStatus.UNKNOWN
        })
    }

    @Test fun inventoryEventsPreserveLaterPagesAndUnresolvedPeer() = runBlocking {
        val inventory=ObdMode08Discovery.discover(false){command,_->
            when(command){
                "0800"->"7E8 480050000001\n7E9 7F0811"
                "0820"->"7E8 482080000000"
                else->error("unexpected $command")
            }
        }
        val events=ObdMode08Definition.inventoryEvents(inventory)
        assertEquals(ObdMode08Definition.TidStatus.UNKNOWN,
            events.single { it.tid==2&&it.responder=="7E9" }.status)
        assertEquals(ObdMode08Definition.TidStatus.PROVISIONAL_UNVERIFIED,
            events.single { it.tid==4&&it.responder=="7E8" }.status)
        val later=events.single { it.tid==33&&it.responder=="7E8" }
        assertEquals("7E8 482080000000",later.rawResponse)
        assertEquals(ObdMode08Definition.TidStatus.PROVISIONAL_UNVERIFIED,later.status)
        assertFalse(later.executionAuthorized)
        val refused=ObdMode08Discovery.discover(false){_,_->"7E8 7F0811\n7E9 7F0822"}
        val refusedEvents=ObdMode08Definition.inventoryEvents(refused)
        assertEquals(setOf("7E8","7E9"),refusedEvents.map { it.responder }.toSet())
        assertTrue(refusedEvents.all { it.status==ObdMode08Definition.TidStatus.UNKNOWN&&it.nrc==null })
        val failed=ObdMode08Discovery.discover(false,"7E8"){_,_->"NO DATA"}
        assertTrue(ObdMode08Definition.inventoryEvents(failed).all {
            it.responder=="7E8"&&it.status==ObdMode08Definition.TidStatus.UNKNOWN
        })
    }

    @Test fun inventoryEventsRevalidateRawPagesAndContinuationBySource() = runBlocking {
        val inventory=ObdMode08Discovery.discover(false){command,_->
            if(command=="0800")"7E8 480060000001" else "7E8 482080000000"
        }
        val def=ObdMode08Definition
        assertEquals(def.status(33,true),def.inventoryEvents(inventory).single { it.tid==33 }.status)
        for(raw in listOf("7E8 480000000001","7E9 480060000001",
            "7E8 480060000001\nCAN ERROR","7E8 480060000001\n7E8 7F0822")) {
            val forged=inventory.copy(pages=listOf(inventory.pages[0].copy(rawResponse=raw),inventory.pages[1]))
            val rows=def.inventoryEvents(forged)
            assertTrue(rows.filter { it.tid in 1..3 }.all { it.status==def.status(it.tid,null) })
            assertTrue(rows.none { it.tid==33 })
        }
        val missingContinuation=inventory.copy(pages=listOf(inventory.pages[0].copy(
            rawResponse="7E8 480060000000",recordsByResponder=mapOf("7E8" to listOf(0x48,0,0x60,0,0,0))),
            inventory.pages[1]))
        assertTrue(def.inventoryEvents(missingContinuation).none { it.tid==33 })
        for(legacy in listOf(false,true)){
            val raw=if(legacy)"48000060000000" else "480060000000"
            val anonymous=ObdMode08Discovery.discover(legacy){_,_->raw}
            assertEquals(def.status(2,true),def.inventoryEvents(anonymous).single { it.tid==2 }.status)
            val bad=anonymous.copy(pages=listOf(anonymous.pages.single().copy(rawResponse="NO DATA")))
            assertTrue(def.inventoryEvents(bad).all { it.status==def.status(it.tid,null) })
        }
    }

    @Test fun anonymousInventoryCannotInventContinuationAcrossUnrelatedPages() = runBlocking {
        val def=ObdMode08Definition
        for(legacy in listOf(false,true)){
            fun page(base:String,bitmap:String)="48"+base+(if(legacy)"00" else "")+bitmap
            val inventory=ObdMode08Discovery.discover(legacy){command,_->
                if(command.startsWith("0800"))page("00","80000001") else page("20","80000000")
            }
            assertEquals(def.status(33,true),def.inventoryEvents(inventory).single { it.tid==33 }.status)
            val badFirst=inventory.pages.first().copy(
                rawResponse=page("00","80000000"),
                positiveRecords=listOf((page("00","80000000")).chunked(2).map { it.toInt(16) }))
            val invalid=inventory.copy(pages=listOf(badFirst,inventory.pages.last()))
            assertEquals(def.status(33,null),def.inventoryEvents(invalid).single { it.tid==33 }.status)
            val omitted=inventory.copy(pages=listOf(inventory.pages.last()))
            assertEquals(def.status(33,null),def.inventoryEvents(omitted).single { it.tid==33 }.status)
            val mixed=inventory.pages.first().let { first ->
                val extra=page("00","40000000")
                first.copy(rawResponse=first.rawResponse+"\n"+extra,
                    positiveRecords=first.positiveRecords+listOf(extra.chunked(2).map { it.toInt(16) }))
            }
            assertEquals(def.status(33,null),def.inventoryEvents(inventory.copy(
                pages=listOf(mixed,inventory.pages.last()))).single { it.tid==33 }.status)
        }
    }

    @Test fun historicalControlDefinitionsAndRepliesDoNotAuthorizeExecution() {
        val d = ObdMode08Definition
        fun reply(tid: Int, legacy: Boolean, vararg bytes: Int) =
            d.classify(tid,legacy,bytes.map { it.toByte() }.toByteArray())
        for (tid in 0..255) {
            assertEquals(tid in 1..2,d.key(tid)!=null)
            assertEquals(tid in 1..3,d.documentaryKey(tid)!=null)
        }
        assertEquals("inducement-system-reinitialization",d.documentaryKey(3))
        for(legacy in listOf(false,true)){
            assertNull(d.requestPayload(3,legacy))
            assertEquals("INVALID_OR_INCOMPLETE_REQUEST",
                d.classifyExchange(byteArrayOf(8,3),legacy,byteArrayOf(0x48,3)).reason)
        }
        assertNull(SafeObdRequestPolicy.parse("0803"))
        for (tid in -1..256) for (legacy in listOf(false,true)) {
            val request=d.requestPayload(tid,legacy)
            if(tid !in 1..2) {
                assertNull(request)
                continue
            }
            val expected=if(legacy) byteArrayOf(8,tid.toByte(),0,0,0,0,0)
                else byteArrayOf(8,tid.toByte())
            assertArrayEquals(expected,request)
            val response=expected.copyOf().also { it[0]=0x48 }
            assertEquals("ACKNOWLEDGED",d.classifyExchange(expected,legacy,response).outcome)
            assertEquals("INVALID_OR_INCOMPLETE_REQUEST",d.classifyExchange(expected,!legacy,response).reason)
            assertEquals("INVALID_OR_INCOMPLETE_REQUEST",d.classifyExchange(expected+byteArrayOf(0),legacy,response).reason)
            assertEquals("INVALID_OR_INCOMPLETE_REQUEST",d.classifyExchange(expected.copyOf().also { it[0]=9 },legacy,response).reason)
            if(legacy)assertEquals("INVALID_OR_INCOMPLETE_REQUEST",d.classifyExchange(
                expected.copyOf().also { it[6]=1 },true,response).reason)
        }
        for (tid in 1..2) {
            assertEquals("ACKNOWLEDGED",reply(tid,false,0x48,tid).outcome)
            assertEquals("ACKNOWLEDGED",reply(tid,true,0x48,tid,0,0,0,0,0).outcome)
            assertEquals("NRC_22",reply(tid,false,0x7F,8,0x22).reason)
            assertEquals("LEGACY_DATA_A_9A",reply(tid,true,0x48,tid,0x9A,0,0,0,0).reason)
            for (legacy in listOf(false,true)) {
                for(nrc in 0..255) {
                    val result=reply(tid,legacy,0x7F,8,nrc)
                    assertEquals(if(nrc in listOf(0,0x78))"UNCERTAIN" else "REFUSED",result.outcome)
                    assertEquals(when(nrc){
                        0->"INVALID_OR_INCOMPLETE_RESPONSE"
                        0x78->"NRC_78_PENDING"
                        else->"NRC_%02X".format(java.util.Locale.ROOT,nrc)
                    },result.reason)
                }
                assertEquals("INVALID_OR_INCOMPLETE_RESPONSE",reply(tid,legacy,0x7F,8,0x78,0).reason)
                assertEquals("INVALID_OR_INCOMPLETE_RESPONSE",reply(tid,legacy,0x7F,9,0x78).reason)
                assertEquals("UNCERTAIN",reply(tid,legacy,0x7F,9,0x22).outcome)
                assertEquals("UNCERTAIN",reply(tid,legacy).outcome)
            }
            assertEquals("UNCERTAIN",reply(tid,false,0x48,3-tid).outcome)
            assertEquals("UNCERTAIN",reply(tid,false,0x48,tid,0).outcome)
            assertEquals("UNCERTAIN",reply(tid,true,0x48,tid,0,0,1,0,0).outcome)
            assertEquals("UNCERTAIN",reply(tid,true,0x48,tid).outcome)
        }
        assertEquals("UNCERTAIN",reply(3,false,0x48,3).outcome)
    }

    @Test fun dpfAssessmentDoesNotPromoteTelemetryToAuthorization() {
        val d = ObdMode08Definition
        fun row(mode: Int, id: Int, vararg data: Int) = ObdMode08Definition.DpfObservation(
            listOf(mode,id),listOf(mode+0x40,id)+data.toList(),true)
        val bitmap=row(8,0,0x40,0,0,0)
        val fuel=row(1,0x51,4)
        val state=row(1,0x8B,3,2,0,0,0,0,0)
        val speed=row(1,0x0D,0)
        val rpm=row(1,0x0C,0x0C,0x80)
        val rows=listOf(bitmap,fuel,state,speed,rpm)
        val result=d.assessDpf(rows)
        assertEquals("ADVERTISED",result.support)
        assertEquals(4,result.fuelType)
        assertEquals("NOT_IN_PROGRESS",result.regeneration)
        assertEquals("ACTIVE",result.regenerationType)
        assertEquals(0,result.speedKmh)
        assertEquals(800.0,result.rpm!!,0.0)
        assertEquals("OEM_CONDITIONS_REQUIRED",result.reason)
        assertFalse(result.activationAuthorized)
        assertEquals("TID_02_NOT_ADVERTISED",d.assessDpf(listOf(row(8,0,0x80,0,0,0))).reason)
        assertEquals("TID_02_UNVERIFIED",d.assessDpf(rows+bitmap).reason)
        assertEquals("OPERATING_EVIDENCE_INCOMPLETE",d.assessDpf(rows+state).reason)
        assertEquals("OPERATING_EVIDENCE_INCOMPLETE",d.assessDpf(rows-rpm+rpm.copy(accepted=false)).reason)
        for (a in 0..255) for (b in 0..255) {
            val r=d.assessDpf(listOf(row(1,0x8B,a,b,0,0,0,0,0)))
            val valid=a and 0x80==0 && b and 0xF0==0
            assertEquals(if(!valid||a and 1==0)"UNVERIFIED" else if(b and 1!=0)"IN_PROGRESS" else "NOT_IN_PROGRESS",r.regeneration)
            assertEquals(if(!valid||a and 2==0)"UNVERIFIED" else if(b and 2!=0)"ACTIVE" else "PASSIVE",r.regenerationType)
            assertFalse(r.activationAuthorized)
        }
        assertEquals("REGENERATION_ALREADY_IN_PROGRESS",d.assessDpf(rows-state+row(1,0x8B,1,1,0,0,0,0,0)).reason)
        val legacy=ObdMode08Definition.DpfObservation(listOf(8,0,0,0,0,0,0),listOf(0x48,0,0,0x40,0,0,0),true)
        assertEquals("ADVERTISED",d.assessDpf(listOf(legacy),true).support)
        assertEquals("UNVERIFIED",d.assessDpf(listOf(legacy)).support)
        assertEquals("UNVERIFIED",d.assessDpf(listOf(legacy.copy(response=listOf(0x48,0,1,0x40,0,0,0))),true).support)
    }

    @Test fun compareDpfObservationsDoesNotInferCompletion() {
        val d = ObdMode08Definition
        val inactive = d.assessDpf(listOf(
            ObdMode08Definition.DpfObservation(listOf(8,0),listOf(0x48,0,0x40,0,0,0),true),
            ObdMode08Definition.DpfObservation(listOf(1,0x51),listOf(0x41,0x51,4),true),
            ObdMode08Definition.DpfObservation(listOf(1,0x8B),listOf(0x41,0x8B,3,2,0,0,0,0,0),true)))
        val active = inactive.copy(regeneration="IN_PROGRESS")
        assertEquals("OBSERVED_INACTIVE_TO_ACTIVE",d.compareDpfState(inactive,active))
        assertEquals("OBSERVED_ACTIVE_TO_INACTIVE",d.compareDpfState(active,inactive))
        assertEquals("NO_OBSERVED_STATE_CHANGE",d.compareDpfState(active,active))
        assertEquals("NO_OBSERVED_STATE_CHANGE",d.compareDpfState(inactive,inactive))
        assertEquals("FUEL_TYPE_CHANGED",d.compareDpfState(inactive,active.copy(fuelType=1)))
        for (invalid in listOf(active.copy(fuelType=null),active.copy(regeneration="UNVERIFIED"),
            active.copy(regeneration="UNKNOWN"),active.copy(support="NOT_ADVERTISED"))) {
            assertEquals("INSUFFICIENT_EVIDENCE",d.compareDpfState(inactive,invalid))
            assertEquals("INSUFFICIENT_EVIDENCE",d.compareDpfState(invalid,active))
        }
        assertFalse(active.activationAuthorized)
        assertFalse(inactive.activationAuthorized)
    }

    @Test fun dpfMeasurementsReuseSupportedSignalsWithoutInferringSensorPlacement() {
        val d=ObdMode08Definition
        fun row(pid:Int,vararg data:Int)=ObdMode08Definition.DpfObservation(
            listOf(1,pid),listOf(0x41,pid)+data.toList(),true)
        val pressure=row(0x7A,1,0xFF,0x9C,0,0,0,0)
        val thermal=row(0x7C,1,0x01,0xF4,0,0,0,0,0,0)
        val egt=row(0x98,1,0x01,0xF4,0,0,0,0,0,0)
        val stats=row(0x8B,0x70,0,255,1,44,0,100)
        val particles=row(0x86,3,0,80,0,160)
        val counters=row(0xC6,0x0E,0,0,5,0,6,0,7)
        val extra=d.assessDpf(listOf(particles,counters))
        val extraValues=extra.measurements.associateBy { it.name }
        assertEquals(5,extraValues.size)
        assertEquals(1.0,extraValues.getValue("pm-mass-concentration-bank-1-sensor-1").number,0.0)
        assertEquals(2.0,extraValues.getValue("pm-mass-concentration-bank-2-sensor-1").number,0.0)
        assertEquals(5.0,extraValues.getValue("dpf-removal-blocked-engine-hours").number,0.0)
        assertEquals(7.0,extraValues.getValue("particulate-control-monitoring-fault-engine-hours").number,0.0)
        assertTrue(d.assessDpf(listOf(particles,particles,counters.copy(accepted=false))).measurements.isEmpty())
        assertFalse(extra.activationAuthorized)
        val assessment=d.assessDpf(listOf(pressure,thermal,egt,stats))
        val values=assessment.measurements.associateBy { it.name }
        assertEquals(6,values.size)
        assertEquals(-1.0,values.getValue("dpf-bank-1-delta").number,0.0)
        assertEquals(10.0,values.getValue("dpf-bank-1-inlet-temperature").number,0.0)
        assertEquals(10.0,values.getValue("egt-bank-1-sensor-5").number,0.0)
        assertEquals(100.0,values.getValue("dpf-regeneration-trigger").number,0.0)
        assertEquals(300.0,values.getValue("dpf-regeneration-interval").number,0.0)
        assertEquals(100.0,values.getValue("dpf-regeneration-distance").number,0.0)
        assertFalse(assessment.activationAuthorized)
        assertEquals("UNVERIFIED",assessment.regeneration)
        assertTrue(d.assessDpf(listOf(pressure,pressure)).measurements.isEmpty())
        assertTrue(d.assessDpf(listOf(pressure.copy(accepted=false))).measurements.isEmpty())
        assertTrue(d.assessDpf(listOf(row(0x7A,0x80,0,0,0,0,0,0))).measurements.isEmpty())
    }

    @Test fun scrHistoryOfflineReviewDoesNotCertifyDeclaredContext() {
        val d=ObdMode08Definition
        val before="4188812143000A270E0014001E0028"
        val after="418800303200000000000C0014001E"
        val review=d.reviewScrHistoryHex(before,after,2)
        assertEquals("CONSISTENT_SINGLE_ROTATION",review.outcome)
        assertEquals(2,review.declaredDistanceKm)
        assertEquals("OBSERVED_ACTIVE_TO_INACTIVE",review.inducementTransition)
        val activeAfter=after.replaceRange(4,6,"80")
        val inactiveBefore=before.replaceRange(4,6,"00")
        assertEquals("OBSERVED_STILL_ACTIVE",d.reviewScrHistoryHex(before,activeAfter,2).inducementTransition)
        assertEquals("OBSERVED_INACTIVE_TO_ACTIVE",d.reviewScrHistoryHex(inactiveBefore,activeAfter,2).inducementTransition)
        assertEquals("OBSERVED_STILL_INACTIVE",d.reviewScrHistoryHex(inactiveBefore,after,2).inducementTransition)
        assertEquals("UNVERIFIED",d.reviewScrHistoryHex("42"+before.drop(2),after,2).inducementTransition)
        assertEquals("OBSERVED_ACTIVE_TO_INACTIVE",d.reviewScrHistoryHex(before,after,3).inducementTransition)
        assertTrue(review.conditionalOnly)
        assertFalse(review.contextVerified)
        assertFalse(review.reinitializationVerified)
        assertEquals("DISTANCE_COUNTER_MISMATCH",d.reviewScrHistoryHex(before,after,3).outcome)
        assertEquals("INVALID_HISTORY_RECORD",d.reviewScrHistoryHex("42"+before.drop(2),after,2).outcome)
        for(bad in listOf(before.dropLast(1),before.lowercase(),before.replaceFirst("A","G")+"00")){
            assertTrue(runCatching { d.reviewScrHistoryHex(bad,after,2) }.isFailure)
        }
        assertTrue(runCatching { d.reviewScrHistoryHex(before,after,-1) }.isFailure)
    }

    @Test fun scrHistoryAuditDistinguishesCounterLossFromUnverifiedRotation() {
        val before=listOf(0x41,0x88,0x81,0x21,0x43,0,10,0,100,0,20,0,30,0,40)
        val after=before.toMutableList().also { it[2]=0;it[6]=11;it[8]=102 }
        fun check(expected:String,changed:List<Int> = after,distance:Int?=2,scope:Boolean=true) =
            assertEquals(expected,ObdMode08Definition.auditScrHistory(before,changed,scope,distance))
        fun changed(index:Int,value:Int)=after.toMutableList().also { it[index]=value }
        check("CONSISTENT_WITHIN_BLOCK")
        check("CONTEXT_UNVERIFIED",scope=false)
        check("CONTEXT_UNVERIFIED",distance=null)
        check("DISTANCE_COUNTER_MISMATCH",distance=9900)
        check("DISTANCE_COUNTER_MISMATCH",distance=19900)
        check("ROTATION_UNVERIFIED",distance=39900)
        val boundary=before.toMutableList().also { it[7]=0x27;it[8]=0x0E }
        val rotated=listOf(0x41,0x88,0,0x30,0x32,0,0,0,0,0,12,0,20,0,30)
        fun rotation(expected:String,record:List<Int> = rotated,km:Int=2) =
            assertEquals(expected,ObdMode08Definition.auditScrHistory(boundary,record,true,km))
        fun changedRotation(index:Int,value:Int)=rotated.toMutableList().also { it[index]=value }
        rotation("CONSISTENT_SINGLE_ROTATION")
        rotation("DISTANCE_COUNTER_MISMATCH",km=3)
        rotation("ACTIVE_COUNTER_MISMATCH",changedRotation(10,13))
        rotation("ACTIVE_COUNTER_MISMATCH",changedRotation(10,9))
        rotation("CURRENT_HISTORY_BITS_LOST",changedRotation(3,0x20))
        rotation("OLDER_HISTORY_CHANGED",changedRotation(4,0x42))
        rotation("OLDER_HISTORY_CHANGED",changedRotation(12,21))
        rotation("ROTATION_UNVERIFIED",km=30002)
        val twice=listOf(0x41,0x88,0,0x50,0x23,0,0,0,0,0,70,0,12,0,20)
        val thrice=listOf(0x41,0x88,0,0x60,0x35,0,0,0,0,0,80,0,70,0,12)
        rotation("CONSISTENT_RETAINED_HISTORY",twice,10002)
        rotation("CONSISTENT_RETAINED_HISTORY",thrice,20002)
        rotation("CURRENT_HISTORY_BITS_LOST",twice.toMutableList().also { it[4]=0x22 },10002)
        rotation("OLDER_HISTORY_CHANGED",twice.toMutableList().also { it[14]=21 },10002)
        rotation("ACTIVE_COUNTER_MISMATCH",thrice.toMutableList().also { it[14]=13 },20002)
        val next=rotated.toMutableList().also { it[6]=1;it[8]=1 }
        rotation("CONSISTENT_SINGLE_ROTATION",next,3)
        check("INVALID_HISTORY_RECORD",after.dropLast(1))
        check("DISTANCE_COUNTER_MISMATCH",changed(8,101))
        check("ACTIVE_COUNTER_MISMATCH",changed(6,9))
        check("ACTIVE_COUNTER_MISMATCH",changed(6,13))
        check("CURRENT_HISTORY_BITS_LOST",changed(3,0x20))
        check("OLDER_HISTORY_CHANGED",changed(3,0x41))
        check("OLDER_HISTORY_CHANGED",changed(14,39))
        val stationary=before.toMutableList().also { it[3]=0x23 }
        check("STATIONARY_HISTORY_CHANGE_UNVERIFIED",stationary,distance=0)
        check("OLDER_HISTORY_CHANGED",stationary.toMutableList().also { it[14]=39 },distance=0)
        check("OLDER_HISTORY_CHANGED",stationary.toMutableList().also { it[3]=0x43 },distance=0)
        check("CONSISTENT_WITHIN_BLOCK",before,distance=0)
    }

    @Test fun inducementAssessmentRetainsOnlyCorrelatedSupportedPidEvidence() {
        val d=ObdMode08Definition
        fun row(mode:Int,pid:Int,data:List<Int>)=
            ObdMode08Definition.DpfObservation(listOf(mode,pid),listOf(mode+0x40,pid)+data,true)
        val bitmap=row(8,0,listOf(0x20,0,0,0))
        val nox=row(1,0x94,listOf(1,1)+List(10){0})
        val particulate=row(1,0xC6,listOf(1,1)+List(6){0})
        val lamps=row(1,0xC8,listOf(0x24))
        val scr=row(1,0x88,listOf(0x81)+List(12){0})
        val reagent=row(1,0x85,listOf(4,0,0,0,0,255,0,0,0,0))
        val reagentAssessment=d.assessInducement(listOf(bitmap,reagent))
        assertEquals(100.0,reagentAssessment.measurements.single { it.name=="reagent-level" }.number,0.0)
        assertTrue(d.assessInducement(listOf(bitmap,reagent,reagent)).measurements.isEmpty())
        assertTrue(d.assessInducement(listOf(bitmap,reagent.copy(accepted=false))).measurements.isEmpty())
        val scrAssessment=d.assessInducement(listOf(bitmap,scr))
        assertEquals("ACTIVE",scrAssessment.states.single { it.name=="scr-inducement-active" }.code)
        assertEquals(5,scrAssessment.measurements.size)
        assertFalse(scrAssessment.activationAuthorized)
        assertEquals("418881000000000000000000000000",scrAssessment.scrHistoryPduHex)
        assertNull(d.assessInducement(listOf(bitmap,scr,scr)).scrHistoryPduHex)
        assertNull(d.assessInducement(listOf(bitmap,scr.copy(accepted=false))).scrHistoryPduHex)
        val invalidCounter=scr.copy(response=scr.response!!.toMutableList().also { it[6]=1 })
        val invalidHistory=d.assessInducement(listOf(bitmap,invalidCounter,reagent))
        assertNull(invalidHistory.scrHistoryPduHex)
        assertTrue(invalidHistory.states.none { it.pid==0x88 })
        assertTrue(invalidHistory.measurements.none { it.pid==0x88 })
        assertEquals(100.0,invalidHistory.measurements.single { it.name=="reagent-level" }.number,0.0)
        assertEquals("ADVERTISED",invalidHistory.support)
        for(index in listOf(7,9,11,13)){
            val excessive=scr.copy(response=scr.response!!.toMutableList().also {
                it[index]=0x27;it[index+1]=0x11
            })
            val result=d.assessInducement(listOf(bitmap,excessive))
            assertNull(result.scrHistoryPduHex)
            assertTrue(result.states.isEmpty()&&result.measurements.isEmpty())
        }
        assertTrue(d.assessInducement(listOf(bitmap,scr,scr)).states.isEmpty())
        val invalidScr=row(1,0x88,listOf(1)+List(12){0})
        assertTrue(d.assessInducement(listOf(bitmap,invalidScr)).states.isEmpty())
        assertTrue(d.assessInducement(listOf(bitmap,invalidScr)).measurements.isEmpty())
        val result=d.assessInducement(listOf(bitmap,nox,particulate,lamps))
        assertEquals("ADVERTISED",result.support)
        assertFalse(result.activationAuthorized)
        assertEquals("WIRE_CONTRACT_AND_OEM_CONDITIONS_REQUIRED",result.reason)
        assertEquals("ACTIVE",result.states.single { it.name=="nox-warning" }.code)
        assertEquals("ACTIVE",result.states.single { it.name=="particulate-warning" }.code)
        assertEquals("BLINK",result.states.single { it.name=="particulate-control-warning-lamp" }.code)
        assertEquals("ON",result.states.single { it.name=="nox-control-warning-lamp" }.code)
        assertEquals("UNVERIFIED",d.assessInducement(listOf(bitmap,bitmap)).support)
        assertEquals("NOT_ADVERTISED",d.assessInducement(listOf(row(8,0,listOf(0x40,0,0,0)))).support)
        for(bad in listOf(nox.copy(accepted=false),nox.copy(response=nox.response!!.dropLast(1)),
            nox.copy(response=listOf(0x41,0x94,0xC1,1)+List(10){0}))) {
            assertTrue(d.assessInducement(listOf(bitmap,bad)).states.isEmpty())
        }
        assertTrue(d.assessInducement(listOf(bitmap,nox,nox)).states.isEmpty())
        val bytes=bitmap.response!!
        val inventory=ObdMode08Inventory(setOf(3),true,listOf(
            ObdMode08Page(0,"0800","480020000000",listOf(bytes),mapOf("7E8" to bytes))),
            "7E8",mapOf("7E8" to setOf(3)))
        val read=ObdMode01Read(0xC8,"41C824",listOf(ObdMode01Observation("7E8",listOf(0x24),true,1)))
        fun project(scoped:Map<String,Set<Int>>,reads:List<ObdMode01Read> = listOf(read))=
            d.projectInducementByResponder(inventory,reads,scoped,"7E8",setOf(0xC8)).getValue("7E8")
        assertEquals(3,project(mapOf("7E8" to setOf(0xC8))).states.size)
        assertTrue(project(mapOf("7E9" to setOf(0xC8))).states.isEmpty())
        assertTrue(project(mapOf("7E8" to setOf(0xC8)),listOf(read,read)).states.isEmpty())
        assertTrue(d.projectInducementByResponder(inventory,listOf(read),emptyMap(),"7E9").isEmpty())
    }

    @Test fun physicalFallbackCannotOverrideExplicitSourceInventory() {
        val bytes=listOf(0x48,0,0x40,0,0,0)
        val inventory=ObdMode08Inventory(setOf(2),true,
            listOf(ObdMode08Page(0,"0800","480040000000",listOf(bytes),mapOf("7E8" to bytes))),"7E8")
        val reads=listOf(ObdMode01Read(0x0D,"410D00",
            listOf(ObdMode01Observation("7E8",listOf(0),true,1))))
        fun project(scoped:Map<String,Set<Int>>) =
            ObdMode08Definition.projectDpfByResponder(inventory,reads,scoped,"7E8",setOf(0x0D))
                .getValue("7E8")
        assertNull(project(mapOf("7E8" to emptySet(),"7E9" to setOf(0x0D))).speedKmh)
        assertNull(project(mapOf("7E9" to setOf(0x0D))).speedKmh)
        assertEquals(0,project(mapOf("7E8" to setOf(0x0D))).speedKmh)
        assertEquals(0,project(emptyMap()).speedKmh)
    }

    @Test fun mode08AcceptsAddressedPduWithoutPciAndKeepsRespondersSeparate() = runBlocking {
        for (first in listOf(
            "7E8 48 00 80 00 00 01\n7E9 06 48 00 40 00 00 00",
            "7E8 480080000001 7E9 06 48 00 40 00 00 00")) {
            val result = ObdMode08Discovery.discover(false, requireAddressed = true) { cmd, _ ->
                when (cmd) {
                    "0800" -> first
                    "0820" -> "7E8 48 20 80 00 00 00"
                    else -> error("Unexpected request $cmd")
                }
            }
            assertTrue(result.complete)
            assertEquals(mapOf("7E8" to setOf(1,33), "7E9" to setOf(2)), result.supportedTestsByResponder)
        }
        val invalid = ObdMode08Discovery.discover(false, requireAddressed = true) { _, _ ->
            "7E8 48 00 80 00 00 00\n7E8 7F 08 22\n7E9 48 00 40 00 00 00"
        }
        assertFalse(invalid.complete)
        assertEquals(mapOf("7E9" to setOf(2)), invalid.supportedTestsByResponder)
    }

    @Test fun mode08DpfProjectionReusesStrictAddressedLongMode01Pdu() = runBlocking {
        val inventory = ObdMode08Discovery.discover(false, "7E8") { _, _ ->
            "7E8 48 00 40 00 00 00"
        }
        assertTrue(inventory.complete)
        val data = listOf(1,1,0xF4,0,0,0,0,0,0)
        val read = ObdMode01Read(0x98, "7E8 41 98 01 01 F4 00 00 00 00 00 00",
            listOf(ObdMode01Observation("7E8",data,true,1)))
        fun assess(rows: List<ObdMode01Read>) =
            ObdMode08Definition.projectDpfByResponder(inventory,rows,
                mapOf("7E8" to setOf(0x98)), "7E8").getValue("7E8")
        val good = assess(listOf(read))
        assertEquals("ADVERTISED",good.support)
        assertEquals(10.0,good.measurements.single { it.name=="egt-bank-1-sensor-5" }.number,0.0)
        assertFalse(good.activationAuthorized)
        assertTrue(assess(listOf(read.copy(rawResponse=read.rawResponse+"\n7E8 7F 01 22"))).measurements.isEmpty())
        assertTrue(assess(listOf(read.copy(rawResponse=read.rawResponse.replace("7E8","7E9")))).measurements.isEmpty())
        assertTrue(assess(listOf(read.copy(rawResponse=read.rawResponse.dropLast(3)))).measurements.isEmpty())
    }

    @Test fun regenerationAdvertisementStaysReadOnly() = runBlocking {
        val commands = mutableListOf<String>()
        val inventory = ObdMode08Discovery.discover(false,"7E8") { command,_ ->
            commands += command
            "4800C0000000"
        }
        assertEquals(setOf(1,2),inventory.supportedTests)
        assertEquals(listOf("0800"),commands)
        assertTrue(inventory.complete)
    }

    @Test fun canInventoryReadsContinuationWithoutSendingAnyActuation() = runBlocking {
        val commands = mutableListOf<String>()
        val result = ObdMode08Discovery.discover(false, "7E8") { command, _ ->
            commands += command
            when (command) {
                "0800" -> "0800\r480080000001\r>"
                "0820" -> "482040000000"
                else -> error("Unexpected request " + command)
            }
        }
        assertEquals(listOf("0800", "0820"), commands)
        assertEquals(setOf(1, 34), result.supportedTests)
        assertEquals("7E8", result.physicalResponder)
        assertEquals(mapOf("7E8" to setOf(1,34)), result.supportedTestsByResponder)
        assertTrue(result.complete)
    }

    @Test fun physicalInventoryRejectsForeignAndConflictingSupportPages() = runBlocking {
        suspend fun scan(first: String, continuation: String = "482080000000", responder: String = "7E9") =
            ObdMode08Discovery.discover(false, responder) { command, _ ->
                when(command) {
                    "0800" -> first
                    "0820" -> continuation
                    else -> error("Unexpected request $command")
                }
            }
        val foreign = scan("7E8 06 48 00 80 00 00 00")
        assertFalse(foreign.complete)
        assertTrue(foreign.supportedTests.isEmpty())
        assertEquals(1, foreign.pages.size)
        assertTrue(foreign.pages.single().rawResponse.contains("7E8"))
        val mixed = scan("7E9 06 48 00 80 00 00 00\n7E8 06 48 00 40 00 00 00")
        assertTrue(mixed.supportedTests.isEmpty())
        val conflicting = scan("7E9 06 48 00 80 00 00 00\n7E9 06 48 00 40 00 00 00")
        assertTrue(conflicting.supportedTests.isEmpty())
        val partial = scan("480080000001", "7E8 06 48 20 80 00 00 00")
        assertEquals(setOf(1), partial.supportedTests)
        assertFalse(partial.complete)
        assertTrue(partial.pages.last().positiveRecords.isEmpty())
        val valid = scan("18DAF110 06 48 00 80 00 00 00", responder = "18DAF110")
        assertEquals(setOf(1),valid.supportedTests)
        assertTrue(valid.complete)
    }

    @Test fun functionalContinuationMustBelongToEcuThatAdvertisedIt() = runBlocking {
        suspend fun scan(next: String) = ObdMode08Discovery.discover(false) { command, _ ->
            when(command) {
                "0800" -> "7E8 06 48 00 80 00 00 01\n7E9 06 48 00 40 00 00 00"
                "0820" -> next
                else -> error("Unexpected request $command")
            }
        }
        val valid = scan("7E8 06 48 20 80 00 00 00")
        assertEquals(setOf(1,2,33),valid.supportedTests)
        assertEquals(mapOf("7E8" to setOf(1,33), "7E9" to setOf(2)), valid.supportedTestsByResponder)
        assertEquals(setOf("7E8"), valid.pages.last().recordsByResponder.keys)
        assertTrue(valid.complete)
        for (next in listOf("7E9 06 48 20 40 00 00 00","482080000000","NO DATA")) {
            val partial=scan(next)
            assertEquals(setOf(1,2),partial.supportedTests)
            assertFalse(partial.complete)
            assertTrue(partial.pages.last().positiveRecords.isEmpty())
        }
        val mixed=scan("7E8 06 48 20 80 00 00 00\n7E9 06 48 20 40 00 00 00")
        assertEquals(setOf(1,2,33),mixed.supportedTests)
        assertFalse(mixed.complete)
    }

    @Test fun partialFunctionalInventoryContinuesOnlyVerifiedAdvertisers() = runBlocking {
        val commands = mutableListOf<String>()
        val result = ObdMode08Discovery.discover(false,requireAddressed=true) { cmd,_ ->
            commands += cmd
            when(cmd) {
                "0800" -> "7E8 06 48 00 80 00 00 01\n7EB 05 48 00 40 00 00"
                "0820" -> "7E8 06 48 20 80 00 00 01\n7EB 06 48 20 40 00 00 01"
                "0840" -> "7E8 06 48 40 40 00 00 00"
                else -> error("Unexpected request $cmd")
            }
        }
        assertEquals(listOf("0800","0820","0840"),commands)
        assertFalse(result.complete)
        assertEquals(setOf(1,33,66),result.supportedTests)
        assertEquals(mapOf("7E8" to setOf(1,33,66)),result.supportedTestsByResponder)
        assertTrue(result.pages.all { it.recordsByResponder.keys == setOf("7E8") })
    }

    @Test fun repeatedAddressedControlPagesAreNotUniqueEvidence() = runBlocking {
        val repeated = "7E8 06 48 00 40 00 00 00"
        val result = ObdMode08Discovery.discover(false, "7E8") { _,_ ->
            repeated + "\n" + repeated
        }
        assertFalse(result.complete)
        assertTrue(result.supportedTests.isEmpty())
        assertTrue(result.pages.single().recordsByResponder.isEmpty())
        assertEquals(repeated + "\n" + repeated, result.pages.single().rawResponse)
        val mixed = ObdMode08Discovery.discover(false) { _,_ ->
            repeated + "\n" + repeated + "\n7E9 06 48 00 80 00 00 00"
        }
        assertFalse(mixed.complete)
        assertEquals(mapOf("7E9" to setOf(1)), mixed.supportedTestsByResponder)
    }

    @Test fun anonymousContinuationCannotMergeUnidentifiedResponders() = runBlocking {
        for (legacy in listOf(false, true)) {
            fun reply(base: String, bitmap: String) =
                "48" + base + (if (legacy) "00" else "") + bitmap
            val commands = mutableListOf<String>()
            val partial = ObdMode08Discovery.discover(legacy) { cmd,_ ->
                commands += cmd
                reply("00","80000001") + "\n" + reply("00","40000000")
            }
            assertEquals(1, commands.size)
            assertFalse(partial.complete)
            assertEquals(setOf(1,2), partial.supportedTests)
            assertTrue(partial.supportedTestsByResponder.isEmpty())
            val lateMixed = ObdMode08Discovery.discover(legacy) { cmd,_ ->
                if (cmd.startsWith("0800")) reply("00","80000001")
                else reply("20","80000000") + "\n" + reply("20","40000000")
            }
            assertFalse(lateMixed.complete)
            assertEquals(setOf(1), lateMixed.supportedTests)
            assertEquals(2, lateMixed.pages.size)
            assertTrue(lateMixed.pages.last().positiveRecords.isEmpty())
            val terminal = ObdMode08Discovery.discover(legacy) { _,_ ->
                reply("00","80000000") + "\n" + reply("00","40000000")
            }
            assertTrue(terminal.complete)
            assertEquals(setOf(1,2), terminal.supportedTests)
        }
    }

    @Test fun adapterErrorsCannotBecomeSupportedControlTests() = runBlocking {
        val result=ObdMode08Discovery.discover(false,"7E9") { _,_ -> "480080000000\nCAN ERROR" }
        assertFalse(result.complete)
        assertTrue(result.supportedTests.isEmpty())
    }

    @Test fun legacyUsesFiveZeroDataBytesAndRequiresZeroFiller() = runBlocking {
        val result = ObdMode08Discovery.discover(true) { command, _ ->
            assertEquals("08000000000000", command)
            "48000080000000"
        }
        assertEquals(setOf(1), result.supportedTests)
        assertTrue(result.supportedTestsByResponder.isEmpty())
        assertTrue(result.complete)
        val malformed = ObdMode08Discovery.discover(true) { _, _ -> "48000180000000" }
        assertTrue(malformed.supportedTests.isEmpty())
        assertFalse(malformed.complete)
    }

    @Test fun finalContinuationCannotWrapToAnotherPage() = runBlocking {
        val result = ObdMode08Discovery.discover(false) { command, _ ->
            "48" + command.substring(2) + "80000001"
        }
        assertFalse(result.complete)
        assertEquals(8, result.pages.size)
        assertTrue(result.pages.last().positiveRecords.isEmpty())
    }

    @Test fun functionalCanRetriesOnlyBitmapNoDataWithinOriginalDeadline() = runBlocking {
        val commands = mutableListOf<String>()
        val counts = mutableMapOf<String,Int>()
        val result = ObdMode08Discovery.discover(false,requireAddressed=true,retryNoData=true) { cmd,_ ->
            commands += cmd
            val attempt=counts.getOrDefault(cmd,0)+1
            counts[cmd]=attempt
            if (attempt==1) "NO DATA" else "7E8 06 48 "+cmd.substring(2)+" 80 00 00 01"
        }
        assertEquals(listOf("0800","0800","0820","0820","0840"),commands)
        assertFalse(result.complete)
        assertEquals(setOf(1,33),result.supportedTests)
        assertEquals(listOf("NO DATA","7E8 06 48 00 80 00 00 01"),result.pages.first().rawAttempts)
        for (raw in listOf("7F0878","7F0811","CAN ERROR","NO DATA\nCAN ERROR","?")) {
            var calls=0
            val rejected=ObdMode08Discovery.discover(false,requireAddressed=true,retryNoData=true) { _,_ ->
                calls++
                raw
            }
            assertEquals(1,calls)
            assertFalse(rejected.complete)
        }
        var now=0L
        var calls=0
        val late=ObdMode08Discovery.discover(false,budgetMs=100,clockMs={now},
            requireAddressed=true,retryNoData=true) { _,timeout ->
            if (++calls==1) {
                now+=20
                "NO DATA"
            } else {
                assertEquals(80L,timeout)
                now+=timeout
                "7E8 06 48 00 40 00 00 00"
            }
        }
        assertEquals(2,calls)
        assertFalse(late.complete)
        assertTrue(late.supportedTests.isEmpty())
        assertEquals(2,late.pages.single().rawAttempts.size)
    }

    @Test fun deadlineDoesNotTransmitAnotherInventoryPage() = runBlocking {
        var now = 0L
        val commands = mutableListOf<String>()
        val result = ObdMode08Discovery.discover(false, budgetMs = 100L, clockMs = { now }) { cmd, timeout ->
            commands += cmd
            assertEquals(100L, timeout)
            now += timeout
            "480080000001"
        }
        assertEquals(listOf("0800"), commands)
        assertFalse(result.complete)
        assertTrue(result.supportedTests.isEmpty())
        assertEquals("480080000001",result.pages.single().rawResponse)
        assertTrue(result.pages.single().positiveRecords.isEmpty())
    }

    @Test fun lateTerminalBitmapAndClockReversalAreNotAdmitted() = runBlocking {
        for (advance in listOf(100L,101L,-1L)) {
            var now = 0L
            val result = ObdMode08Discovery.discover(false, "7E8", budgetMs=100,clockMs={now}) { _,_ ->
                now += advance
                "480040000000"
            }
            assertFalse(result.complete)
            assertTrue(result.supportedTests.isEmpty())
            assertTrue(result.pages.single().recordsByResponder.isEmpty())
            assertEquals("480040000000",result.pages.single().rawResponse)
        }
        var now = 0L
        val partial = ObdMode08Discovery.discover(false,"7E8",budgetMs=100,clockMs={now}) { cmd,_ ->
            if(cmd=="0800") {
                now += 10
                "480080000001"
            } else {
                now += 90
                "482040000000"
            }
        }
        assertFalse(partial.complete)
        assertEquals(setOf(1),partial.supportedTests)
        assertEquals(2,partial.pages.size)
        assertTrue(partial.pages.last().positiveRecords.isEmpty())
        now=0L
        val overExchange = ObdMode08Discovery.discover(false,"7E8",budgetMs=10000,clockMs={now}) { _,_ ->
            now+=2501
            "480040000000"
        }
        assertFalse(overExchange.complete)
        assertTrue(overExchange.supportedTests.isEmpty())
    }

    @Test fun mixedOrMissingResponsesDoNotProveCompleteInventory() = runBlocking {
        val result = ObdMode08Discovery.discover(false) { command, _ ->
            when (command) {
                "0800" -> "480080000001"
                "0820" -> "7F0811"
                else -> error("Unexpected request " + command)
            }
        }
        assertEquals(setOf(1), result.supportedTests)
        assertFalse(result.complete)
        assertEquals(2, result.pages.size)
        val wrong = ObdMode08Discovery.discover(false) { _, _ -> "480180000000" }
        assertFalse(wrong.complete)
        assertTrue(wrong.supportedTests.isEmpty())
    }

    @Test fun ambiguousFirstPageCannotEstablishDpfOrInducementSupport() {
        val d = ObdMode08Definition
        val bytes = listOf(0x48,0,0x60,0,0,0)
        val page = ObdMode08Page(0,"0800","480060000000",listOf(bytes),
            mapOf("7E8" to bytes))
        val inventory = ObdMode08Inventory(setOf(2,3),true,listOf(page),
            "7E8",mapOf("7E8" to setOf(2,3)))
        fun check(candidate:ObdMode08Inventory, expected:String) {
            val dpf = d.projectDpfByResponder(candidate,emptyList(),emptyMap(),"7E8").getValue("7E8")
            val inducement = d.projectInducementByResponder(candidate,emptyList(),emptyMap(),"7E8").getValue("7E8")
            assertEquals(expected,dpf.support)
            assertEquals(expected,inducement.support)
            assertFalse(dpf.activationAuthorized)
            assertFalse(inducement.activationAuthorized)
        }
        check(inventory,"ADVERTISED")
        check(inventory.copy(pages=listOf(page,page)),"UNVERIFIED")
        check(inventory.copy(pages=listOf(page,page.copy(command="0820"))),"UNVERIFIED")
        check(inventory.copy(pages=listOf(page,page.copy(command="08000000000000"))),"UNVERIFIED")
    }

    @Test fun legacyInducementSupportRequiresExactInventoryEnvelope() {
        val d=ObdMode08Definition
        val row=ObdMode08Definition.DpfObservation(listOf(8,0,0,0,0,0,0),listOf(0x48,0,0,0x20,0,0,0),true)
        fun support(vararg rows:ObdMode08Definition.DpfObservation)=
            d.assessInducement(rows.toList(),legacy=true).support
        assertEquals("ADVERTISED",support(row))
        assertEquals("NOT_ADVERTISED",support(row.copy(response=listOf(0x48,0,0,0,0,0,0))))
        assertEquals("UNVERIFIED",support(row,row))
        assertEquals("UNVERIFIED",support(row.copy(accepted=false)))
        assertEquals("UNVERIFIED",support(row.copy(response=listOf(0x48,0,1,0x20,0,0,0))))
        assertEquals("UNVERIFIED",support(row.copy(response=listOf(0x48,0,0x20,0,0,0))))
        assertEquals("UNVERIFIED",support(row.copy(request=listOf(8,0))))
        assertEquals("UNVERIFIED",d.assessInducement(listOf(row)).support)
        assertFalse(d.assessInducement(listOf(row),legacy=true).activationAuthorized)
    }
}
