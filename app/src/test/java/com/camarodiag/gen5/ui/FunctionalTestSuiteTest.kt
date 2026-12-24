package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CamaroUdsProtocol
import com.camarodiag.gen5.domain.model.AdapterCapabilities
import com.camarodiag.gen5.domain.model.VehicleProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FunctionalTestSuiteTest {
    private val modules = CamaroUdsProtocol.buildTopology(VehicleProfile(), AdapterCapabilities())

    @Test fun firstWriteBenchCopyStatesInMemoryScopeInBothLocales() {
        val en = java.io.File("src/main/res/values/strings.xml").readText()
        val fr = java.io.File("src/main/res/values-fr/strings.xml").readText()
        assertTrue(en.contains("in-process synthetic ECU bench"))
        assertTrue(en.contains("No TCP server, J2534 adapter, vehicle or OEM firmware is used"))
        assertTrue(en.contains("F1A0 is a private laboratory DID"))
        assertTrue(fr.contains("banc ECU synthétique en mémoire"))
        assertTrue(fr.contains("Aucun serveur TCP, adaptateur J2534"))
        assertTrue(fr.contains("F1A0 est un DID de laboratoire privé"))
        assertTrue(!en.contains("Owner OBD Simulator TCP loopback server"))
        assertTrue(!fr.contains("serveur TCP en boucle locale du simulateur OBD"))
    }

    @Test fun flexFuelRecipeSeparatesEthanolTypeAndCoverageWithoutAdditionalReads() {
        val vin = "2G1FA1E3XC0000001"
        val pids = com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.PIDS
        val reported = com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Availability.REPORTED
        val missing = com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE
        val sample = com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Snapshot(
            com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Source.ELM, 1L,
            pids.map { pid ->
                if (pid == 0x52) com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Reading(pid, reported, 0.0, 0)
                else com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Reading(pid, missing)
            }, vin, "7E8",
            com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.FuelTypeReading(reported, 255))
        val checks = FunctionalTestPlanner.flexFuelSignalChecks(sample, vin)
        assertEquals(4, checks.size)
        assertEquals(setOf("release:flex-ethanol"), checks.filter { it.outcome == FunctionalTestOutcome.PASSED }.map { it.key }.toSet())
        assertTrue(FunctionalTestPlanner.flexFuelSignalChecks(sample, "2G1FA1E3XC0000002")
            .all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
        val complete = sample.copy(readings = pids.map { pid ->
            com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Reading(pid, reported, 0.0, if (pid == 0x52) 0 else 128)
        }, fuelType = com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.FuelTypeReading(reported, 3),
            operatingContext = com.camarodiag.gen5.data.obd.LfxFuelOperatingContext.PIDS.map { pid ->
                com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.ContextReading(pid, reported, 0)
            })
        assertTrue(FunctionalTestPlanner.flexFuelSignalChecks(complete, vin)
            .all { it.outcome == FunctionalTestOutcome.PASSED })
        val gasolineOnly = complete.copy(fuelType =
            com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.FuelTypeReading(reported, 1),
            readings = pids.map { pid ->
                com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Reading(pid, missing)
            })
        val gasolineChecks = FunctionalTestPlanner.flexFuelSignalChecks(gasolineOnly, vin)
        val gasolineTypeCheck = gasolineChecks.single { it.key == "release:flex-fuel-type" }
        assertEquals(FunctionalTestOutcome.NOT_TESTED, gasolineTypeCheck.outcome)
        assertTrue(gasolineTypeCheck.detailEn.contains("ethanol blend=false"))
        assertTrue(gasolineTypeCheck.detailFr.contains("mélange éthanol=false"))
        assertTrue(gasolineChecks.none { it.outcome == FunctionalTestOutcome.PASSED })
        val ethanolTypeOnly = gasolineOnly.copy(fuelType =
            com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.FuelTypeReading(reported, 3))
        val ethanolTypeCheck = FunctionalTestPlanner.flexFuelSignalChecks(ethanolTypeOnly, vin)
            .single { it.key == "release:flex-fuel-type" }
        assertEquals(FunctionalTestOutcome.PASSED, ethanolTypeCheck.outcome)
        assertTrue(ethanolTypeCheck.detailEn.contains("ethanol blend=true"))
        assertTrue(ethanolTypeCheck.detailFr.contains("mélange éthanol=true"))
        assertTrue(FunctionalTestPlanner.releaseReadChecks().filter { it.key in checks.map { row -> row.key } }
            .all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
    }

    @Test fun releaseHardwareChecksUseExistingCampaignAndDefaultToNotTested() {
        val rows = FunctionalTestPlanner.releaseReadChecks()
        assertEquals(24, rows.size)
        assertTrue(rows.any { it.key == "release:flex-targeted-parameter" })
        val firstWrite = rows.single { it.key == "release:flex-targeted-parameter" }
        assertTrue(firstWrite.labelEn.contains("qualification", ignoreCase = true))
        assertTrue(firstWrite.labelEn.contains("no ECU write", ignoreCase = true))
        assertTrue(firstWrite.detailEn.contains("Run All never sends an ECU write"))
        assertTrue(rows.any { it.key == "release:hvac-controls" })
        assertEquals(rows.size, rows.map { it.key }.distinct().size)
        assertTrue(rows.all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
        val vm = viewModelSources()
        val campaign = vm.substringAfter("fun runFunctionalTests(")
            .substringBefore("/** Pilotage and owner recipes")
        assertTrue(campaign.contains("FunctionalTestPlanner.releaseReadChecks()"))
        assertTrue(campaign.contains("FunctionalTestPlanner.releaseReadChecks() + FunctionalTestPlanner.j1979Checks()"))
        assertFalse(campaign.contains("state.checks + FunctionalTestPlanner.j1979Checks()"))
        assertTrue(campaign.contains("protocol == null && connected && current()"))
        assertTrue(campaign.contains("readJ2534OdometerObservation(::guardScan)"))
        assertTrue(campaign.contains("readStandardOdometerObservation(::guardScan)"))
        assertTrue(campaign.contains("readPhysicalFuelSurvey(expected, ::guardScan)"))
        assertTrue(campaign.contains("readGmlanIdentification(::guardScan)"))
        assertTrue(campaign.contains("readLfx2012CalibrationIdentity(expected,::guardScan)"))
        assertFalse(campaign.contains("FlexFuelObdParameterTransaction"))
        assertFalse(campaign.contains("writeDataByIdentifier"))
        assertFalse(campaign.contains("writeGmlanDataByIdentifier"))
        assertFalse(campaign.contains("restore("))
        assertFalse(campaign.contains("execute("))
        assertFalse(campaign.contains("release:flex-targeted-parameter"))
        assertTrue(campaign.contains("captureOperatingSystem("))
        assertTrue(campaign.contains("flexFuelArchiveStore.audit(token.scope)"))
        assertTrue(campaign.contains("flexFuelArchiveStore.auditExperimentalLayouts(token.scope)"))
        assertTrue(rows.any { it.key=="release:flex-layout" })
        assertTrue(campaign.contains("checkRead(\"release:backup-integrity\""))
        assertTrue(campaign.contains("PhysicalRecoveryFolder.inspect(app.contentResolver,source,app.cacheDir,identity,::sourceCurrent)"))
        assertTrue(campaign.contains("fresh.verified && prior.verified && fresh==prior"))
        assertFalse(campaign.contains("mark(\"release:recovery\",FunctionalTestOutcome.PASSED"))
        assertTrue(rows.any { it.key=="release:recovery" && it.outcome==FunctionalTestOutcome.NOT_TESTED })
        assertTrue(campaign.contains("mileageRouteAvailability(MileageAuditEngine.Route.BCM)"))
        assertTrue(campaign.contains("report.vinRechecked"))
        assertTrue(campaign.contains("obdManager.negotiatedMonitorCanProfile()"))
        assertTrue(campaign.contains("AutoCanProbePolicy.detect(candidates,"))
        assertTrue(campaign.contains("probeAutoCanCandidate(candidate,::guardProbe)"))
        assertTrue(vm.contains("captureCanMonitor(4_000L,candidate.extended,candidate.bitrate,"))
        assertTrue(campaign.contains("restoredVinMatch"))
        assertTrue(campaign.contains("KnowledgeFunctionalAudit.run("))
        assertTrue(rows.any { it.key=="release:ia-draft" })
        assertTrue(rows.any { it.key=="release:ia-ranking" })
        val app = java.io.File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        assertTrue(app.contains("onRunAll = { viewModel.runFunctionalTests() }"))
        assertFalse(app.contains("ReleasePhysicalTestPanel"))
    }

    @Test fun releaseExportIsBoundToExactReportAndChecksStagedBytes() {
        val vm=viewModelSources()
        val export=vm.substringAfter("fun currentExport() =").substringBefore("private var functionalCatalogueJob")
        assertTrue(export.contains("confirmFunctionalTestOwner(accountUid)"))
        assertTrue(export.contains("_functionalTestState.value === snapshot"))
        assertTrue(export.contains("beforePublish = { check(currentExport()) }"))
        assertTrue(export.contains("PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes)"))
        assertTrue(export.contains("if (currentExport())"))
        val report=vm.substringAfter("fun exportFunctionalTests(").substringBefore("fun currentExport() =")
        assertTrue(report.contains(".put(\"notTestedChecks\""))
        assertTrue(report.contains(".put(\"totalChecks\""))
    }

    @Test fun transportLossStopsReleasePhysicalReadsButNotLocalStorageFailures() {
        val vm=viewModelSources()
        val campaign=vm.substringAfter("fun runFunctionalTests(").substringBefore("/** Pilotage and owner recipes")
        assertTrue(campaign.contains("if(!offline && protocol!=FunctionalProtocol.DOIP"))
        assertTrue(campaign.contains("ObdTransportFailurePolicy.isConnectionLoss(failure)"))
        assertTrue(campaign.contains("Physical transport lost; partial evidence retained"))
        assertTrue(campaign.contains("CAN restoration failed; partial evidence retained"))
        assertTrue(campaign.contains("error = _functionalTestState.value.error ?:"))
    }

    @Test fun localOwnerChecksRunWithoutAnyPhysicalTransport() {
        val access = com.camarodiag.gen5.auth.AccountAccessSnapshot.fromGate("owner",
            com.camarodiag.gen5.auth.LicenseLevel.OWNER,
            com.camarodiag.gen5.auth.AccountSimulationProfile.REAL, true)
        val checks = FunctionalTestPlanner.accountChecks(access)
        assertEquals(5, checks.size)
        assertEquals(FunctionalTestOutcome.PASSED, checks.single { it.key == "account:role-aliases" }.outcome)
        assertTrue(checks.all { it.outcome == FunctionalTestOutcome.PASSED })
        assertTrue(checks.all { it.group == "account" })
        assertTrue(FunctionalTestPlanner.initial(emptyList(), "DISCONNECTED", false)
            .all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
        val invalid = FunctionalTestPlanner.accountChecks(access.forAccount("owner", null))
        assertEquals(1, invalid.size)
        assertEquals(FunctionalTestOutcome.FAILED, invalid.single { it.key == "account:owner" }.outcome)
        for (profile in listOf(com.camarodiag.gen5.auth.AccountSimulationProfile.STANDARD,
            com.camarodiag.gen5.auth.AccountSimulationProfile.LICENSED)) {
            val simulated = com.camarodiag.gen5.auth.AccountAccessSnapshot.fromGate("owner",
                com.camarodiag.gen5.auth.LicenseLevel.OWNER, profile, true)
            assertEquals(FunctionalTestOutcome.FAILED,
                FunctionalTestPlanner.accountChecks(simulated).single().outcome)
        }
    }

    @Test fun protocolCampaignsHaveIndependentStableIdentifiers() {
        assertEquals(FunctionalProtocol.entries.size, FunctionalProtocol.entries.map { it.id }.distinct().size)
        assertTrue(FunctionalProtocol.J1979.implemented)
        assertTrue(FunctionalProtocol.DOIP.implemented)
        assertTrue(FunctionalTestPlanner.j1979Checks().all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
        assertTrue(FunctionalTestPlanner.j1979Checks().any { it.key == "protocol:04" })
    }

    @Test fun j1979RequiresExplicitInventoryAndDtcEvidence() {
        val state = FunctionalTestState(protocol = FunctionalProtocol.J1979,
            checks = FunctionalTestPlanner.j1979Checks())
        val report = com.camarodiag.gen5.data.obd.ObdScanReport(
            supportedPids = emptySet(), liveData = emptyList(), confirmedDtcs = emptyList(),
            pendingDtcs = emptyList(), permanentDtcs = emptyList(), vin = null,
            calibrationIds = emptyList(), calibrationVerificationNumbers = emptyList(),
            ecuNames = emptyList(), readiness = null, freezeFrame = emptyMap(), monitorTestRaw = null,
            adapterInfo = emptyMap(), respondingEcuAddresses = listOf("7E8"),
            rawLog = emptyList(), physicalCanResponder = "7E8")
        fun outcome(snapshot: FunctionalTestState, key: String) =
            snapshot.checks.single { it.key == key }.outcome
        assertEquals(setOf(3,7,10),report.unverifiedDtcModes)
        assertEquals(setOf(7,10),report.copy(verifiedDtcModes=setOf(3)).unverifiedDtcModes)
        assertEquals(setOf(3),report.copy(verifiedDtcModes=setOf(3,7,10),
            unavailableDtcModes=setOf(3)).unverifiedDtcModes)
        assertTrue(report.copy(verifiedDtcModes=setOf(3,7,10)).unverifiedDtcModes.isEmpty())
        val missing = FunctionalTestPlanner.j1979Results(state,report)
        assertEquals(FunctionalTestOutcome.NOT_TESTED,outcome(missing,"protocol:transport"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED,outcome(missing,"protocol:pids"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED,outcome(missing,"service:dtc-mode:03"))
        val empty = FunctionalTestPlanner.j1979Results(state,report.copy(
            pidInventoryComplete=true,verifiedDtcModes=setOf(3)))
        assertEquals(FunctionalTestOutcome.PASSED,outcome(empty,"protocol:transport"))
        assertEquals(FunctionalTestOutcome.PASSED,outcome(empty,"protocol:pids"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED,outcome(empty,"protocol:live"))
        assertEquals(FunctionalTestOutcome.PASSED,outcome(empty,"service:dtc-mode:03"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED,outcome(empty,"service:dtc-mode:07"))
        val partialLive = FunctionalTestPlanner.j1979Results(state, report.copy(
            liveData = listOf(com.camarodiag.gen5.data.obd.ObdValue(5, "Coolant temperature",
                "215.00", "°C", listOf(255), "7EE")),
            mode01Reads = listOf(com.camarodiag.gen5.data.obd.ObdMode01Read(0x9A, "raw",
                listOf(com.camarodiag.gen5.data.obd.ObdMode01Observation(
                    "7E8", listOf(14,2,86,224,0,0), true, 0))))))
        val liveCheck = partialLive.checks.single { it.key == "protocol:live" }
        assertEquals(FunctionalTestOutcome.PASSED, liveCheck.outcome)
        assertTrue(liveCheck.detailEn.contains("0x9A"))
        assertTrue(liveCheck.detailEn.contains("temperature encoding limits: 1"))
        assertEquals(FunctionalTestOutcome.PASSED, outcome(partialLive,"j1979_pid:9A:response"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED, outcome(partialLive,"j1979_pid:9A:decode"))
        val noRead = FunctionalTestPlanner.j1979Results(state, report.copy(supportedPids = setOf(0xA6)))
        assertEquals(FunctionalTestOutcome.NOT_TESTED, outcome(noRead,"j1979_pid:A6:response"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED, outcome(noRead,"j1979_pid:A6:decode"))
        val decoded = FunctionalTestPlanner.j1979Results(state, report.copy(
            supportedPids = setOf(0xA6),
            mode01Reads = listOf(com.camarodiag.gen5.data.obd.ObdMode01Read(0xA6, "raw",
                listOf(com.camarodiag.gen5.data.obd.ObdMode01Observation(
                    "7E8", listOf(0,11,243,171), true, 1))))))
        assertEquals(FunctionalTestOutcome.PASSED, outcome(decoded,"j1979_pid:A6:response"))
        assertEquals(FunctionalTestOutcome.PASSED, outcome(decoded,"j1979_pid:A6:decode"))
        assertEquals(decoded.checks.size, decoded.checks.map { it.key }.distinct().size)
        val unresolved = FunctionalTestPlanner.j1979Results(state,report.copy(
            pidInventoryComplete=false,firstUnresolvedPid=0xE1))
        assertEquals(FunctionalTestOutcome.NOT_TESTED,outcome(unresolved,"protocol:pids"))
        val noInitial = FunctionalTestPlanner.j1979Results(state,report.copy(
            pidInventoryComplete=false,firstUnresolvedPid=1))
        assertEquals(FunctionalTestOutcome.NOT_TESTED,outcome(noInitial,"protocol:transport"))
    }

    @Test fun runAllRetainsGenericChecksAndDoesNotPassMutatingModes() {
        val vin = "2G1FF3D30C9000001"
        val generic = FunctionalTestPlanner.initial(modules, "USB", true)
        val state = FunctionalTestState(
            checks = generic + FunctionalTestPlanner.j1979Checks(),
            context = FunctionalTestContext(vin, "USB adapter", "USB", 1))
        val report = com.camarodiag.gen5.data.obd.ObdScanReport(
            supportedPids = emptySet(), liveData = emptyList(), confirmedDtcs = emptyList(),
            pendingDtcs = emptyList(), permanentDtcs = emptyList(), vin = vin,
            calibrationIds = emptyList(), calibrationVerificationNumbers = emptyList(),
            ecuNames = emptyList(), readiness = null, freezeFrame = emptyMap(), monitorTestRaw = null,
            adapterInfo = emptyMap(), respondingEcuAddresses = listOf("7E8"),
            rawLog = listOf("> 0100 -> 410000000000"), physicalCanResponder = "7E8",
            pidInventoryComplete = true, verifiedDtcModes = setOf(3))
        val result = FunctionalTestPlanner.j1979Results(state, report)
        assertTrue(generic.all { before -> result.checks.any { it.key == before.key } })
        assertEquals(result.checks.size, result.checks.map { it.key }.distinct().size)
        assertEquals(FunctionalTestOutcome.PASSED,
            result.checks.single { it.key == "protocol:pids" }.outcome)
        for (key in listOf("protocol:04", "protocol:08")) {
            assertEquals(FunctionalTestOutcome.NOT_TESTED,
                result.checks.single { it.key == key }.outcome)
        }
        assertEquals(vin, result.context?.observedVin)
        assertEquals(report.rawLog, result.rawObdExchanges)
        val earlier = listOf("> 03 -> NO DATA", "> 07 -> 47 00")
        val combined = FunctionalTestPlanner.combinedJ1979Results(
            state.copy(rawObdExchanges = earlier + report.rawLog), report, earlier)
        assertEquals(earlier + report.rawLog, combined.rawObdExchanges)
        assertEquals(report.rawLog, combined.obdScan?.rawLog)
        val largeReport = report.copy(rawLog = List(200) { "response $it " + "A".repeat(9000) })
        val bounded = FunctionalTestPlanner.combinedJ1979Results(state, largeReport, earlier)
        assertEquals(128, bounded.rawObdExchanges.size)
        assertTrue(bounded.rawObdExchanges.all { it.length <= 8192 })
        assertEquals(largeReport.rawLog, bounded.obdScan?.rawLog)
    }

    @Test fun canCampaignExplainsEmptyInventoryAndReadOnlyExclusions() {
        val state = FunctionalTestState(protocol = FunctionalProtocol.J1979,
            checks = FunctionalTestPlanner.j1979Checks())
        val report = com.camarodiag.gen5.data.obd.ObdScanReport(
            supportedPids = emptySet(), liveData = emptyList(), confirmedDtcs = emptyList(),
            pendingDtcs = emptyList(), permanentDtcs = emptyList(), vin = null,
            calibrationIds = emptyList(), calibrationVerificationNumbers = emptyList(),
            ecuNames = emptyList(), readiness = null, freezeFrame = emptyMap(),
            monitorTestRaw = "DISCOVERED_MIDS=0", adapterInfo = emptyMap(),
            respondingEcuAddresses = listOf("7E8"), rawLog = emptyList(), negotiatedElmProtocol = 6)
        val result = FunctionalTestPlanner.j1979Results(state, report)
        fun check(key: String) = result.checks.single { it.key == "protocol:$key" }
        assertEquals(FunctionalTestOutcome.PASSED, check("monitor-inventory").outcome)
        for ((key, detail) in listOf("vin" to "No complete", "freeze" to "No nonzero",
            "monitor" to "Verified empty", "05" to "does not apply", "04" to "Separate operator",
            "08" to "Separate operator")) {
            assertEquals(FunctionalTestOutcome.NOT_TESTED, check(key).outcome)
            assertTrue(check(key).detailEn.contains(detail))
        }
    }

    @Test fun pidChecksRequireEachAdvertisedResponderAndRecoverInventoryAddresses() {
        val state = FunctionalTestState(protocol=FunctionalProtocol.J1979,
            checks=FunctionalTestPlanner.j1979Checks())
        val engine = com.camarodiag.gen5.data.obd.ObdMode01Observation("7E8",listOf(0x80),true,1)
        val pump = engine.copy(responder="7EB")
        val report = com.camarodiag.gen5.data.obd.ObdScanReport(
            supportedPids=setOf(0x0A),liveData=emptyList(),confirmedDtcs=emptyList(),
            pendingDtcs=emptyList(),permanentDtcs=emptyList(),vin=null,
            calibrationIds=emptyList(),calibrationVerificationNumbers=emptyList(),
            ecuNames=emptyList(),readiness=null,freezeFrame=emptyMap(),monitorTestRaw=null,
            adapterInfo=emptyMap(),respondingEcuAddresses=listOf("7E8","7EB"),rawLog=emptyList(),
            negotiatedElmProtocol=6,supportedPidsByResponder=mapOf("7E8" to setOf(0x0A),"7EB" to setOf(0x0A)),
            mode01Reads=listOf(com.camarodiag.gen5.data.obd.ObdMode01Read(
                0x0A,"7E803410A80",listOf(engine),listOf("NO DATA","7E803410A80"))))
        val partial=FunctionalTestPlanner.j1979Results(state,report)
        fun check(result: FunctionalTestState,key: String)=result.checks.single { it.key==key }
        assertEquals(FunctionalTestOutcome.NOT_TESTED,check(partial,"j1979_pid:0A:response").outcome)
        assertEquals(FunctionalTestOutcome.NOT_TESTED,check(partial,"j1979_pid:0A:decode").outcome)
        assertTrue(check(partial,"j1979_pid:0A:response").detailEn.contains("7EB"))
        assertTrue(check(partial,"j1979_pid:0A:response").detailEn.contains("Attempts: 2"))
        assertEquals(FunctionalTestOutcome.PASSED,check(partial,"obd_responder:7EB").outcome)
        val full=FunctionalTestPlanner.j1979Results(state,report.copy(
            mode01Reads=listOf(com.camarodiag.gen5.data.obd.ObdMode01Read(0x0A,"both",listOf(engine,pump)))))
        assertEquals(FunctionalTestOutcome.PASSED,check(full,"j1979_pid:0A:response").outcome)
        assertEquals(FunctionalTestOutcome.PASSED,check(full,"j1979_pid:0A:decode").outcome)
    }

    @Test fun structuredMonitorInventoryDoesNotDependOnAllValuesBeingAvailable() {
        val state = FunctionalTestState(protocol = FunctionalProtocol.J1979,
            checks = FunctionalTestPlanner.j1979Checks())
        val report = com.camarodiag.gen5.data.obd.ObdScanReport(
            supportedPids = emptySet(), liveData = emptyList(), confirmedDtcs = emptyList(),
            pendingDtcs = emptyList(), permanentDtcs = emptyList(), vin = null,
            calibrationIds = emptyList(), calibrationVerificationNumbers = emptyList(),
            ecuNames = emptyList(), readiness = null, freezeFrame = emptyMap(),
            monitorTestRaw = "MID=01: N/A\nPARTIAL", adapterInfo = emptyMap(),
            respondingEcuAddresses = listOf("7E8"), rawLog = emptyList(), negotiatedElmProtocol = 6,
            canMode06 = com.camarodiag.gen5.data.obd.ObdCanMode06Report(
                setOf(1),mapOf("7E8" to setOf(1)),true,emptyList(),
                listOf(com.camarodiag.gen5.data.obd.ObdCanMode06Read(
                    1,"NO DATA",setOf("7E8"),emptyMap(),emptyList(),emptySet(),false)), "PARTIAL"))
        val result = FunctionalTestPlanner.j1979Results(state, report)
        fun check(key: String) = result.checks.single { it.key == "protocol:$key" }
        assertEquals(FunctionalTestOutcome.PASSED,check("monitor-inventory").outcome)
        assertEquals(FunctionalTestOutcome.NOT_TESTED,check("monitor").outcome)
        assertTrue(check("monitor").detailEn.contains("0/1"))
        assertFalse(check("monitor").detailEn.contains("empty monitor inventory"))

        val row=com.camarodiag.gen5.data.obd.ObdCanMonitorRecords.Result(1,1,0x24,100,0,200)
        val admitted=com.camarodiag.gen5.data.obd.ObdCanMode06Read(
            1,"460101240064000000C8",setOf("7E8"),mapOf("7E8" to listOf(row)),
            emptyList(),emptySet(),true)
        val acquired=requireNotNull(report.canMode06).copy(reads=listOf(admitted),
            summary="MID=01 TID=01 UASID=24 RAW=0064")
        for (expired in listOf(false,true)) {
            val revised=FunctionalTestPlanner.j1979Results(state,report.copy(
                canMode06=acquired.copy(campaignDeadlineExpired=expired)))
            assertEquals(FunctionalTestOutcome.PASSED,
                revised.checks.single { it.key=="protocol:monitor-inventory" }.outcome)
            assertEquals(if(expired) FunctionalTestOutcome.NOT_TESTED else FunctionalTestOutcome.PASSED,
                revised.checks.single { it.key=="protocol:monitor" }.outcome)
        }
    }

    @Test fun emptyMonitorInventoryIsNotAMonitorResult() {
        val evidence = FunctionalTestPlanner::monitorEvidence
        assertEquals(true to false, evidence("DISCOVERED_MIDS=0"))
        assertEquals(true to false, evidence("DISCOVERED_TIDS=0"))
        assertEquals(true to true, evidence("MID=01 TID=01 UASID=24 RAW=0001 MIN_RAW=0000 MAX_RAW=FFFF"))
        assertEquals(true to true, evidence("TID=01 CID=01 LIMIT_TYPE=MAX RAW=0001 LIMIT_RAW=FFFF"))
        assertEquals(false to false, evidence("MID=01: N/A"))
        assertEquals(false to false, evidence("DISCOVERED_MIDS=0\nPARTIAL"))
        assertEquals(false to false, evidence("OK"))
        assertEquals(false to false, evidence(null))
    }

    @Test fun legacyRecipesAreDistinctFromGenericTransportProtocols() {
        val variants = FunctionalProtocol.entries.filter { it.expectedLegacyElmProtocol != null }
        assertEquals((1..5).toList(), variants.mapNotNull { it.expectedLegacyElmProtocol }.sorted())
        assertTrue(variants.all { it.implemented && it.isJ1979Recipe })
        assertEquals(5, variants.map { it.id }.distinct().size)
        assertFalse(FunctionalProtocol.KWP.implemented)
        assertFalse(FunctionalProtocol.VPW.implemented)
        assertFalse(FunctionalProtocol.PWM.implemented)
        assertFalse(FunctionalProtocol.ISO9141.implemented)
        assertTrue(FunctionalTestPlanner.j1979Checks().any { it.key == "protocol:transport" })
    }

    @Test fun legacyAckDoesNotProveMissingPendingCodesOrEvapCompletion() {
        val target = com.camarodiag.gen5.data.obd.LegacyMutationTarget(2,0x10,listOf(0x10,0x11),true)
        val state = FunctionalTestState(legacyTarget=target,checks=FunctionalTestPlanner.legacyMutationChecks())
        val result = com.camarodiag.gen5.data.obd.LegacyMutationResult(target,"ACKNOWLEDGED_PARTIAL",
            "PENDING_READBACK_UNAVAILABLE",true,"1G1FA1RXXR0123456",
            mapOf("10" to "ACKNOWLEDGED","11" to "ACKNOWLEDGED"),emptyMap(),
            mapOf("10" to mapOf("03" to emptyList<String>(),"07" to null),
                "11" to mapOf("03" to emptyList<String>(),"07" to emptyList<String>())),emptyList())
        fun status(snapshot: FunctionalTestState,key: String) =
            snapshot.checks.single { it.key == "legacy:$key" }.outcome
        val partial = FunctionalTestPlanner.legacyMutationResults(state,result,true)
        assertEquals(FunctionalTestOutcome.PASSED,status(partial,"ack"))
        assertEquals(FunctionalTestOutcome.PASSED,status(partial,"baseline"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED,status(partial,"remaining"))
        val evap = FunctionalTestPlanner.legacyMutationResults(state,result.copy(
            target=target.copy(clear=false),outcome="ACKNOWLEDGED",reason="LEAK_TEST_NOT_PERFORMED"),true)
        assertEquals(FunctionalTestOutcome.NOT_TESTED,status(evap,"evap"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED,status(evap,"remaining"))
    }

    @Test fun resetAcknowledgmentDoesNotProveAllFaultsAbsent() {
        val vin = "1G1FA1RXXR0123456"
        val state = FunctionalTestState(clearCampaign = true,
            checks = FunctionalTestPlanner.clearChecks(),
            context = FunctionalTestContext(vin, "ELM", "USB", 1))
        val result = com.camarodiag.gen5.data.obd.ObdClearRecipeResult(
            "ACKNOWLEDGED_PARTIAL", true, true, vin, "READBACK_UNAVAILABLE",
            emptyList(), mapOf("03" to listOf("P0123")),
            mapOf("03" to null, "07" to emptyList(), "0A" to listOf("P0123")),
            6, "7E0", "7E8")
        fun outcome(snapshot: FunctionalTestState, key: String) =
            snapshot.checks.single { it.key == "protocol:04-$key" }.outcome
        val partial = FunctionalTestPlanner.clearResults(state, result)
        assertEquals(FunctionalTestOutcome.PASSED, outcome(partial, "ack"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED, outcome(partial, "readback"))
        assertEquals(FunctionalTestOutcome.NOT_TESTED, outcome(partial, "remaining"))
        assertEquals(FunctionalTestOutcome.PASSED, outcome(partial, "permanent"))
        val residual = FunctionalTestPlanner.clearResults(state, result.copy(
            outcome = "ACKNOWLEDGED_READBACK", reason = "DTCS_STILL_PRESENT",
            afterDtcs = mapOf("03" to listOf("P0123"), "07" to emptyList(), "0A" to listOf("P0123"))))
        assertEquals(FunctionalTestOutcome.PASSED, outcome(residual, "readback"))
        assertEquals(FunctionalTestOutcome.FAILED, outcome(residual, "remaining"))
        val zero = FunctionalTestPlanner.clearResults(state, result.copy(
            outcome = "ACKNOWLEDGED_READBACK", reason = null,
            afterDtcs = mapOf("03" to emptyList(), "07" to emptyList(), "0A" to listOf("P0123"))))
        assertEquals(FunctionalTestOutcome.PASSED, outcome(zero, "remaining"))
    }

    @Test fun evapAcknowledgmentNeverPassesMonitorCompletion() {
        val vin = "1G1FA1RXXR0123456"
        val state = FunctionalTestState(evapCampaign = true,
            checks = FunctionalTestPlanner.evapChecks(),
            context = FunctionalTestContext(vin, "ELM", "USB", 1))
        val result = com.camarodiag.gen5.data.obd.ObdEvapResult("ACKNOWLEDGED", true, vin,
            null, listOf(com.camarodiag.gen5.data.obd.ObdEvapExchange("0801", "4801")), 6, "7E0", "7E8")
        val updated = FunctionalTestPlanner.evapResults(state, result)
        assertEquals(FunctionalTestOutcome.PASSED, updated.checks.first().outcome)
        assertEquals(FunctionalTestOutcome.NOT_TESTED, updated.checks.last().outcome)
        assertEquals(vin, updated.context?.observedVin)
        assertEquals(listOf("> 0801 -> 4801"), updated.rawObdExchanges)
        val uncertain = FunctionalTestPlanner.evapResults(state,
            result.copy(outcome = "UNCERTAIN", reason = "TIMEOUT"))
        assertEquals(FunctionalTestOutcome.FAILED, uncertain.checks.first().outcome)
        assertEquals(FunctionalTestOutcome.NOT_TESTED, uncertain.checks.last().outcome)
    }

    @Test fun doIpCampaignRequiresExplicitIdentityAndPhysicalConfirmation() {
        val target = DoIpFunctionalTarget("192.0.2.10", "0E80", "1234", "1G1FA1RXXR0123456", true, true)
        assertTrue(target.valid)
        assertTrue(!target.copy(physicalVehicleConfirmed = false).valid)
        assertTrue(!target.copy(vin = "").valid)
        assertTrue(!target.copy(ecu = target.tester).valid)
        assertTrue(FunctionalTestPlanner.doIpChecks().all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
        assertTrue(FunctionalTestPlanner.doIpChecks().any { it.key == "protocol:write" })
    }

    @Test fun allKnownTransportsAndEveryModuleAreListed() {
        val rows = FunctionalTestPlanner.initial(modules, "USB", physicalConnection = true)
        assertEquals(5, rows.count { it.group == "connector" })
        assertEquals(modules.size, rows.count { it.group == "ecu" })
        assertEquals(4, rows.count { it.group == "service" })
        assertEquals(1, rows.count { it.group == "connector" && it.outcome == FunctionalTestOutcome.PASSED })
        assertTrue(rows.filter { it.group == "ecu" }.all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
    }

    @Test fun demoOrOfflineCannotClaimPass() {
        for (kind in listOf("BLUETOOTH", "BLE", "USB", "WIFI", "J2534_BRIDGE")) {
            val rows = FunctionalTestPlanner.initial(modules, kind, physicalConnection = false)
            assertTrue(rows.all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
        }
    }

    @Test fun exportRequiresCompletedRunWithCapturedEvidenceContext() {
        val context = FunctionalTestContext("1G1FA1RXXR0123456","Test adapter","J2534_BRIDGE",42)
        val rows = FunctionalTestPlanner.initial(modules,"J2534_BRIDGE",true)
        val started = FunctionalTestState(running = true, startedAtMillis = 1,
            checks = rows, context = context)
        assertTrue(!started.canExport)
        val completed = started.copy(running = false, finishedAtMillis = 2)
        assertTrue(completed.canExport)
        assertEquals(context,completed.context)
        assertTrue(!completed.copy(context = null).canExport)
        assertTrue(!completed.copy(checks = emptyList()).canExport)
        assertTrue(!completed.copy(finishedAtMillis = null).canExport)
        // Interrupted evidence may be exported, but does not become a PASS.
        val interrupted = completed.copy(error = "Disconnected")
        assertTrue(interrupted.canExport)
        assertTrue(interrupted.checks.filter { it.group == "ecu" }
            .all { it.outcome == FunctionalTestOutcome.NOT_TESTED })
    }

    @Test fun genericObdResponderDoesNotProveCamaroEcu() {
        val rows = FunctionalTestPlanner.initial(emptyList(), "BLUETOOTH", true)
        val observed = FunctionalTestPlanner.withStandardResponders(rows, listOf("7E8", "7E8", "18DAF110"))
        assertEquals(2, observed.count { it.group == "obd_responder" && it.outcome == FunctionalTestOutcome.PASSED })
        assertTrue(observed.none { it.group == "ecu" })
        val checked = FunctionalTestPlanner.withDtcModeEvidence(observed, mapOf(3 to 0, 7 to null, 10 to 2))
        assertEquals(FunctionalTestOutcome.PASSED, checked.first { it.key == "service:dtc-mode:03" }.outcome)
        assertEquals(FunctionalTestOutcome.NOT_TESTED, checked.first { it.key == "service:dtc-mode:07" }.outcome)
        assertEquals(FunctionalTestOutcome.PASSED, checked.first { it.key == "service:dtc-mode:0A" }.outcome)
    }

    @Test fun physicalRespondersAreShownOnlyForCurrentCompletedTest() {
        val selected = ""
        val state = FunctionalTestState(
            context = FunctionalTestContext(selected, "OBDII", "BLUETOOTH", 9),
            finishedAtMillis = 2,
            checks = FunctionalTestPlanner.withStandardResponders(emptyList(),
                listOf("7E8", "7EA", "7EC", "7EE", "7EF", "7E8"))
        )
        assertEquals(listOf("7E8", "7EA", "7EC", "7EE", "7EF"),
            FunctionalTestPlanner.currentResponders(state, 9, selected))
        assertTrue(FunctionalTestPlanner.currentResponders(state, 10, selected).isEmpty())
        assertTrue(FunctionalTestPlanner.currentResponders(state, 9, "different").isEmpty())
        assertTrue(FunctionalTestPlanner.currentResponders(state.copy(running = true), 9, selected).isEmpty())
        assertTrue(FunctionalTestPlanner.currentResponders(state.copy(error = "Interrupted"), 9, selected).isEmpty())
    }

    @Test fun foreignVinIsNotCamaroCandidate() {
        val matcher = com.camarodiag.gen5.domain.model.VehicleVinMatcher
        assertTrue(matcher.isCamaroCandidate("2G1FF3D30C9000001"))
        assertTrue(matcher.isCamaroCandidate("1G1FA1RXXR0123456"))
        assertTrue(!matcher.isCamaroCandidate("3FMTK3SU0PMA00001"))
        assertTrue(!matcher.isCamaroCandidate(null))
        val context = FunctionalTestContext("", "OBDII", "BLUETOOTH", 3, observedVin = "3FMTK3SU0PMA00001")
        assertEquals("", context.selectedVin)
        assertEquals("3FMTK3SU0PMA00001", context.observedVin)
    }

    @Test fun physicalVinAndProfileMatchAreIndependentForEveryTransport() {
        val camaro = "2G1FF3D30C9000001"
        val ford = "3FMTK3SU0PMA00001"
        for (transport in listOf("BLUETOOTH", "J2534_BRIDGE")) {
            val state = FunctionalTestState(
                context = FunctionalTestContext(camaro, "Adapter", transport, 1),
                checks = FunctionalTestPlanner.initial(modules, transport, true)
            )
            val foreign = FunctionalTestPlanner.withObservedIdentity(state, ford)
            assertEquals(ford, foreign.context?.observedVin)
            assertTrue(foreign.checks.none { it.group == "ecu" })
            assertEquals(FunctionalTestOutcome.FAILED,
                foreign.checks.first { it.key == "service:vin-profile-match" }.outcome)
            val missing = FunctionalTestPlanner.withObservedIdentity(state, null)
            assertTrue(missing.checks.none { it.group == "ecu" })
            assertEquals(FunctionalTestOutcome.NOT_TESTED,
                missing.checks.first { it.key == "service:vin-profile-match" }.outcome)
            val matched = FunctionalTestPlanner.withObservedIdentity(state, camaro)
            assertEquals(modules.size, matched.checks.count { it.group == "ecu" })
            assertEquals(FunctionalTestOutcome.PASSED,
                matched.checks.first { it.key == "service:vin-profile-match" }.outcome)
            val unselected = FunctionalTestPlanner.withObservedIdentity(
                state.copy(context = state.context?.copy(selectedVin = "")), ford)
            assertTrue(unselected.checks.none { it.group == "ecu" || it.key == "service:vin-profile-match" })
            assertEquals(ford, unselected.context?.observedVin)
        }
    }

    @Test fun reportKeepsBoundedActualObdEvidenceAcrossCheckUpdates() {
        val initial = FunctionalTestState()
        val evidence = FunctionalTestPlanner.appendRawObdExchanges(initial,
            listOf("> 03 -> NO DATA", "> 07 -> 47 00"))
        assertEquals(listOf("> 03 -> NO DATA", "> 07 -> 47 00"), evidence.rawObdExchanges)
        val limited = FunctionalTestPlanner.appendRawObdExchanges(evidence,
            List(200) { "A".repeat(9000) })
        assertEquals(128, limited.rawObdExchanges.size)
        assertTrue(limited.rawObdExchanges.all { it.length <= 8192 })
        assertEquals(evidence.rawObdExchanges, evidence.copy(running = false).rawObdExchanges)
    }

    @Test fun updateChangesOnlyTheTarget() {
        val rows = FunctionalTestPlanner.initial(modules, "BLE", true)
        val updated = FunctionalTestPlanner.updated(
            rows, "module:ECM", FunctionalTestOutcome.FAILED, "No response", "Sans réponse"
        )
        assertEquals(FunctionalTestOutcome.FAILED, updated.first { it.key == "module:ECM" }.outcome)
        assertEquals(FunctionalTestOutcome.PASSED, updated.first { it.key == "connector:BLE" }.outcome)
    }

    @Test fun flexFuelObdStatusExposesPhysicalIdentityEvidenceInBothLocales() {
        val en = java.io.File("src/main/res/values/strings.xml").readText()
        val fr = java.io.File("src/main/res/values-fr/strings.xml").readText()
        val panel = java.io.File("src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt").readText()
        val keys = listOf(
            "flexfuel_obd_parameters_observed_identity",
            "flexfuel_obd_vin_match_verified",
            "flexfuel_obd_vin_match_unverified"
        )
        keys.forEach { key ->
            assertTrue("Missing EN resource: $key", en.contains("name=\"$key\""))
            assertTrue("Missing FR resource: $key", fr.contains("name=\"$key\""))
            assertTrue("Panel does not render: $key", panel.contains("R.string.$key"))
        }
        assertTrue(panel.contains("observedFamily ?: \"—\""))
        assertTrue(panel.contains("osId?.toString() ?: \"—\""))
        assertTrue(panel.contains("physicallyCorroborated"))
        assertTrue(panel.contains("physicallyCorroborated && !state.gmlanIdentityFailed"))
        assertTrue(panel.contains("current.responder == it.responseCanId"))
        assertTrue(panel.contains("it == \\\"E39\\\" || it == \\\"E39A\\\""))
    }
}