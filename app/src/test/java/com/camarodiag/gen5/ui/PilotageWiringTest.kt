package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PilotageWiringTest {
    private val app = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
    private val model = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
    private val screen = app.substringAfter("fun VehicleControlsScreen(").substringBefore("fun ModulesScreen(")

    @Test fun pilotageCallsExistingPhysicalDiagnosticPaths() {
        assertTrue(app.contains("onProbeBody = { viewModel.probeMileageRoute(MileageAuditEngine.Route.BCM, true) }"))
        assertTrue(app.contains("onRunEvap = viewModel::runFunctionalEvapTest"))
        assertTrue(screen.contains("Button(onClick = onScan"))
        assertTrue(screen.contains("probe.plan.identityOnly"))
        assertTrue(screen.contains("probe.plan.route == MileageAuditEngine.Route.BCM"))
        assertTrue(screen.contains("bodyRoute?.availability == MileageAuditEngine.RouteAvailability.AVAILABLE"))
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
            .substringBefore("private fun launchEnhancedUdsRead(")
        val cancellation = model.substringAfter("fun cancelDirectDoIp()")
            .substringBefore("fun inspectDirectDoIpGateway(")
        for (block in listOf(invalidation, cancellation)) {
            assertTrue(block.contains("enhancedUdsJob?.cancel()"))
            assertFalse(block.contains("enhancedUdsJob = null"))
        }
        val admission = model.substringAfter("private fun launchEnhancedUdsRead(")
            .substringBefore("val generation = ++enhancedUdsGeneration")
        assertTrue(admission.contains("enhancedUdsJob?.isCompleted == false"))
        assertTrue(admission.contains("detachedCanMonitorJob?.isCompleted == false"))
        assertTrue(admission.contains("nativeFunctionalCleanup?.isCompleted == false"))
        assertFalse(admission.contains("if (journalDoIp &&"))
    }

    @Test fun unavailableBodyCommandsAreNotPromotedByIdentityProbe() {
        assertTrue(screen.contains("VehicleControlCatalog().forVehicle(vehicle)"))
        assertTrue(screen.contains("ControlAvailability.NOT_IMPLEMENTED"))
        assertFalse(screen.contains("inputOutputControlByIdentifier("))
    }
}
