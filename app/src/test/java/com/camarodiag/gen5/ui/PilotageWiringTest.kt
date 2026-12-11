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

    @Test fun unavailableBodyCommandsAreNotPromotedByIdentityProbe() {
        assertTrue(screen.contains("VehicleControlCatalog().forVehicle(vehicle)"))
        assertTrue(screen.contains("ControlAvailability.NOT_IMPLEMENTED"))
        assertFalse(screen.contains("inputOutputControlByIdentifier("))
    }
}
