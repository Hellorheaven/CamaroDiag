package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PilotageWiringTest {
    private val app = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
    private val model = viewModelSources()
    private val screen = app.substringAfter("fun VehicleControlsScreen(").substringBefore("fun ModulesScreen(")

    @Test fun openingPilotageRestoresScopedHistoryWithoutStartingAProbe() {
        val entry = app.substringAfter("DiagTab.CONTROL -> key(accountUid) {")
            .substringBefore("val controlBusy")
        assertTrue(entry.contains("LaunchedEffect(accountUid, connectionGeneration, vehicle, licenseLevel, licenseConfirmed,"))
        assertTrue(entry.contains("simulationProfile, diagnosticAdmissionRevision, mileageExploreBusy)"))
        assertTrue(entry.contains("!mileageExploreBusy && mileageHistory.isEmpty() && mileageExploration == null"))
        assertTrue(entry.contains("viewModel.restoreMileageExploration()"))
        assertFalse(entry.contains("probePilotageBody"))
        assertFalse(entry.contains("runMileageAudit()"))
        val restore = model.substringAfter("fun restoreMileageExploration()")
            .substringBefore("fun selectMileageHistoryCapture(")
        assertTrue(restore.contains("hasPremiumLicense()"))
        assertTrue(restore.contains("canResumeExport(generation,owner)"))
        assertTrue(restore.contains("val connection=connectionAttemptGeneration"))
        assertTrue(restore.contains("connection==connectionAttemptGeneration"))
    }

    @Test fun pilotageCallsExistingPhysicalDiagnosticPaths() {
        assertTrue(app.contains("onProbeBody = viewModel::probePilotageBody"))
        assertTrue(app.contains("val controlBusy = diagnosticAdmissionBlocked ||"))
        assertTrue(app.contains("viewModel.diagnosticAdmissionRevision.collectAsState()"))
        assertTrue(screen.contains("onProbeBody(connectionGeneration, vehicle)"))
        val body = model.substringAfter("fun probePilotageBody(").substringBefore("fun probeMileageRoute(")
        assertTrue(body.contains("confirmedConnection != connectionAttemptGeneration"))
        assertTrue(body.contains("confirmedVehicle != _vehicle.value"))
        assertTrue(body.contains("VehicleVinMatcher.isCamaroCandidate(confirmedVehicle.vin)"))
        assertTrue(body.contains("functionalCampaignBlocked()"))
        assertTrue(body.contains("mileageRouteAvailability(MileageAuditEngine.Route.BCM)"))
        assertTrue(body.contains("return runMileageExploration(MileageAuditEngine.Route.BCM"))
        assertTrue(app.contains("onRunEvap = viewModel::runFunctionalEvapTest"))
        assertTrue(screen.contains("Button(onClick = onScan"))
        assertTrue(screen.contains("probe.plan.identityOnly"))
        assertTrue(screen.contains("probe.plan.route == MileageAuditEngine.Route.BCM"))
        assertTrue(screen.contains("bodyRoute?.availability == MileageAuditEngine.RouteAvailability.AVAILABLE"))
    }

    @Test fun pilotageShowsActualScanEvidenceAndCanCancelOnlyStandardScan() {
        assertTrue(app.contains("scanReport = obdScanReport"))
        assertTrue(app.contains("scanMessage = obdScanMessage"))
        assertTrue(app.contains("viewModel.canStopFullObdScan() -> viewModel::stopFullObdScan"))
        assertTrue(app.contains("onStopStandardScan = if (viewModel.canStopFullObdScan())"))
        assertTrue(app.contains("functionalTests.context?.transport == \"NATIVE_USB_CU1\" -> viewModel::cancelFunctionalTests"))
        assertTrue(screen.contains("report.nativeUsbEvidence != null ->"))
        assertTrue(screen.contains("R.string.obd_physical_can_scope"))
        val scanUi = File("src/main/java/com/camarodiag/gen5/ui/ObdScanScreen.kt").readText()
        assertTrue(scanUi.contains("else if (isScanning && onStopStandardScan != null)"))
        assertTrue(screen.contains("report.unverifiedDtcModes"))
        assertTrue(screen.contains("R.string.obd_not_available"))
        assertTrue(screen.contains("R.string.obd_real_scan_scope"))
        assertTrue(screen.contains("R.string.obd_offline_simulation_notice"))
        val scope=screen.substringAfter("val scopeNotice = when {").substringBefore("Text(scopeNotice")
        assertTrue(scope.indexOf("simulated ->") in 0 until scope.indexOf("report.nativeUsbEvidence != null"))
        assertTrue(scope.indexOf("simulated ->") in 0 until scope.indexOf("report.physicalCanResponder != null"))
        assertTrue(screen.contains("onClick = onOpenDtcs"))
        val cancel = model.substringAfter("fun stopFullObdScan()").substringBefore("fun runFullObdScan()")
        assertTrue(cancel.contains("val job = fullObdScanJob ?: return"))
        assertTrue(cancel.contains("job.cancel()"))
        assertFalse(cancel.contains("functionalTestJob"))
        assertFalse(cancel.contains("fullObdScanJob = null"))
    }

    @Test fun activeTestRequiresTwoConfirmationsAndCurrentOwnerScope() {
        assertTrue(screen.contains("remember(connectionGeneration, vehicle)"))
        assertTrue(screen.contains("EcuWriteConsentFlow.afterWarningOk(step)"))
        assertTrue(screen.contains("EcuWriteConsentFlow.approvalForContext(step, true, connectionGeneration"))
        assertTrue(screen.contains("!evapAvailable || busy || !ownerAllowed || !validVin"))
        assertTrue(screen.contains("context.connectionGeneration == connectionGeneration"))
        val admission = model.substringAfter("fun canRunPilotageEvap()").substringBefore("fun canRunFunctionalEvapTest()")
        assertTrue(admission.contains("confirmFunctionalTestOwner"))
        assertTrue(admission.contains("!obdManager.isSimulationActive"))
        assertTrue(admission.contains("canMonitorJob?.isCompleted != false"))
        assertTrue(admission.contains("fullObdScanJob?.isCompleted != false"))
        assertTrue(admission.contains("!_liveCanMonitorState.value.isDoIpActive"))
        assertTrue(model.substringAfter("private fun runFunctionalObdMutation(")
            .substringBefore("fun cancelFunctionalTests()").contains("!canRunPilotageEvap()) return"))
    }

    @Test fun pilotageCanStopAnActiveTestAndDisplayNormalizedBodyIdentity() {
        assertTrue(app.contains("onStopEvap = viewModel::cancelFunctionalTests"))
        assertTrue(screen.contains("if (currentEvap?.running == true) {"))
        assertTrue(screen.contains("OutlinedButton(onClick = onStopEvap"))
        assertTrue(screen.contains("probe.plan.vin == vehicle.vin.trim().uppercase(java.util.Locale.ROOT)"))
    }

    @Test fun pilotageDistinguishesPartialInventoryAndInterruptedHistory(){
        assertTrue(screen.contains("report.pidInventoryComplete != true || report.pidAttributionIncomplete"))
        assertTrue(screen.contains("the displayed count is observed, not exhaustive"))
        assertTrue(screen.contains("else if (bodyProbeBusy) \"RUNNING\""))
        assertTrue(screen.contains("Interrupted / incomplete observation"))
    }

    @Test fun scanErrorDoesNotOverwriteReplacementSession() {
        val scan = model.substringAfter("fun runFullObdScan()")
        assertTrue(scan.contains("if (current()) _obdScanMessage.value = localizedContext.getString(R.string.msg_full_scan_failed)"))
    }

    @Test fun activeTestsVerifyProtocolBeforeRecipeAndAfterRestoration() {
        val transport = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
            .substringAfter("private suspend fun <T> withPrimaryObdMutationSession(")
            .substringBefore("/** Invalidates ECU-specific support data")
        val setup = transport.indexOf("CanMonitorProtocolPolicy.verifiedElmProtocol(protocol, selected)")
        val recipe = transport.indexOf("recipe(protocol, ::requireCurrent)")
        val restored = transport.indexOf("CanMonitorProtocolPolicy.verifiedElmProtocol(original.protocol, observed)")
        assertTrue(setup >= 0 && recipe > setup && restored > recipe)
        assertTrue(transport.contains("if (!restored) failUnrestorableSession(epoch)"))
        val mutation = model.substringAfter("private fun runFunctionalObdMutation(")
            .substringBefore("fun cancelFunctionalTests()")
        assertTrue(mutation.contains("reportConnectionLoss(error)"))
    }

    @Test fun cancelledGmAndDoIpOperationsRetainCleanupReservation() {
        val invalidation = model.substringAfter("private fun invalidateEnhancedUdsReads()")
            .substringBefore("internal fun launchEnhancedUdsRead(")
        val cancellation = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
            .substringAfter("fun cancelDirectDoIp()")
            .substringBefore("fun inspectDirectDoIpGateway(")
        for (block in listOf(invalidation, cancellation)) {
            assertTrue(block.contains("enhancedUdsJob?.cancel()"))
            assertFalse(block.contains("enhancedUdsJob = null"))
        }
        val admission = model.substringAfter("internal fun launchEnhancedUdsRead(")
            .substringBefore("val generation = ++enhancedUdsGeneration")
        assertTrue(admission.contains("enhancedUdsJob?.isCompleted == false"))
        assertTrue(admission.contains("detachedCanMonitorJob?.isCompleted == false"))
        assertTrue(admission.contains("nativeFunctionalCleanup?.isCompleted == false"))
        assertFalse(admission.contains("if (journalDoIp &&"))
    }

    @Test fun pilotageRetainsOnlyScopedBodyObservationsAndLinksOwnerTests() {
        assertTrue(app.contains("onOpenFunctionalTests = { currentTab = DiagTab.FUNCTIONAL_TESTS }"))
        assertTrue(screen.contains("if (ownerAllowed) OutlinedButton(onClick = onOpenFunctionalTests"))
        // Stop is available as soon as the scoped probe is running,
        // even before its first retained observation is published.
        assertTrue(screen.contains("if (bodyProbeBusy) {"))
        assertTrue(screen.contains("OutlinedButton(onClick = onStopBodyProbe"))
        assertFalse(screen.contains("if (bodyProbeBusy && currentBody != null)"))
        assertTrue(screen.contains("Last retained observation — not a new read."))
        val scoped = screen.substringAfter("val currentBody =").substringBefore("val remoteStartAssessment")
        assertTrue(scoped.contains("probe.plan.identityOnly"))
        assertTrue(scoped.contains("probe.plan.route == MileageAuditEngine.Route.BCM"))
        assertTrue(scoped.contains("probe.plan.vin == vehicle.vin.trim()"))
        assertFalse(scoped.contains("bodyRequestedAt"))
    }

    @Test fun allFunctionalCampaignsRespectConsoleAndDiagnosticCleanup() {
        val coordinator = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val gate = coordinator.substringAfter("internal fun functionalCampaignBlocked()")
            .substringBefore("internal fun reportConsoleBusy()")
        assertTrue(gate.contains("diagnosticCampaignPending()"))
        for (job in listOf("canMonitorJob", "canRequestJob", "detachedCanMonitorJob", "detachedCanRequestJob")) {
            assertTrue(gate.contains("$job?.isCompleted == false"))
        }
        assertTrue(gate.contains("it.isDoIpActive"))
        for (name in listOf("runFunctionalTests", "runFunctionalNetwork", "runFunctionalPhysicalScan",
            "runFunctionalFreeze", "runFunctionalLive", "runFunctionalLegacyRead", "runFunctionalLegacyMutation")) {
            val admission = model.substringAfter("fun $name(").substringBefore("val account")
            assertTrue(name, admission.contains("if (functionalCampaignBlocked())"))
            assertTrue(name, admission.contains("R.string.can_sniffer_busy"))
        }
    }

    @Test fun pilotageStopCannotCancelAnotherMileageRouteOrReplacementConnection(){
        assertTrue(app.contains("onStopBodyProbe = { viewModel.stopPilotageBodyProbe(connectionGeneration, vehicle) }"))
        val stop=model.substringAfter("fun stopPilotageBodyProbe(").substringBefore("fun restoreMileageExploration()")
        assertTrue(stop.contains("confirmedConnection!=connectionAttemptGeneration"))
        assertTrue(stop.contains("confirmedVehicle!=_vehicle.value"))
        assertTrue(stop.contains("!_mileageExploreBusy.value"))
        assertTrue(stop.contains("!plan.identityOnly||plan.route!=MileageAuditEngine.Route.BCM"))
        assertTrue(stop.contains("plan.vin!=confirmedVehicle.vin.trim().uppercase"))
        assertTrue(stop.contains("stopMileageExploration()"))
    }

    @Test fun unavailableBodyCommandsAreNotPromotedByIdentityProbe() {
        assertTrue(screen.contains("VehicleControlCatalog().forVehicle(vehicle, admittedClimateActions)"))
        assertTrue(screen.contains("ControlAvailability.NOT_IMPLEMENTED"))
        assertFalse(screen.contains("inputOutputControlByIdentifier("))
    }

    @Test fun rejectedBodyProbeShowsItsOwnAdmissionErrorWithoutReusingOldAudit() {
        assertTrue(screen.contains("bodyAdmissionError = onProbeBody(connectionGeneration, vehicle)"))
        assertTrue(screen.contains("if (bodyAdmissionError != null) bodyRequestedAt = null"))
        assertTrue(screen.contains("bodyAdmissionError?.takeIf"))
        val body = model.substringAfter("fun probePilotageBody(").substringBefore("fun probeMileageRoute(")
        assertTrue(body.contains("return _mileageExploreMessage.value"))
        assertTrue(body.contains("return runMileageExploration(MileageAuditEngine.Route.BCM"))
        val route=model.substringAfter("private fun runMileageExploration(").substringBefore("fun stopMileageExploration(")
        assertTrue(route.contains("val admitted=launchEnhancedUdsRead"))
        assertTrue(route.contains("return if(admitted)null else rejected("))
        val launch=model.substringAfter("internal fun launchEnhancedUdsRead(").substringBefore("fun cancelDirectDoIp(")
        assertTrue(launch.contains("return false"))
        assertTrue(launch.contains("return true"))
    }

    @Test fun missingVehicleIdentityHasADirectRecoveryNavigation() {
        assertTrue(screen.contains("if (!validVin || !camaro2012Body) OutlinedButton(onClick=onOpenVehicle"))
        assertTrue(app.contains("onOpenVehicle = { currentTab = DiagTab.SETUP }"))
    }

    @Test fun rejectedPilotageLicenseAlwaysHasVisibleMessage() {
        val body = model.substringAfter("fun probePilotageBody(").substringBefore("fun probeMileageRoute(")
        assertTrue(body.contains("_connectionMessage.value.orEmpty().ifBlank"))
        assertTrue(body.contains("R.string.license_required_for_feature"))
    }

    @Test fun missingBodyRouteDoesNotLeaveProbeUnavailableWithoutExplanation() {
        assertTrue(screen.contains("else if (bodyRoute == null) Text(stringResource(R.string.control_body_route_unavailable)"))
    }
}
