package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression guards for the Compose entry point and its visible admission error. */
class MileageAuditScreenContractTest {
    @Test fun initialAuditIsReconsideredWhenAccountRightsResolve() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val entry = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        assertTrue(entry.contains("LaunchedEffect(accountUid, connectionGeneration, vehicle, readAvailable, auditBlocked,"))
        assertTrue(entry.contains("licenseLevel, licenseConfirmed, simulationProfile)"))
        assertTrue(entry.contains("autoAuditRequested = viewModel.runMileageAudit()"))
        assertTrue(entry.contains("auditMessage = mileageAuditMessage"))
    }

    @Test fun historyRestoreReactsToLateAccountRightsWithoutOverwritingConnectionMessages() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val entry = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        assertTrue(entry.contains("LaunchedEffect(accountUid, connectionGeneration, vehicle, licenseLevel, licenseConfirmed,"))
        assertTrue(entry.contains("simulationProfile, diagnosticAdmissionRevision, mileageExploreBusy)"))
        val vm = viewModelSources()
        val restore = vm.substringAfter("fun restoreMileageExploration()").substringBefore("fun selectMileageHistoryCapture(")
        assertTrue(restore.contains("if(!hasPremiumLicense()"))
        org.junit.Assert.assertFalse(restore.contains("requirePremiumLicense()"))
    }

    @Test fun deniedAuditPublishesItsErrorOnTheOdometerPage() {
        val vm = viewModelSources()
        val admission = vm.substringAfter("fun runMileageAudit(): Boolean {")
            .substringBefore("val generation=")
        assertTrue(admission.contains("if (!requirePremiumLicense())"))
        assertTrue(admission.contains("_mileageAuditMessage.value = _connectionMessage.value"))
        assertTrue(admission.contains("?.takeIf { it.isNotBlank() }"))
        assertTrue(admission.contains("R.string.license_required_for_feature"))
        val denied = admission.substringAfter("if (!requirePremiumLicense())")
            .substringBefore("if (fuelSnapshotJob")
        assertTrue(denied.contains("_mileageReport.value = null"))
        val busy = admission.substringAfter("if (fuelSnapshotJob")
            .substringBefore("val generation=")
        assertTrue(busy.contains("_mileageReport.value = null"))
        assertTrue(busy.contains("R.string.can_sniffer_busy"))
        assertTrue(admission.contains("return false"))
    }

    @Test fun sessionExportPreservesSourceEvidenceAndVinQualification() {
        val vm = viewModelSources()
        val export = vm.substringAfter("fun saveCurrentSession()").substringBefore("fun deleteSavedSession(")
        assertTrue(export.contains("MileageSessionEvidenceJson.encode(v.vin, it)"))
        val evidence = File("src/main/java/com/camarodiag/gen5/ui/MileageSessionEvidenceJson.kt").readText()
        assertTrue(evidence.contains("row.usableKmValue"))
        assertTrue(evidence.contains("MileageAuditEngine.StandardVinStatus.MATCHED"))
        assertTrue(evidence.contains("row.didInfo"))
        assertTrue(evidence.contains("row.confidence.name"))
    }

    @Test fun missingOrConflictingVehicleIdentityLinksToVehicleSelection() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val entry = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        assertTrue(entry.contains("onOpenVehicle={currentTab=DiagTab.SETUP}"))
        val screen = ui.substringAfter("fun MileageScreen(")
        assertTrue(screen.contains("vehicleSelectionNeedsAttention"))
        assertTrue(screen.contains("MileageAuditEngine.StandardVinStatus.MISMATCH"))
        assertTrue(screen.contains("onOpenVehicle?.let"))
    }

    @Test fun standardOdometerRowDisplaysSpecificLocalizedAcquisitionOutcome() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val caveat = ui.substringAfter("private fun localizedMileageCaveat(")
            .substringAfter("\"OBD_A6\" ->").substringBefore("\"OBD_D3\" ->")
        assertTrue(caveat.contains("if (french) item.caveatFr else item.caveatEn"))
        assertTrue(caveat.contains(".ifBlank"))
        val vm = viewModelSources()
        val audit = vm.substringAfter("fun runMileageAudit(): Boolean").substringBefore("fun canRunFirebaseTests(")
        for (status in listOf("NOT_ADVERTISED", "INVENTORY_INCOMPLETE", "VIN_UNVERIFIED",
            "OTHER_RESPONDER", "INCOMPLETE_RESPONSE", "CONFLICTING_VALUES", "NO_VALID_RESPONSE"))
            assertTrue(audit.contains("OdometerEvidenceStatus.$status"))
        assertTrue(audit.contains("evidenceReason.first,evidenceReason.second"))
    }

    @Test fun existingReleaseMileageCheckExportsIncompleteInventoryAndSeparateAttempts() {
        val vm = viewModelSources()
        val check = vm.substringAfter("checkRead(\"release:odometer\"").substringBefore("checkRead(\"release:flex-identity\"")
        assertTrue(check.contains("raw.rawPidAttempts.toSortedMap()"))
        assertTrue(check.contains("firstUnresolvedPid"))
        assertTrue(check.contains("advertisedA6Responders"))
        assertTrue(check.contains("vinMatched"))
        assertTrue(check.contains("FunctionalTestOutcome.NOT_TESTED"))
    }

    @Test fun savedMileageSummaryIsProjectedButRawEvidenceIsRetained() {
        val model = viewModelSources()
        val save = model.substringAfter("fun saveCurrentSession()").substringBefore("fun deleteSavedSession")
        assertTrue(save.contains("MileageAuditEngine.forSelectedVehicle(v.vin, it)"))
        assertTrue(save.contains("mileageSummary = selectedReport?.let"))
        assertTrue(save.contains("hasMileageDiscrepancy = selectedReport?.hasDiscrepancy"))
        assertTrue(save.contains("maxDeltaKm = selectedReport?.maxDeltaKm"))
        assertTrue(save.contains("MileageSessionEvidenceJson.encode(v.vin, it)"))
    }

    @Test fun mileageAdmissionAlsoRespectsPublishedConsoleOwnership() {
        val vm = viewModelSources()
        val admission = vm.substringAfter("fun runMileageAudit(): Boolean").substringBefore("val generation=")
        assertTrue(admission.contains("it.isDoIpActive || it.isCapturing || it.isSendingRequest"))
        val json = File("src/main/java/com/camarodiag/gen5/ui/MileageSessionEvidenceJson.kt").readText()
        assertTrue(json.contains("usableConfidence"))
        assertTrue(json.contains("row.usableKmValue != null"))
    }
    @Test fun malformedJ2534PidEvidenceDoesNotBecomeMileageOrDiscardIndependentReply() {
        val transport = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt").readText()
        val observation = transport.substringAfter("internal suspend fun observeOdometerPidEvidence")
            .substringBefore("suspend fun readStandardObdPid")
        assertTrue(observation.indexOf("exchangeScoped") < observation.indexOf("val accepted = try"))
        assertTrue(observation.contains("catch (_: IllegalArgumentException)"))
        assertTrue(observation.contains("OdometerPidReply(reply.toHex(), accepted)"))
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val read = manager.substringAfter("suspend fun readJ2534OdometerObservation")
            .substringBefore("suspend fun readJ2534StandardDtcs")
        assertTrue(read.contains("if (pid !in supported) return null"))
        assertTrue(read.contains("rawAttempts[pid] = listOf(reply.rawHex)"))
        assertTrue(read.contains("if (!reply.accepted) invalidReplies.add(pid)"))
        assertTrue(read.contains("reply.rawHex.takeIf { reply.accepted }"))
        assertTrue(read.contains("J2534StandardObd.stableOdometerVin(before, after)"))
        val vm = viewModelSources()
        assertTrue(vm.contains("0xA6 in physical.invalidPidReplies -> Obd2FeatureEngine.OdometerEvidenceStatus.INCOMPLETE_RESPONSE"))
        assertTrue(vm.contains("rawPidAttempts=physical.rawPidAttempts"))
        assertTrue(vm.contains("return raw ?: attempts.singleOrNull() ?: when"))
    }

    @Test fun automaticMileageAuditRetriesWhenLicenseResolutionChanges() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val entry = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        val gate = entry.substringAfter("var autoAuditRequested by remember")
            .substringBefore("LaunchedEffect(accountUid, connectionGeneration, vehicle, licenseLevel, licenseConfirmed,")
        assertTrue(gate.contains("licenseLevel"))
        assertTrue(gate.contains("licenseConfirmed"))
    }

    @Test fun licenseConfirmationChangeInvalidatesPhysicalMileageAndIdentityEvidence() {
        val main = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val admission = main.substringAfter("val previous = accessSnapshot")
            .substringBefore("if (previous.permitsOwnerTests()")
        assertTrue(admission.contains("previous.confirmed == next.confirmed"))
        val context = main.substringAfter("} else if (previous.profile != next.profile || previous.level != next.level ||")
            .substringBefore("internal fun hasPremiumLicense()")
        assertTrue(context.contains("previous.confirmed != next.confirmed"))
        assertTrue(context.contains("invalidateEnhancedUdsReads()"))
        assertTrue(context.contains("_mileageReport.value=null"))
    }

    @Test fun savedSessionExportRetainsJ2534AdapterEvidenceOnlyForMatchingVin() {
        val main = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val save = main.substringAfter("fun saveCurrentSession()").substringBefore("fun deleteSavedSession(")
        assertTrue(save.contains("_obdScanReport.value"))
        assertTrue(save.contains(".takeIf { it.vin == v.vin }"))
        assertTrue(save.contains(".adapterInfo"))
        assertTrue(save.contains(".put(\"obdScanAdapterInfo\", obdScanAdapterInfo?.let { JSONObject(it) } ?: JSONObject.NULL)"))
        val export = File("src/main/java/com/camarodiag/gen5/ui/ObdScanJsonExport.kt").readText()
        assertTrue(export.contains("JSONObject(report.adapterInfo)"))
    }
}
