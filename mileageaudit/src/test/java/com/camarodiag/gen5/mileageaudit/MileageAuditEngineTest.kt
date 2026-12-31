package com.camarodiag.gen5.mileageaudit

import com.camarodiag.gen5.domain.model.ConfidenceLevel
import com.camarodiag.gen5.domain.model.MileageSourceReading
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class MileageAuditEngineTest {
    private fun reading(
        id: String,
        km: Double?,
        confidence: ConfidenceLevel,
        profileEvidenceReference: String? = null
    ) = MileageSourceReading(
        id, id, id, "test response", km, confidence, "test", "test", profileEvidenceReference
    )

    @Test fun standardOdometerIdentityRequiresMatchingValidVin() {
        val vin = "WF0TK3SS7PMA00001"
        val other = "WF0TK3SS7PMA00002"
        val matched = MileageAuditEngine.StandardVinStatus.MATCHED
        assertEquals(matched, MileageAuditEngine.standardVinStatus(vin, vin))
        assertEquals(matched, MileageAuditEngine.standardVinStatus("  " + vin.lowercase() + "  ", vin))
        assertEquals(MileageAuditEngine.StandardVinStatus.SELECTION_MISSING,
            MileageAuditEngine.standardVinStatus("", vin))
        assertEquals(MileageAuditEngine.StandardVinStatus.SELECTION_MISSING,
            MileageAuditEngine.standardVinStatus("INVALID", "INVALID"))
        assertEquals(MileageAuditEngine.StandardVinStatus.ECU_UNVERIFIED,
            MileageAuditEngine.standardVinStatus(vin, null))
        assertEquals(MileageAuditEngine.StandardVinStatus.ECU_UNVERIFIED,
            MileageAuditEngine.standardVinStatus(vin, vin.dropLast(1) + "I"))
        assertEquals(MileageAuditEngine.StandardVinStatus.MISMATCH,
            MileageAuditEngine.standardVinStatus(vin, other))
    }

    @Test fun selectedVehicleProjectionCannotDisplayForeignMileageOrDiscrepancy() {
        val selected = "WF0TK3SS7PMA00001"
        val other = "WF0TK3SS7PMA00002"
        val captured = MileageAuditEngine.evaluate(other, listOf(
            reading("BCM", 100000.0, ConfidenceLevel.HIGH, "verified"),
            reading("IPC", 120000.0, ConfidenceLevel.HIGH, "verified")
        ))
        assertTrue(captured.hasDiscrepancy)
        val projected = MileageAuditEngine.forSelectedVehicle(selected, captured)
        assertFalse(projected.hasDiscrepancy)
        assertEquals(0.0, projected.maxDeltaKm, 0.0)
        assertTrue(projected.readings.all { it.usableKmValue == null })
        assertEquals(captured.readings.map { it.kmValue }, projected.readings.map { it.kmValue })
        assertEquals(captured.timestamp, projected.timestamp)
        assertEquals(captured, MileageAuditEngine.forSelectedVehicle(other, captured))
        assertTrue(MileageAuditEngine.forSelectedVehicle("", captured).readings.all { it.usableKmValue == null })
    }

    @Test fun actualMileageAuditDistinguishesDisconnectedSimulationAndPhysicalChannels() {
        for (standard in listOf(false, true)) {
            for (bridge in listOf(false, true)) {
                val demo = requireNotNull(MileageAuditEngine.unavailableStandardReading(true, standard, bridge))
                assertEquals("DEMO", demo.moduleId)
                assertNull(demo.kmValue)
                assertEquals(ConfidenceLevel.UNAVAILABLE, demo.confidence)
            }
        }
        val disconnected = requireNotNull(MileageAuditEngine.unavailableStandardReading(false, false, false))
        assertEquals("NO_PHYSICAL_CONNECTION", disconnected.moduleId)
        assertNull(disconnected.kmValue)
        assertEquals(ConfidenceLevel.UNAVAILABLE, disconnected.confidence)
        assertEquals("J2534", MileageAuditEngine.unavailableStandardReading(false, false, true)?.moduleId)
        assertNull(MileageAuditEngine.unavailableStandardReading(false, true, false))
        assertNull(MileageAuditEngine.unavailableStandardReading(false, true, true))
    }

    @Test fun twoVerifiedIndependentModulesFlagLargeDifference() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("BCM", 100000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile"),
            reading("IPC", 120000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile")
        ))
        assertTrue(report.hasDiscrepancy)
        assertEquals(20000.0, report.maxDeltaKm, 0.01)
    }

    @Test fun highConfidenceWithoutVerifiedVehicleProfileDoesNotCountAsIndependent() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("BCM", 100000.0, ConfidenceLevel.HIGH),
            reading("IPC", 120000.0, ConfidenceLevel.HIGH)
        ))
        assertFalse(report.hasDiscrepancy)
    }

    @Test fun multipleReadingsFromTheSameModuleCountAsOneSource() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("BCM", 100000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile"),
            reading("BCM", 120000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile")
        ))
        assertFalse(report.hasDiscrepancy)
        assertEquals(20000.0, report.maxDeltaKm, 0.01)
    }

    @Test fun contradictoryReadingsFromOneEcuCannotManufactureIndependentDiscrepancy() {
        val reference = "GM-SI-verified-profile"
        val rows = listOf(
            reading("BCM", 100000.0, ConfidenceLevel.HIGH, reference),
            reading("bcm", 120000.0, ConfidenceLevel.HIGH, reference),
            reading("IPC", 120000.0, ConfidenceLevel.HIGH, reference)
        )
        for (ordered in listOf(rows, rows.reversed())) {
            val report = MileageAuditEngine.evaluate("VIN", ordered)
            assertFalse(report.hasDiscrepancy)
            assertEquals(20000.0, report.maxDeltaKm, 0.01)
            assertTrue(report.summaryEn.contains("Conflicting readings"))
            assertTrue(report.summaryFr.contains("BCM"))
        }
        val identical = MileageAuditEngine.evaluate("VIN", listOf(rows[0], rows[0], rows[2]))
        assertTrue(identical.hasDiscrepancy)
    }

    @Test fun twoPidsFromPowertrainDoNotCountAsIndependentProof() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("ECM_A6", 100000.0, ConfidenceLevel.MODERATE),
            reading("ECM_D3", 120000.0, ConfidenceLevel.MODERATE)
        ))
        assertFalse(report.hasDiscrepancy)
    }

    @Test fun nonFiniteOdometerValuesAreIgnored() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("BCM", Double.POSITIVE_INFINITY, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile"),
            reading("IPC", 120000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile")
        ))
        assertFalse(report.hasDiscrepancy)
        assertEquals(0.0, report.maxDeltaKm, 0.0)
    }

    @Test fun globalAReferenceRoutesDoNotConfuseSingleWireAndHighSpeed() {
        val bcm=MileageAuditEngine.Route.BCM
        val ipc=MileageAuditEngine.Route.IPC
        assertEquals(0x241,bcm.tx)
        assertEquals(0x641,bcm.rx)
        assertEquals(33,bcm.stnProtocol)
        assertEquals(0x24C,ipc.tx)
        assertEquals(0x64C,ipc.rx)
        assertEquals(63,ipc.stnProtocol)
    }

    private val bcm=MileageAuditEngine.Route.BCM
    private val ipc=MileageAuditEngine.Route.IPC
    private fun row(route:MileageAuditEngine.Route,did:Int,raw:Long,width:Int=4)=
        MileageAuditEngine.ParameterObservation(route,route.bus,route.tx,route.rx,did,
            "62"+did.toString(16).padStart(4,'0')+raw.toString(16).padStart(width*2,'0'))
    private fun capture(ms:Long,km:Double,vararg rows:MileageAuditEngine.ParameterObservation)=
        MileageAuditEngine.OdometerCapture("1G1FF3D36C9104199",ms,km,rows.toList())

    @Test fun repeatedDistanceCorrelatesButDoesNotProveIndependentStorage() {
        val before=capture(1,100000.0,row(bcm,0x1234,1000000,3),row(ipc,0x1234,6400000))
        val after=capture(2,100003.0,row(bcm,0x1234,1000030,3),row(ipc,0x1234,6400192))
        val candidates=MileageAuditEngine.correlateOdometer(before,after)
        assertEquals(2,candidates.size)
        assertEquals(setOf(MileageAuditEngine.CandidateScale.TENTH_KM,
            MileageAuditEngine.CandidateScale.KM_DIV_64),candidates.map { it.scale }.toSet())
        assertTrue(candidates.all { !it.independentStorageVerified&&it.confidence!=ConfidenceLevel.HIGH })
    }

    @Test fun rejectWrongResponderBusEchoDuplicateAndUnchangedCounter() {
        val first=row(bcm,0x1234,1000000)
        val next=row(bcm,0x1234,1000030)
        val before=capture(1,100000.0,first)
        val invalid=listOf(next.copy(responseId=ipc.rx),next.copy(bus=ipc.bus),
            next.copy(requestId=ipc.tx),next.copy(responseHex="621235"+next.responseHex.substring(6)),
            next.copy(responseHex="7F2231"),first,next.copy(responseHex=next.responseHex+"00"))
        invalid.forEach { bad ->
            assertTrue(MileageAuditEngine.correlateOdometer(before,capture(2,100003.0,bad)).isEmpty())
        }
        assertTrue(MileageAuditEngine.correlateOdometer(before,capture(2,100003.0,next,next)).isEmpty())
        assertTrue(MileageAuditEngine.correlateOdometer(before,capture(2,100001.0,next)).isEmpty())
        assertTrue(runCatching {
            MileageAuditEngine.correlateOdometer(before,
                capture(2,100003.0,next).copy(vin="1G1FA1RXXR0123456"))
        }.isFailure)
    }

    private fun plan(vararg dids:Int)=MileageAuditEngine.ExplorePlan(
        "1G1FF3D36C9104199",bcm,dids.toList(),100000.0,notes="=before",budgetMs=1000)
    private fun data(vararg bytes:Int)=bytes.map { it.toByte() }.toByteArray()

    @Test fun explicitDidListIsBoundedAndRejectsDuplicates(){
        assertEquals(listOf(0x10,0x11,0x12,0xF190),MileageAuditEngine.parseDidList("10-12, F190"))
        for(bad in listOf("0000-FFFF","0010,0010","GGGG","0002-0001","")){
            assertTrue(runCatching { MileageAuditEngine.parseDidList(bad) }.isFailure)
        }
    }

    @Test fun busyRetryAndUnsupportedDidKeepEveryRawAttempt()=runBlocking {
        var now=0L
        val waits=mutableListOf<Long>()
        var calls=0
        val result=MileageAuditEngine.explore(plan(0x1234,0x1235),true,{did,_->
            when(++calls){
                1->data(0x7F,0x22,0x21)
                2->data(0x62,0x12,0x34,0xFF,0xFF,0xFF,0xFE)
                else->{assertEquals(0x1235,did);data(0x7F,0x22,0x31)}
            }
        },{ms->waits+=ms;now+=ms},{},{now},{1000+now})
        assertTrue(result.completed)
        assertEquals(listOf(200L,100L),waits)
        assertEquals(3,result.attempts.size)
        assertEquals(0xFFFFFFFEL,result.attempts[1].unsignedBe)
        assertEquals("7F2231",result.attempts.last().rawHex)
        assertEquals(emptyList<Int>(),result.remainingDids)
        assertEquals(1,result.capture.observations.size)
        val csv=MileageAuditEngine.explorationCsv(result)
        assertTrue(csv.contains("\"'=before\""))
        assertTrue(csv.contains("\r\n"))
        assertEquals(4,csv.trimEnd().lines().size)
    }

    @Test fun pendingWrongEchoAndTimeoutNeverTransmitNextDid()=runBlocking {
        for(reply in listOf(data(0x7F,0x22,0x78),data(0x62,0x12,0x35,1),data(0x62,0x12,0x34))){
            var calls=0
            val result=MileageAuditEngine.explore(plan(0x1234,0x1235),true,{_,_->calls++;reply},
                {},{},{0L},{0L})
            assertEquals(1,calls)
            assertFalse(result.completed)
            assertTrue(result.capture.observations.isEmpty())
        }
        val offline=MileageAuditEngine.explore(plan(0x1234,0x1235),false,
            {_,_->error("unexpected bus request")},{},{},{0L},{0L})
        assertEquals("UNSUPPORTED_HARDWARE",offline.stopReason)
        assertTrue(offline.attempts.all { it.status==MileageAuditEngine.ReplyStatus.HW_UNSUPPORTED })
        val timeout=MileageAuditEngine.explore(plan(0x1234,0x1235),true,
            {_,_->throw java.util.concurrent.TimeoutException()},{},{},{0L},{0L})
        assertEquals(1,timeout.attempts.size)
        assertEquals("TIMEOUT",timeout.stopReason)
    }

    @Test fun responseBeyondExchangeDeadlineIsRetainedButNotDecoded()=runBlocking {
        var now=0L
        var calls=0
        val p=plan(0x1234,0x1235).copy(budgetMs=10000,timeoutMs=250)
        val report=MileageAuditEngine.explore(p,true,{_,timeout->
            assertEquals(250L,timeout)
            calls++
            now+=251
            data(0x62,0x12,0x34,0,1,0)
        },{now+=it},{},{now},{now})
        assertEquals(1,calls)
        assertFalse(report.completed)
        assertEquals("TIMEOUT",report.stopReason)
        assertEquals("621234000100",report.attempts.single().rawHex)
        assertNull(report.attempts.single().unsignedBe)
        assertTrue(report.capture.observations.isEmpty())
        assertEquals(p.dids,report.remainingDids)
    }

    @Test fun lateHistoryIndexCannotTriggerRecordRequests()=runBlocking {
        var now=0L
        var calls=0
        val p=plan(0x1234).copy(budgetMs=10000,timeoutMs=250)
        val report=MileageAuditEngine.collectContext(p,true,{q,timeout->
            assertEquals(250L,timeout)
            when(++calls){
                1->data(0x62,0xF1,0x90)+p.vin.toByteArray(Charsets.US_ASCII)
                2->{assertEquals(0x12,q[0].toInt());now+=251;data(0x52,1,0,0,3,0,0)}
                else->error("Late index must not schedule records")
            }
        },{now+=it},{},{now},{now})
        assertEquals(2,calls)
        assertEquals("CONTEXT_TIMEOUT",report.stopReason)
        assertEquals("LATE_RESPONSE",report.rows.last().status)
        assertEquals("52010000030000",report.rows.last().responseHex)
    }

    @Test fun terminalServiceFailureDoesNotMarkDidAsExhausted()=runBlocking {
        val p=plan(0x1234,0x1235)
        val report=MileageAuditEngine.explore(p,true,{_,_->data(0x7F,0x22,0x11)},
            {},{},{0L},{0L})
        assertEquals("NRC_11",report.stopReason)
        assertEquals(p.dids,report.remainingDids)
    }

    @Test fun vinMismatchStopsAndCannotCorrelateMileage()=runBlocking {
        var now=0L
        val result=MileageAuditEngine.explore(plan(0x1234,0xF190,0x1235),true,{did,_->
            when(did){
                0x1234->data(0x62,0x12,0x34,0x0F,0x42,0x40)
                0xF190->data(0x62,0xF1,0x90)+"1G1FA1RXXR0123456".toByteArray()
                else->error("VIN mismatch must terminate")
            }
        },{now+=it},{},{now},{now})
        assertEquals("VIN_MISMATCH",result.stopReason)
        assertEquals("1G1FA1RXXR0123456",result.observedVin)
        assertTrue(result.capture.observations.isEmpty())
        assertEquals(2,result.attempts.size)
    }

    @Test fun remainingDidsRequireCorroboratedTerminalReplyAndValidRetryHistory() {
        val p=plan(0x1234)
        val positive=MileageAuditEngine.classifyAttempt(0x1234,1,1,data(0x62,0x12,0x34,0,1,0))
        val absent=MileageAuditEngine.classifyAttempt(0x1234,1,1,data(0x7F,0x22,0x31))
        val busy=MileageAuditEngine.classifyAttempt(0x1234,1,1,data(0x7F,0x22,0x21))
        fun remaining(vararg rows:MileageAuditEngine.Attempt)=
            MileageAuditEngine.Exploration(p,1,rows.toList(),false,null).remainingDids
        assertTrue(remaining(positive).isEmpty())
        assertTrue(remaining(absent).isEmpty())
        assertTrue(remaining(busy,positive.copy(attempt=2)).isEmpty())
        assertEquals(p.dids,remaining(positive.copy(rawHex="621235000100")))
        assertEquals(p.dids,remaining(absent.copy(rawHex="7F1931")))
        assertEquals(p.dids,remaining(positive.copy(attempt=2)))
        assertEquals(p.dids,remaining(positive,absent.copy(attempt=2)))
        assertEquals(p.dids,remaining(busy.copy(rawHex="7F1921"),positive.copy(attempt=2)))
        fun eligible(vararg rows:MileageAuditEngine.Attempt)=
            MileageAuditEngine.Exploration(p,1,rows.toList(),false,null)
        assertEquals(1,eligible(busy,positive.copy(attempt=2)).capture.observations.size)
        val invalid=listOf(
            eligible(positive.copy(attempt=2)),
            eligible(absent,positive.copy(attempt=2)),
            eligible(busy.copy(rawHex="7F1921"),positive.copy(attempt=2)),
            eligible(positive,absent.copy(attempt=2))
        )
        for (capture in invalid) {
            assertTrue(capture.capture.observations.isEmpty())
            assertTrue(capture.attempts.all { MileageAuditEngine.candidateConversions(capture,it).isEmpty() })
            assertTrue(MileageAuditEngine.reviewHistory(emptyList(),capture).isEmpty())
        }
    }

    @Test fun vinOnlyProbeNeverSendsAnyDidsOrFaultHistoryAndExportsNoDisplayedKm()=runBlocking {
        val p=plan().copy(displayedKm=0.0,includeFaultHistory=false,identityOnly=true)
        assertTrue(p.valid)
        assertFalse(p.copy(identityOnly=false).valid)
        assertFalse(p.copy(displayedKm=1.0).valid)
        assertFalse(p.copy(includeFaultHistory=true).valid)
        assertFalse(p.copy(dids=listOf(0x1234)).valid)
        val requests=mutableListOf<String>()
        val vinReply=data(0x62,0xF1,0x90)+p.vin.toByteArray(Charsets.US_ASCII)
        val initial=MileageAuditEngine.collectContext(p,true,{ q,_ ->
            requests+=q.joinToString("") { "%02X".format(it.toInt() and 255) }
            vinReply
        },{},{},{0L},{1L})
        val scan=MileageAuditEngine.explore(p,true,{_,_->error("Unexpected DID")},{},{},{0L},{2L})
        val final=MileageAuditEngine.collectContext(p,false,{ q,_ ->
            requests+=q.joinToString("") { "%02X".format(it.toInt() and 255) }
            vinReply
        },{},{},{0L},{3L})
        val report=scan.copy(context=initial.rows+final.rows.map {
            it.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN)
        })
        assertEquals(listOf("22F190","22F190"),requests)
        assertTrue(report.completed)
        assertTrue(report.vinRechecked)
        assertTrue(report.capture.observations.isEmpty())
        assertTrue(report.remainingDids.isEmpty())
        val json=MileageAuditEngine.explorationsJsonl(listOf(report))
        assertTrue(json.contains("\"dash_km_ref\":null"))
        assertTrue(json.contains("\"identity_only\":true"))
        assertFalse(json.contains("\"candidate_correlation_eligible\":true"))
    }

    @Test fun inventorySeparatesConnectorAvailabilityFromActualPastEcuEvidence() {
        val p=plan(0x1234)
        val attempt=MileageAuditEngine.classifyAttempt(0x1234,1,1,data(0x62,0x12,0x34,0,1,0))
        val row=MileageAuditEngine.Exploration(p,1,listOf(attempt),false,null)
        val disconnected=row.copy(startedAtMs=2,attempts=listOf(attempt.copy(
            status=MileageAuditEngine.ReplyStatus.NO_PHYSICAL_CONNECTION,rawHex=null,
            unsignedBe=null,byteLength=null)),stopReason="NO_PHYSICAL_CONNECTION")
        val unrelated=row.copy(startedAtMs=3,plan=p.copy(vin="1G1FA1RXXR0123456",route=ipc))
        fun inventory(vararg reports:MileageAuditEngine.Exploration)=MileageAuditEngine.routeInventory(p.vin,reports.toList(),
            mapOf(bcm to MileageAuditEngine.RouteAvailability.DISCONNECTED,
                ipc to MileageAuditEngine.RouteAvailability.HARDWARE_UNSUPPORTED))
        val entries=inventory(row,disconnected,unrelated)
        assertEquals(MileageAuditEngine.Route.entries.size,entries.size)
        val actual=entries.single { it.route==bcm }
        assertEquals(MileageAuditEngine.RouteAvailability.DISCONNECTED,actual.availability)
        assertEquals(MileageAuditEngine.RouteEvidence.RESPONSE_OBSERVED,actual.evidence)
        assertEquals(1L,actual.captureStartedAtMs)
        assertEquals(1,actual.positiveDids)
        assertEquals(1,actual.candidateDids)
        assertEquals(0,actual.remainingDids)
        val missing=entries.single { it.route==ipc }
        assertEquals(MileageAuditEngine.RouteAvailability.HARDWARE_UNSUPPORTED,missing.availability)
        assertEquals(MileageAuditEngine.RouteEvidence.NOT_OBSERVED,missing.evidence)
        assertNull(missing.captureStartedAtMs)
        val conflict=row.copy(startedAtMs=4,stopReason="VIN_MISMATCH")
        assertEquals(MileageAuditEngine.RouteEvidence.IDENTITY_CONFLICT,
            inventory(row,conflict).single { it.route==bcm }.evidence)
    }

    @Test fun latestRouteAttemptDoesNotReplaceHistoricalWireEvidence() {
        val p=plan(0x1234)
        val old=MileageAuditEngine.Exploration(p,1,listOf(
            MileageAuditEngine.classifyAttempt(0x1234,1,1,data(0x62,0x12,0x34,0,1,0))),false,null)
        val timeout=MileageAuditEngine.Exploration(p,2,emptyList(),false,"CONTEXT_TIMEOUT")
        val recent=MileageAuditEngine.summarizeRouteAttempt(timeout)
        val inventory=MileageAuditEngine.routeInventory(p.vin,listOf(old),emptyMap(),mapOf(bcm to recent))
        val entry=inventory.single { it.route==bcm }
        assertEquals(MileageAuditEngine.RouteEvidence.RESPONSE_OBSERVED,entry.evidence)
        assertEquals(1L,entry.captureStartedAtMs)
        assertEquals(2L,entry.lastAttempt?.startedAtMs)
        assertEquals(MileageAuditEngine.RouteAttemptOutcome.TIMEOUT,entry.lastAttempt?.outcome)
        val other=inventory.single { it.route==ipc }
        assertNull(other.lastAttempt)
        val foreign=recent.copy(vin="1G1FA1RXXR0123456")
        assertEquals(1L,MileageAuditEngine.routeInventory(p.vin,listOf(old),emptyMap(),
            mapOf(bcm to foreign)).single { it.route==bcm }.lastAttempt?.startedAtMs)
        val running=MileageAuditEngine.summarizeRouteAttempt(timeout.copy(stopReason=null),running=true)
        assertEquals(MileageAuditEngine.RouteAttemptOutcome.IN_PROGRESS,running.outcome)
        val export=MileageAuditEngine.routeInventoryJson(p.vin,3,inventory)
        assertTrue(export.contains("\"last_attempt_outcome\":\"TIMEOUT\""))
        assertTrue(export.contains("\"evidence_timestamp_ms\":1"))
    }

    @Test fun routeRejectionCountsOnlyCorroboratedRequestedDids() {
        val p=plan(0x1234,0x1235)
        val nrc=MileageAuditEngine.classifyAttempt(0x1234,1,1,data(0x7F,0x22,0x31))
        val falseNrc=nrc.copy(did=0x1235,rawHex="7F2211")
        val summary=MileageAuditEngine.summarizeRouteAttempt(
            MileageAuditEngine.Exploration(p,1,listOf(nrc,nrc.copy(attempt=2),falseNrc),false,"CANCELLED"))
        assertEquals(1,summary.unsupportedDids)
        assertEquals(MileageAuditEngine.RouteAttemptOutcome.CANCELLED,summary.outcome)
    }

    @Test fun inventoryPreservesMeasurementWhenLaterProbeOnlyReadsVinAndExportsAllRoutes() {
        val p=plan(0x1234)
        val attempt=MileageAuditEngine.classifyAttempt(0x1234,1,1,data(0x62,0x12,0x34,0,1,0))
        val measurement=MileageAuditEngine.Exploration(p,1,listOf(attempt),false,null)
        val rawVin="62F190"+p.vin.map { "%02X".format(it.code) }.joinToString("")
        val vinRow=MileageAuditEngine.ContextObservation(2,MileageAuditEngine.ContextKind.VIN,
            "22F190",rawVin,"POSITIVE",p.vin)
        val probe=MileageAuditEngine.Exploration(p.copy(dids=emptyList(),displayedKm=0.0,
            includeFaultHistory=false,identityOnly=true),2,emptyList(),true,null,listOf(vinRow,
            vinRow.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN)))
        val inventory=MileageAuditEngine.routeInventory(p.vin,listOf(measurement,probe),emptyMap())
        val bcmEntry=inventory.single { it.route==bcm }
        assertEquals(MileageAuditEngine.RouteEvidence.VIN_RECHECKED,bcmEntry.evidence)
        assertEquals(2L,bcmEntry.captureStartedAtMs)
        assertEquals(1L,bcmEntry.measurementStartedAtMs)
        assertEquals(1,bcmEntry.positiveDids)
        assertEquals(1,bcmEntry.candidateDids)
        val exported=MileageAuditEngine.routeInventoryJson(p.vin,3,inventory)
        assertTrue(exported.contains("\"fresh_ecu_scan\":false"))
        assertTrue(exported.contains("\"reference_routes_only\":true"))
        assertTrue(exported.contains("\"independent_storage_verified\":false"))
        assertTrue(exported.contains("\"current_connector_availability\":\"DISCONNECTED\""))
        assertTrue(exported.contains("\"evidence_timestamp_ms\":2"))
        assertTrue(exported.contains("\"measurement_timestamp_ms\":1"))
        assertTrue(exported.contains("\"historical_evidence\":\"NOT_OBSERVED\""))
        for(route in MileageAuditEngine.Route.entries)
            assertTrue(exported.contains("\"route\":\"${route.name}\""))
        assertThrows(IllegalArgumentException::class.java){
            MileageAuditEngine.routeInventoryJson(p.vin,3,inventory.dropLast(1))
        }
    }

    @Test fun didOnlyPlanRetainsVinVerificationWithoutSendingFaultHistoryRequests()=runBlocking {
        val p=plan(0x1234).copy(includeFaultHistory=false)
        val requests=mutableListOf<String>()
        val result=MileageAuditEngine.collectContext(p,true,{ q,_ ->
            val hex=q.joinToString("") { "%02X".format(it.toInt() and 255) }
            requests+=hex
            when(hex) {
                "22F190"->data(0x7F,0x22,0x31)
                "1A90"->data(0x5A,0x90)+p.vin.toByteArray(Charsets.US_ASCII)
                else->error("Unexpected fault history request")
            }
        },{},{},{0L},{0L})
        assertEquals(listOf("22F190","1A90"),requests)
        assertNull(result.stopReason)
        assertEquals(p.vin,result.rows.last().vin)
        val report=MileageAuditEngine.Exploration(p,0,emptyList(),false,null,result.rows)
        assertTrue(MileageAuditEngine.explorationsJsonl(listOf(report))
            .contains("\"fault_history_requested\":false"))
        assertTrue(MileageAuditEngine.explorationsJsonl(listOf(report.copy(plan=p.copy(includeFaultHistory=true))))
            .contains("\"fault_history_requested\":true"))
        assertTrue(MileageAuditEngine.explorationCsv(report).lineSequence().first().endsWith("fault_history_requested,identity_only,comparison_outcome,comparison_review_before_width,comparison_vin_rechecked"))
    }

    @Test fun gmVinFallbackAndFailureRecordIndexUseExactGmwShapes()=runBlocking {
        var now=0L
        val requests=mutableListOf<String>()
        val p=plan(0x1234).copy(budgetMs=10000)
        val report=MileageAuditEngine.collectContext(p,true,{q,_->
            val key=q.joinToString(""){"%02X".format(it.toInt() and 255)}
            requests+=key
            when(key){
                "22F190"->data(0x7F,0x22,0x31)
                "1A90"->data(0x5A,0x90)+p.vin.toByteArray(Charsets.US_ASCII)
                "1201"->data(0x52,1,0,0,3,0,0)
                "120200030000"->data(0x52,2,0,3,0,0,0x12,0x34,0x56)
                else->error("Unadvertised record: $key")
            }
        },{now+=it},{},{now},{now})
        assertNull(report.stopReason)
        assertEquals(listOf("22F190","1A90","1201","120200030000"),requests)
        assertEquals(p.vin,report.rows[1].vin)
        assertEquals("520200030000123456",report.rows.last().responseHex)
        val scan=MileageAuditEngine.Exploration(p,0,emptyList(),true,null,report.rows)
        assertEquals(p.vin,scan.observedVin)
        assertTrue(scan.capture.observations.isEmpty())
        assertTrue(MileageAuditEngine.explorationCsv(scan).contains("GM_FAILURE_RECORD"))
    }

    @Test fun unsupportedGmHistoryFallsBackToExplicitUdsSnapshotAndNoGuessedRecord()=runBlocking {
        var now=0L
        val requests=mutableListOf<String>()
        val p=plan(0x1234).copy(budgetMs=10000)
        val report=MileageAuditEngine.collectContext(p,true,{q,_->
            val key=q.joinToString(""){"%02X".format(it.toInt() and 255)}
            requests+=key
            when(key){
                "22F190"->data(0x62,0xF1,0x90)+p.vin.toByteArray(Charsets.US_ASCII)
                "1201"->data(0x7F,0x12,0x11)
                "1903"->data(0x59,3,3,0,0,1)
                "190403000001"->data(0x59,4,3,0,0,0x28,1,1,0x12,0x34,0x56)
                "1902FF"->data(0x59,2,0xFF,3,0,0,0x28)
                "1906030000FF"->data(0x59,6,3,0,0,0x28,1,0x12,0x34)
                else->error("Unexpected request: $key")
            }
        },{now+=it},{},{now},{now})
        assertNull(report.stopReason)
        assertEquals(listOf("22F190","1201","1903","190403000001","1902FF","1906030000FF"),requests)
        assertEquals(MileageAuditEngine.ContextKind.UDS_EXTENDED,report.rows.last().kind)
    }

    @Test fun wrongVinOrMalformedInventoryStopsBeforeReadingRecords()=runBlocking {
        var now=0L
        var calls=0
        val p=plan(0x1234).copy(budgetMs=10000)
        val mismatch=MileageAuditEngine.collectContext(p,true,{_,_->
            calls++;data(0x62,0xF1,0x90)+"1G1FA1RXXR0123456".toByteArray()
        },{now+=it},{},{now},{now})
        assertEquals("VIN_MISMATCH",mismatch.stopReason)
        assertEquals(1,calls)
        val malformed=MileageAuditEngine.collectContext(p,true,{q,_->
            if(q[0]==0x22.toByte())data(0x62,0xF1,0x90)+p.vin.toByteArray()
            else data(0x52,1,0,1)
        },{now+=it},{},{now},{now})
        assertEquals("INVALID_CONTEXT_RESPONSE",malformed.stopReason)
        assertEquals(2,malformed.rows.size)
    }

    @Test fun finalGmVinObserverCannotPublishAfterContextChanges()=runBlocking {
        var now=0L
        var active=true
        val p=plan(0x1234)
        var calls=0
        var cancelled=false
        try{
            MileageAuditEngine.collectContext(p,false,{q,_->
                calls++
                if(q[0]==0x22.toByte())data(0x7F,0x22,0x31)
                else data(0x5A,0x90)+p.vin.toByteArray(Charsets.US_ASCII)
            },{now+=it},{if(!active)throw java.util.concurrent.CancellationException("Context changed")},
                {now},{now},{rows->if(rows.last().vin==p.vin)active=false})
        }catch(_:java.util.concurrent.CancellationException){cancelled=true}
        assertTrue(cancelled)
        assertEquals(2,calls)
    }

    @Test fun finalDidObserverCannotCompleteCancelledPass()=runBlocking {
        var active=true
        var cancelled=false
        val reports=mutableListOf<MileageAuditEngine.Exploration>()
        try{
            MileageAuditEngine.explore(plan(0x1234),true,{_,_->data(0x62,0x12,0x34,0,1,0)},
                {},{if(!active)throw java.util.concurrent.CancellationException("Context changed")},
                {0L},{0L},onUpdate={report->reports+=report;active=false})
        }catch(_:java.util.concurrent.CancellationException){cancelled=true}
        assertTrue(cancelled)
        assertTrue(reports.isNotEmpty())
        assertTrue(reports.none { it.completed })
        assertEquals("CANCELLED",reports.last().stopReason)
    }

    @Test fun conflictingOrMalformedAttemptVinBlocksCandidateEvenInImportedReport(){
        val p=plan(0x1234)
        val numeric=MileageAuditEngine.classifyAttempt(0x1234,1,10L,data(0x62,0x12,0x34,0,1,0))
        val other=MileageAuditEngine.classifyAttempt(0xF190,1,11L,
            data(0x62,0xF1,0x90)+"1G1FA1RXXR0123456".toByteArray(Charsets.US_ASCII))
        val verified=listOf(
            MileageAuditEngine.ContextObservation(1,MileageAuditEngine.ContextKind.VIN,"1A90",("5A90"+p.vin.map { "%02X".format(it.code) }.joinToString("")),"POSITIVE",p.vin),
            MileageAuditEngine.ContextObservation(12,MileageAuditEngine.ContextKind.FINAL_VIN,"1A90",("5A90"+p.vin.map { "%02X".format(it.code) }.joinToString("")),"POSITIVE",p.vin))
        for(row in listOf(other,other.copy(rawHex="62F190NOT_HEX"))){
            val report=MileageAuditEngine.Exploration(p,0,listOf(numeric,row),true,null,verified)
            assertTrue(report.identityConflict)
            assertTrue(report.capture.observations.isEmpty())
        }
    }

    @Test fun usageRatioRequiresDocumentedLifetimeHoursAndNeverSignalsFraud(){
        val hours=MileageAuditEngine.HourObservation(MileageAuditEngine.Route.ECM,0x1234,
            1000,1000.0,MileageAuditEngine.HourScope.CURRENT_CYCLE,"test")
        assertNull(MileageAuditEngine.usageAverageKmh(12000.0,hours))
        assertNull(MileageAuditEngine.usageAverageKmh(12000.0,hours.copy(scope=MileageAuditEngine.HourScope.UNKNOWN)))
        val lifetime=hours.copy(scope=MileageAuditEngine.HourScope.LIFETIME)
        assertNull(MileageAuditEngine.usageAverageKmh(12000.0,lifetime.copy(definitionReference=null)))
        assertEquals(12.0,MileageAuditEngine.usageAverageKmh(12000.0,lifetime)!!,0.001)
        val counter=MileageAuditEngine.classifyAttempt(0x1234,1,0L,data(0x62,0x12,0x34,0,1,0))
        assertEquals(7,MileageAuditEngine.candidateConversions(counter).size)
        assertEquals(4.0,MileageAuditEngine.candidateConversions(counter)[MileageAuditEngine.CandidateScale.KM_DIV_64]!!,0.001)
        for (invalid in listOf(counter.copy(rawHex=null),
            counter.copy(rawHex="621235000100"),counter.copy(unsignedBe=1L),
            counter.copy(byteLength=4),counter.copy(attempt=3),
            counter.copy(wireEvidence=com.camarodiag.gen5.domain.model.DiagnosticWireEvidence.capture("ELM","BUFFER FULL")))) {
            assertTrue(MileageAuditEngine.candidateConversions(invalid).isEmpty())
        }
    }

    @Test fun exportRetainsMultiEcuPassesAndExplicitIdentityConflict(){
        val p=plan(0x1234)
        val observation=MileageAuditEngine.classifyAttempt(0x1234,1,11L,data(0x62,0x12,0x34,0,1,0))
        fun vin(kind:MileageAuditEngine.ContextKind,value:String,status:String="POSITIVE")=
            MileageAuditEngine.ContextObservation(10,kind,"1A90","5A90"+value.map { "%02X".format(it.code) }.joinToString(""),status,value)
        val first=MileageAuditEngine.Exploration(p,1,listOf(observation),true,null,listOf(
            vin(MileageAuditEngine.ContextKind.VIN,p.vin),
            vin(MileageAuditEngine.ContextKind.FINAL_VIN,p.vin)))
        assertTrue(first.vinRechecked)
        val wrong=first.copy(plan=p.copy(route=MileageAuditEngine.Route.IPC),startedAtMs=2,
            completed=false,stopReason="FINAL_VIN_MISMATCH",
            context=listOf(vin(MileageAuditEngine.ContextKind.FINAL_VIN,"1G1FA1RXXR0123456","VIN_MISMATCH")))
        assertFalse(wrong.vinRechecked)
        assertTrue(wrong.capture.observations.isEmpty())
        val csv=MileageAuditEngine.explorationsCsv(listOf(first,wrong))
        assertTrue(csv.contains("FINAL_VIN_MISMATCH"))
        assertEquals(6,csv.trimEnd().lines().size)
        val jsonl=MileageAuditEngine.explorationsJsonl(listOf(first,wrong))
        assertEquals(5,jsonl.trimEnd().lines().size)
        assertTrue(jsonl.contains("\"vin_rechecked\":true"))
        assertTrue(jsonl.contains("\"independent_storage_verified\":false"))
        assertTrue(jsonl.contains("\"ecu_name\":\"IPC\""))
        val empty=first.copy(context=emptyList(),attempts=emptyList(),completed=false,stopReason="CANCELLED")
        assertTrue(MileageAuditEngine.explorationCsv(empty).contains("CANCELLED"))
    }

    @Test fun exportedIdentityAndCandidateFlagsKeepRawValuesSeparateFromVerifiedMileage(){
        val p=plan(0x1234).copy(notes="\tplain")
        val row=MileageAuditEngine.classifyAttempt(0x1234,1,1L,data(0x62,0x12,0x34,0,1,0))
        val report=MileageAuditEngine.Exploration(p,0,listOf(row),true,null)
        fun json(r:MileageAuditEngine.Exploration)=MileageAuditEngine.explorationsJsonl(listOf(r))
        assertTrue(json(report).contains("\"context_vin_status\":\"UNVERIFIED\""))
        assertTrue(json(report).contains("\"candidate_correlation_eligible\":true"))
        assertTrue(json(report).contains("\"independent_storage_verified\":false"))
        val conflict=report.copy(completed=false,stopReason="VIN_MISMATCH")
        assertTrue(json(conflict).contains("\"identity_conflict\":true"))
        assertTrue(json(conflict).contains("\"candidate_correlation_eligible\":false"))
        assertTrue(json(conflict).contains("\"raw_hex\":\"621234000100\""))
        val duplicate=report.copy(attempts=listOf(row,row))
        assertFalse(json(duplicate).contains("\"candidate_correlation_eligible\":true"))
        assertTrue(MileageAuditEngine.explorationCsv(report).contains("\"'\tplain\""))
    }

    @Test fun bridgeRouteMismatchIsNotAnUnsupportedHardwareClaim()=runBlocking {
        for(reason in listOf(MileageAuditEngine.ReplyStatus.ROUTE_RECONFIGURATION_REQUIRED,
            MileageAuditEngine.ReplyStatus.NO_PHYSICAL_CONNECTION)){
            val report=MileageAuditEngine.explore(plan(0x1234),false,{_,_->error("Unexpected physical request")},
                {},{},{0L},{0L},unavailableStatus=reason)
            assertEquals(reason.name,report.stopReason)
            assertEquals(reason,report.attempts.single().status)
            assertFalse(report.linkResponseObserved)
        }
    }

    @Test fun usableMileageEligibilityRejectsUnverifiedNonFiniteAndNegativeValues() {
        val valid=reading("ECM_A6",100000.0,ConfidenceLevel.MODERATE)
        assertEquals(100000.0,requireNotNull(valid.usableKmValue),0.0)
        assertEquals(0.0,requireNotNull(valid.copy(kmValue=0.0).usableKmValue),0.0)
        for (invalid in listOf(valid.copy(confidence=ConfidenceLevel.UNAVAILABLE),
            valid.copy(kmValue=null),valid.copy(kmValue=Double.NaN),
            valid.copy(kmValue=Double.POSITIVE_INFINITY),valid.copy(kmValue=-1.0))) {
            assertNull(invalid.usableKmValue)
            val report=MileageAuditEngine.evaluate("",listOf(invalid))
            assertTrue(report.summaryEn.contains("No reliable total-odometer"))
            assertEquals(listOf(invalid),report.readings)
        }
    }

    @Test fun unverifiedRawOdometerDoesNotCountAsUsableMileage() {
        val raw = reading("ECM_A6", 100000.0, ConfidenceLevel.UNAVAILABLE)
        val report = MileageAuditEngine.evaluate("", listOf(raw))
        assertEquals(listOf(raw),report.readings)
        assertFalse(report.hasDiscrepancy)
        assertTrue(report.summaryEn.contains("No reliable total-odometer"))
    }

    @Test fun exportDistinguishesFinalOnlyAndInterruptedVinChecks() {
        val p=plan(0x1234)
        val initial=MileageAuditEngine.ContextObservation(1,MileageAuditEngine.ContextKind.VIN,
            "1A90",("5A90"+p.vin.map { "%02X".format(it.code) }.joinToString("")),"POSITIVE",p.vin)
        val final=initial.copy(timestampMs=2,kind=MileageAuditEngine.ContextKind.FINAL_VIN)
        val report=MileageAuditEngine.Exploration(p,0,emptyList(),false,"INITIAL_VIN_UNVERIFIED",listOf(final))
        fun json(r:MileageAuditEngine.Exploration)=MileageAuditEngine.explorationsJsonl(listOf(r))
        assertTrue(json(report).contains("\"context_vin_status\":\"FINAL_ONLY\""))
        assertTrue(json(report.copy(context=listOf(initial,final)))
            .contains("\"context_vin_status\":\"BOTH_OBSERVED_INCOMPLETE\""))
        assertFalse(report.vinRechecked)
    }

    @Test fun declaredVinWithoutMatchingRawEvidenceCannotVerifyCapture() {
        val p=plan(0x1234)
        val valid=MileageAuditEngine.ContextObservation(1,MileageAuditEngine.ContextKind.VIN,
            "1A90",("5A90"+p.vin.map { "%02X".format(it.code) }.joinToString("")),"POSITIVE",p.vin)
        val row=MileageAuditEngine.classifyAttempt(0x1234,1,1L,data(0x62,0x12,0x34,0,1,0))
        for (invalid in listOf(valid.copy(responseHex=null),valid.copy(responseHex="5A90"),
            valid.copy(requestHex="22F190"),valid.copy(responseHex="5A90"+"41".repeat(17)))) {
            val report=MileageAuditEngine.Exploration(p,0,listOf(row),true,null,listOf(valid,
                invalid.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN)))
            assertTrue(report.identityConflict)
            assertFalse(report.vinRechecked)
            assertTrue(report.capture.observations.isEmpty())
        }
    }

    @Test fun contextTimeoutIsNotAProtocolRejection()=runBlocking {
        val p=plan(0x1234)
        val report=MileageAuditEngine.collectContext(p,true,{_,_->throw java.net.SocketTimeoutException()},
            {},{},{0L},{0L})
        assertEquals("CONTEXT_TIMEOUT",report.stopReason)
        assertEquals("TIMEOUT",report.rows.single().status)
        assertNull(report.rows.single().responseHex)
        assertEquals("APPLICATION_OVERSIZE",
            MileageAuditEngine.classifyAttempt(0x1234,1,0,ByteArray(4096)).detail)
    }

    @Test fun rejectedWireEvidenceIsExportedButNeverDecoded()=runBlocking {
        val p=plan(0x1234,0x1235)
        val raw="7E8 04 62 12\r\nBUFFER FULL"
        val evidence=com.camarodiag.gen5.domain.model.DiagnosticWireEvidence.capture("ELM",raw)
        val failure=com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException(evidence,IllegalStateException())
        var calls=0
        val report=MileageAuditEngine.explore(p,true,{_,_->calls++;throw failure},
            {},{},{0L},{0L})
        assertEquals(1,calls)
        assertEquals("WIRE_REJECTED",report.attempts.single().detail)
        assertNull(report.attempts.single().rawHex)
        assertTrue(report.capture.observations.isEmpty())
        val json=MileageAuditEngine.explorationsJsonl(listOf(report))
        assertTrue(json.contains("\"wire_transport\":\"ELM\""))
        assertTrue(json.contains("BUFFER FULL"))
        assertTrue(json.contains("\"candidate_correlation_eligible\":false"))
        val context=MileageAuditEngine.collectContext(p,true,{_,_->throw failure},
            {},{},{0L},{0L})
        assertEquals("CONTEXT_WIRE_REJECTED",context.stopReason)
        assertEquals(raw,context.rows.single().wireEvidence?.text)
        val large=com.camarodiag.gen5.domain.model.DiagnosticWireEvidence.capture("STN","X".repeat(40000))
        assertTrue(large.truncated)
        assertEquals(40000,large.originalCharacters)
        assertEquals(32768,large.text.length)
    }

    @Test fun interactiveHypothesesUseSameEvidenceAsExport() {
        val p=plan(0x1234)
        val valid=MileageAuditEngine.classifyAttempt(0x1234,1,1L,data(0x62,0x12,0x34,0,1,0))
        val report=MileageAuditEngine.Exploration(p,0,listOf(valid),true,null)
        assertTrue(MileageAuditEngine.candidateConversions(report,valid).isNotEmpty())
        assertTrue(MileageAuditEngine.explorationsJsonl(listOf(report))
            .contains("\"candidate_correlation_eligible\":true"))
        for(rows in listOf(listOf(valid,valid),listOf(valid.copy(unsignedBe=1L)),
            listOf(valid.copy(rawHex="621235000100")),listOf(valid.copy(byteLength=4)))) {
            val invalid=report.copy(attempts=rows)
            assertTrue(MileageAuditEngine.candidateConversions(invalid,rows.first()).isEmpty())
            assertFalse(MileageAuditEngine.explorationsJsonl(listOf(invalid))
                .contains("\"candidate_correlation_eligible\":true"))
        }
        assertTrue(MileageAuditEngine.candidateConversions(report.copy(stopReason="VIN_MISMATCH"),valid).isEmpty())
    }

    @Test fun didResponseProvesCommunicationWithoutInventingVinOrIndependentMileage() {
        val p=plan(0x1234)
        val positive=MileageAuditEngine.classifyAttempt(0x1234,1,1L,data(0x62,0x12,0x34,0,1,0))
        val negative=MileageAuditEngine.classifyAttempt(0x1234,1,1L,data(0x7F,0x22,0x31))
        val pending=MileageAuditEngine.classifyAttempt(0x1234,1,1L,data(0x7F,0x22,0x78))
        val report=MileageAuditEngine.Exploration(p,0,listOf(positive),false,"FINAL_VIN_UNVERIFIED")
        for (row in listOf(positive,negative,pending)) {
            val result=report.copy(attempts=listOf(row))
            assertTrue(result.linkResponseObserved)
            assertFalse(result.vinRechecked)
            assertNull(result.observedVin)
        }
        for (row in listOf(positive.copy(rawHex="621235000100"),positive.copy(unsignedBe=1),
            positive.copy(byteLength=4),positive.copy(nrc=0x31),positive.copy(attempt=3),
            negative.copy(nrc=0x22),negative.copy(rawHex="7F1931"),
            positive.copy(wireEvidence=com.camarodiag.gen5.domain.model.DiagnosticWireEvidence.capture("ELM","BUFFER FULL")))) {
            val result=report.copy(attempts=listOf(row))
            assertFalse(result.linkResponseObserved)
            assertTrue(result.capture.observations.isEmpty())
            assertTrue(MileageAuditEngine.candidateConversions(result,row).isEmpty())
            assertTrue(MileageAuditEngine.explorationsJsonl(listOf(result))
                .contains("\"decoded_u24_be\":null"))
        }
        assertFalse(report.copy(plan=p.copy(dids=listOf(0x1235))).linkResponseObserved)
        assertTrue(MileageAuditEngine.explorationsJsonl(listOf(report))
            .contains("\"decoded_u24_be\":256"))
    }

    @Test fun vinLinkAndIdentityRequireCorrelatedUnrejectedWireEvidence() {
        val p=plan(0x1234)
        val vin=MileageAuditEngine.ContextObservation(1,MileageAuditEngine.ContextKind.VIN,
            "1A90","5A90"+p.vin.map { "%02X".format(it.code) }.joinToString(""),"POSITIVE",p.vin)
        val report=MileageAuditEngine.Exploration(p,0,emptyList(),true,null,listOf(vin,
            vin.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN)))
        assertTrue(report.linkResponseObserved)
        assertTrue(report.vinRechecked)
        val rejected=vin.copy(wireEvidence=com.camarodiag.gen5.domain.model.DiagnosticWireEvidence.capture("ELM","BUFFER FULL"))
        for (row in listOf(vin.copy(responseHex=null),vin.copy(requestHex="22F190"),
            vin.copy(responseHex="5A90"+"GG".repeat(17)),rejected)) {
            val invalid=report.copy(context=listOf(row,row.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN)))
            assertFalse(invalid.linkResponseObserved)
            assertFalse(invalid.vinRechecked)
            assertTrue(invalid.identityConflict)
        }
        val nrc=vin.copy(responseHex="7F1A31",status="NEGATIVE_7F",vin=null)
        assertTrue(report.copy(context=listOf(nrc)).linkResponseObserved)
        assertFalse(report.copy(context=listOf(nrc.copy(responseHex="7F2231"))).linkResponseObserved)
        assertFalse(report.copy(context=listOf(nrc.copy(responseHex="7F1A00"))).linkResponseObserved)
    }

    @Test fun comparisonAndExportExposeWhetherBothCaptureVinsWereRechecked() {
        val p=plan(0x1234)
        val vin=MileageAuditEngine.ContextObservation(1,MileageAuditEngine.ContextKind.VIN,
            "1A90","5A90"+p.vin.map { "%02X".format(it.code) }.joinToString(""),"POSITIVE",p.vin)
        val context=listOf(vin,vin.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN))
        fun pass(time:Long,km:Int,verified:Boolean):MileageAuditEngine.Exploration {
            val row=MileageAuditEngine.classifyAttempt(0x1234,1,time,
                data(0x62,0x12,0x34,km shr 16,(km shr 8) and 255,km and 255))
            return MileageAuditEngine.Exploration(p.copy(displayedKm=km.toDouble()),time,
                listOf(row),true,null,if(verified)context else emptyList())
        }
        for(verified in listOf(false,true)){
            val before=pass(1,100000,verified)
            val after=pass(2,100010,verified)
            val candidate=MileageAuditEngine.correlateHistory(listOf(before),after)
                .single{it.scale==MileageAuditEngine.CandidateScale.KM}
            assertEquals(verified,candidate.vinRecheckedAtBothCaptures)
            val json=MileageAuditEngine.explorationsJsonl(listOf(before,after))
            assertTrue(json.contains("\"comparison_vin_rechecked\":$verified"))
        }
        val mixed=MileageAuditEngine.correlateOdometer(pass(1,100000,true).capture,pass(2,100010,false).capture)
        assertTrue(mixed.isNotEmpty())
        assertTrue(mixed.none{it.vinRecheckedAtBothCaptures})
    }

    @Test fun comparisonReviewExplainsEveryEligibleCounterWithoutCherryPicking() {
        fun pass(time:Long,km:Double,did:Int,value:Int,width:Int=3):MileageAuditEngine.Exploration {
            val p=plan(did).copy(displayedKm=km)
            val bytes=(width-1 downTo 0).map { (value ushr (8*it)) and 255 }.toIntArray()
            val row=MileageAuditEngine.classifyAttempt(did,1,time,data(0x62,did shr 8,did and 255,*bytes))
            return MileageAuditEngine.Exploration(p,time,listOf(row),true,null)
        }
        val after=pass(10,100010.0,0x1234,100010)
        fun review(vararg before:MileageAuditEngine.Exploration)=
            MileageAuditEngine.reviewHistory(before.toList(),after).single()
        assertEquals(MileageAuditEngine.ComparisonOutcome.NO_BASELINE,review().outcome)
        assertEquals(MileageAuditEngine.ComparisonOutcome.WIDTH_CHANGED,review(pass(1,100000.0,0x1234,100000,4)).outcome)
        assertEquals(MileageAuditEngine.ComparisonOutcome.DISTANCE_TOO_SHORT,review(pass(1,100009.0,0x1234,100009)).outcome)
        assertEquals(MileageAuditEngine.ComparisonOutcome.DISPLAY_DECREASED,review(pass(1,100020.0,0x1234,100020)).outcome)
        assertEquals(MileageAuditEngine.ComparisonOutcome.COUNTER_UNCHANGED,review(pass(1,100000.0,0x1234,100010)).outcome)
        assertEquals(MileageAuditEngine.ComparisonOutcome.COUNTER_DECREASED,review(pass(1,100000.0,0x1234,100020)).outcome)
        val matching=pass(1,100000.0,0x1234,100000)
        assertEquals(MileageAuditEngine.ComparisonOutcome.CORRELATED,review(matching).outcome)
        val conflicting=pass(5,100005.0,0x1234,90000)
        val rejected=review(matching,conflicting)
        assertEquals(MileageAuditEngine.ComparisonOutcome.NO_MATCHING_SCALE,rejected.outcome)
        assertEquals(5L,rejected.beforeTimestampMs)
        assertEquals(90000L,rejected.beforeRaw)
        assertTrue(rejected.candidates.isEmpty())
        val exported=MileageAuditEngine.explorationsJsonl(listOf(matching,conflicting,after))
            .lines().first { it.contains("\"pass_started_ms\":10") }
        assertTrue(exported.contains("\"comparison_outcome\":\"NO_MATCHING_SCALE\""))
        assertTrue(exported.contains("\"comparison_before_raw\":90000"))
        assertTrue(exported.contains("\"comparison_review_before_width\":3"))
        assertTrue(exported.contains("\"comparison_scales\":null"))
        assertEquals(listOf(0x1234),MileageAuditEngine.distanceCompatibleDids(after))
        assertTrue(MileageAuditEngine.distanceCompatibleDids(conflicting).isEmpty())
    }

    @Test fun comparisonBaselineSkipsDisjointRecentPassAndMismatchedCounterWidths() {
        fun pass(time:Long,km:Double,did:Int,vararg value:Int):MileageAuditEngine.Exploration {
            val p=plan(did).copy(displayedKm=km)
            val row=MileageAuditEngine.classifyAttempt(did,1,time,
                data(0x62,did shr 8,did and 255,*value))
            return MileageAuditEngine.Exploration(p,time,listOf(row),true,null)
        }
        val before=pass(1,100000.0,0x1234,1,0x86,0xA0)
        val disjoint=pass(2,100001.0,0x1235,1,0x86,0xA1)
        val differentWidth=pass(3,100001.0,0x1234,0,1,0x86,0xA1)
        val tooClose=pass(4,100002.5,0x1234,1,0x86,0xA2)
        val after=pass(5,100003.0,0x1234,1,0x86,0xA3)
        val baseline=MileageAuditEngine.selectComparisonBaseline(
            listOf(before,disjoint,differentWidth,tooClose),after)
        assertEquals(before,baseline)
        assertTrue(MileageAuditEngine.correlateOdometer(before.capture,after.capture).isNotEmpty())
        assertNull(MileageAuditEngine.selectComparisonBaseline(listOf(disjoint,differentWidth),after))
        assertNull(MileageAuditEngine.selectComparisonBaseline(listOf(before),after.copy(stopReason="VIN_MISMATCH")))
        val inconsistent=after.copy(attempts=after.attempts.map { it.copy(unsignedBe=1L) })
        assertTrue(inconsistent.capture.observations.isEmpty())
        val outsidePlan=after.copy(plan=after.plan.copy(dids=listOf(0x1235)))
        assertTrue(outsidePlan.capture.observations.isEmpty())
    }

    @Test fun partialHistoricalPassesProduceIndependentBaselineTimestampsPerDid() {
        fun pass(time:Long,km:Double,vararg counters:Pair<Int,Int>):MileageAuditEngine.Exploration {
            val p=plan(*counters.map { it.first }.toIntArray()).copy(displayedKm=km)
            val rows=counters.map { (did,value)->
                MileageAuditEngine.classifyAttempt(did,1,time,
                    data(0x62,did shr 8,did and 255,value shr 16,(value shr 8) and 255,value and 255))
            }
            return MileageAuditEngine.Exploration(p,time,rows,true,null)
        }
        val first=pass(1,100000.0,0x1234 to 100000)
        val second=pass(2,100001.0,0x1235 to 100001)
        val after=pass(4,100004.0,0x1234 to 100004,0x1235 to 100004)
        val candidates=MileageAuditEngine.correlateHistory(listOf(first,second),after)
            .filter { it.scale==MileageAuditEngine.CandidateScale.KM }
        assertEquals(mapOf(0x1234 to 1L,0x1235 to 2L),
            candidates.associate { it.did to it.beforeTimestampMs })
        assertTrue(candidates.all { it.afterTimestampMs==4L && !it.independentStorageVerified })
        val exported=MileageAuditEngine.explorationsJsonl(listOf(first,second,after)).lines()
            .filter { it.contains("\"pass_started_ms\":4") }
        assertEquals(2,exported.size)
        assertTrue(exported.first { it.contains("\"did_hex\":\"1234\"") }
            .contains("\"comparison_before_started_ms\":1"))
        assertTrue(exported.first { it.contains("\"did_hex\":\"1235\"") }
            .contains("\"comparison_before_started_ms\":2"))
        assertTrue(exported.all { it.contains("\"comparison_scales\":\"KM\"") })
        val csv=MileageAuditEngine.explorationsCsv(listOf(first,second,after))
        assertTrue(csv.contains("event_index,comparison_before_started_ms,comparison_before_raw"))

        val contradictory=pass(3,100002.0,0x1234 to 90000)
        val remaining=MileageAuditEngine.correlateHistory(listOf(first,second,contradictory),after)
        assertTrue(remaining.none { it.did==0x1234 })
        assertTrue(remaining.any { it.did==0x1235 })
    }

    @Test fun exportPreservesActualAcquisitionPhaseAcrossWallClockRegression() {
        val p=plan(0x1234)
        val row=MileageAuditEngine.classifyAttempt(0x1234,1,1L,data(0x62,0x12,0x34,0,1,0))
        val vin=MileageAuditEngine.ContextObservation(3,MileageAuditEngine.ContextKind.VIN,
            "1A90","5A90"+p.vin.map { "%02X".format(it.code) }.joinToString(""),"POSITIVE",p.vin)
        val final=vin.copy(timestampMs=0,kind=MileageAuditEngine.ContextKind.FINAL_VIN)
        val report=MileageAuditEngine.Exploration(p,0,listOf(row),true,null,listOf(vin,final))
        val lines=MileageAuditEngine.explorationsJsonl(listOf(report)).trimEnd().lines()
        assertTrue(lines[0].contains("\"kind\":\"VIN\"")&&lines[0].contains("\"event_index\":1"))
        assertTrue(lines[1].contains("\"kind\":\"DID\"")&&lines[1].contains("\"event_index\":2"))
        assertTrue(lines[2].contains("\"kind\":\"FINAL_VIN\"")&&lines[2].contains("\"event_index\":3"))
    }

    @Test fun noDataDoesNotInventMileage() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(reading("BCM", null, ConfidenceLevel.UNAVAILABLE)))
        assertFalse(report.hasDiscrepancy)
        assertEquals(0.0, report.maxDeltaKm, 0.0)
    }
}
