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
        val vm = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val restore = vm.substringAfter("fun restoreMileageExploration()").substringBefore("fun selectMileageHistoryCapture(")
        assertTrue(restore.contains("if(!hasPremiumLicense()"))
        org.junit.Assert.assertFalse(restore.contains("requirePremiumLicense()"))
    }

    @Test fun deniedAuditPublishesItsErrorOnTheOdometerPage() {
        val vm = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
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
        val vm = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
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

    @Test fun existingReleaseMileageCheckExportsIncompleteInventoryAndSeparateAttempts() {
        val vm = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val check = vm.substringAfter("checkRead(\"release:odometer\"").substringBefore("checkRead(\"release:flex-identity\"")
        assertTrue(check.contains("raw.rawPidAttempts.toSortedMap()"))
        assertTrue(check.contains("firstUnresolvedPid"))
        assertTrue(check.contains("advertisedA6Responders"))
        assertTrue(check.contains("vinMatched"))
        assertTrue(check.contains("FunctionalTestOutcome.NOT_TESTED"))
    }
}
