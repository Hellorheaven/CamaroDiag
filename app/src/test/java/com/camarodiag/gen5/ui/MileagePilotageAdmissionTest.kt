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
}
