package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class MileagePilotageAdmissionTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
    }

    @Test fun odometerShowsUnavailableChannelAndRequiresAdmittedRouteAndVin() {
        val screen = source.substringAfter("fun MileageScreen(").substringBefore("\n@Composable")
        assertTrue(screen.contains("if (!standardReadAvailable) Text"))
        assertTrue(screen.contains("if (!validRouteVin) Text"))
        assertTrue(screen.contains("remember(selectedVin, supportedVehicle, connectionGeneration)"))
        val admission = screen.substringAfter("val canReadRoute=").substringBefore("OutlinedButton")
        assertTrue(admission.contains("!externalBusy"))
        assertTrue(admission.contains("validRouteVin"))
        assertTrue(admission.contains("selectedAvailability==MileageAuditEngine.RouteAvailability.AVAILABLE"))
        assertFalse(admission.contains("selectedAvailability==null"))
        assertTrue(source.contains("standardReadAvailable = readAvailable"))
        assertTrue(source.contains("selectedVin = vehicle.vin"))
    }

    @Test fun odometerInputsAreVinScopedAndRouteConsentIsRevokedWhenBusy() {
        val screen = source.substringAfter("fun MileageScreen(").substringBefore("\n@Composable")
        for (field in listOf("route", "dids", "km", "notes", "interval", "includeFaultHistory")) {
            assertTrue(screen.contains("var $field by remember(selectedVin)"))
        }
        assertTrue(screen.contains("LaunchedEffect(selectedAvailability, externalBusy, standardAuditBusy, exploring)"))
        assertTrue(screen.contains("selectedAvailability != MileageAuditEngine.RouteAvailability.AVAILABLE"))
        assertTrue(screen.contains("externalBusy || standardAuditBusy || exploring) confirmed = false"))
    }

    @Test fun pilotageDoesNotKeepConfirmationAfterRouteOrSessionBecomesUnavailable() {
        val screen = source.substringAfter("fun VehicleControlsScreen(").substringBefore("\n@Composable")
        assertTrue(screen.contains("remember(connectionGeneration, vehicle)"))
        assertTrue(screen.contains("if (!bodyAvailable || busy) pendingBodyProbe = false"))
        assertTrue(screen.contains("if (bodyAvailable && !busy)"))
        assertTrue(screen.contains("if (!validVin) Text"))
        assertTrue(screen.contains("if (!evapAvailable) Text"))
        val route = source.substringAfter("DiagTab.CONTROL -> key(accountUid)").substringBefore("VehicleControlsScreen(")
        assertTrue(route.contains("liveCanMonitorState.isDoIpActive"))
    }

    @Test fun automaticMileageAuditIsConsumedOnlyAfterAdmission() {
        assertTrue(source.contains("autoAuditRequested = viewModel.runMileageAudit()"))
        val screen = source.substringAfter("fun MileageScreen(").substringBefore("\n@Composable")
        assertTrue(screen.contains("auditMessage?.let { Text(it"))
        val model = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
            .substringAfter("fun runMileageAudit(): Boolean")
            .substringBefore("/** Executes a complete, standards-based read-only OBD-II scan")
        assertTrue(model.contains("return false"))
        assertTrue(model.contains("return true"))
        val failure = model.substringAfter("catch (error: Exception)")
        val cleanup = failure.indexOf("reportConnectionLoss(error)")
        val staleGuard = failure.indexOf("if (!current())", cleanup)
        val publication = failure.indexOf("_mileageReport.value = MileageAuditEngine.evaluate", staleGuard)
        assertTrue(cleanup >= 0 && staleGuard > cleanup && publication > staleGuard)
        assertTrue(failure.substring(staleGuard, publication).contains("return@launch"))
    }

    @Test fun interruptedMileageEvidenceIsSavedBeforeConnectionInvalidation() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
            .substringAfter("private fun runMileageExploration(")
            .substringBefore("fun stopMileageExploration()")
        val deferred = model.indexOf("connectionFailure = error")
        val save = model.indexOf("mileageHistoryStore.append(owner,report,next,::guard)")
        val cleanup = model.indexOf("reportConnectionLoss(failure)")
        assertTrue(deferred >= 0 && save > deferred && cleanup > save)
        assertFalse(model.contains("reportConnectionLoss(error)"))
        assertTrue(model.contains("authenticatedAccountUid == owner && _vehicle.value == selected"))
        assertTrue(model.contains("if (current()) {"))
    }

    @Test fun odometerPrimaryDisplayUsesOnlyValidatedMileageAndCitesBcmReference() {
        val screen=source.substringAfter("fun MileageScreen(").substringBefore("\n@Composable")
        assertTrue(screen.contains("val usableKm = item.usableKmValue"))
        assertTrue(screen.contains("text = usableKm?.let"))
        assertFalse(screen.contains("text = item.kmValue?.let"))
        assertTrue(screen.contains("if (item.kmValue != null && usableKm == null)"))
        assertTrue(screen.contains("R.string.mileage_bcm_storage_reference"))
    }

    @Test fun pilotageRetainsItsOwnBcmHistoryAndNeverDisplaysAnotherRouteAsRunning(){
        val route=source.substringAfter("DiagTab.CONTROL -> key(accountUid)").substringBefore("DiagTab.SETTINGS ->")
        assertTrue(route.contains("probe.plan.vin==bodyVin"))
        assertTrue(route.contains("probe.plan.route==MileageAuditEngine.Route.BCM&&probe.plan.identityOnly"))
        assertTrue(route.contains("mileageHistory.filter(::matchesBody).maxByOrNull{it.startedAtMs}"))
        assertTrue(route.contains("bodyProbeBusy = mileageExploreBusy&&activeBody!=null"))
        assertTrue(route.contains("bodyProbeMessage = if(activeBody!=null)mileageExploreMessage else"))
        assertTrue(source.contains("remember(accountUid, connectionGeneration, vehicle, simulationProfile)"))
    }
}
