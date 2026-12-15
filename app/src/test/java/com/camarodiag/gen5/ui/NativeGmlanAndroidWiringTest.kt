package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Release-only source contract: Android uses CamaroDiag's own GM read service. */
class NativeGmlanAndroidWiringTest {
    private val vm = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
    private val screen = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
    private val app = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()

    @Test fun directGmIdentityRequiresPriorPhysicalEcmResponderAndNegotiatedCan() {
        val admission = vm.substringAfter("fun canReadGmlanIdentification(): Boolean {")
            .substringBefore("fun readGmlanIdentification()")
        assertTrue(admission.contains("hasMatchingPhysicalCamaro()"))
        assertTrue(admission.contains("workspace.ecuIdentityFromSimulation"))
        assertTrue(admission.contains("workspace.ecuVinResponse"))
        assertTrue(admission.contains("workspace.vinComparison?.matches == true"))
        assertTrue(admission.contains("workspace.respondingEcuAddresses.any"))
        assertTrue(admission.contains("7E8"))
        assertTrue(admission.contains("33 in obdManager.availableUdsReadProfiles(0x7E0,0x7E8)"))
        assertFalse(admission.contains("GdsCalibrationHistoryPreview"))
    }

    @Test fun directReadUsesNativeGmServiceAndExistingBridgePath() {
        val read = vm.substringAfter("fun readGmlanIdentification()")
            .substringBefore("fun readFlexFuelIdentification()")
        assertTrue(read.contains("check(canReadGmlanIdentification())"))
        assertTrue(read.contains("obdManager.readSelectedGmlanIdentity("))
        assertTrue(read.contains("obdManager.readGmlanIdentification(guard)"))
        assertTrue(read.contains("GMLAN identity context changed"))
        assertTrue(read.contains("Lfx2012IdentityComparison.captureOperatingSystem"))
        assertFalse(read.contains("launchGds2"))
        assertFalse(read.contains("Runtime.getRuntime()"))
    }

    @Test fun flexFuelIdentityAutomaticallyFollowsOnlyAQualifiedPhysicalMode09Read() {
        val path = vm.substringAfter("fun readFlexFuelIdentification()")
            .substringBefore("fun readCalibrationIdentification()")
        assertTrue(path.contains("readCalibrationIdentification()"))
        assertTrue(path.contains("job.join()"))
        assertTrue(path.contains("request != calibrationIdentityGeneration"))
        assertTrue(path.contains("job.isCancelled"))
        assertTrue(path.contains("functionalCampaignBlocked()"))
        assertTrue(path.contains("!hasMatchingPhysicalCamaro()"))
        assertTrue(path.contains("!canReadGmlanIdentification()"))
        assertTrue(path.contains("state.ecuIdentityFromSimulation"))
        assertTrue(path.contains("state.vinComparison?.matches != true"))
        assertTrue(path.contains("readGmlanIdentification()"))
        assertFalse(path.contains("!obdManager.isJ2534BridgeConnected()"))
    }

    @Test fun flexFuelScreenOffersNativeReadWithoutRequiringWindowsBridge() {
        assertTrue(screen.contains("gmlanPhysicalRouteAvailable: Boolean"))
        assertTrue(screen.contains("enabled = canPin && gmlanPhysicalRouteAvailable"))
        assertTrue(screen.contains("if (!gmlanPhysicalRouteAvailable)"))
        assertTrue(screen.contains("GM read unavailable: verify the physical VIN"))
        assertTrue(app.contains("gmlanPhysicalRouteAvailable = viewModel.canReadGmlanIdentification()"))
        assertTrue(app.contains("onReadGmlan = viewModel::readGmlanIdentification"))
        assertFalse(screen.contains("if (state.isJ2534BridgeConnected)"))
    }
}
