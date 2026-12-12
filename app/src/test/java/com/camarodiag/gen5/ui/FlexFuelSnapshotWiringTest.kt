package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class FlexFuelSnapshotWiringTest {
    @Test fun identityBaselineActionsRequirePhysicalMatchingTarget() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        for ((start, end) in listOf(
            "fun pinFlexFuelIdentityBaseline()" to "fun clearFlexFuelIdentityBaseline()",
            "fun pinFlexFuelOperatingSystemBaseline()" to "fun clearFlexFuelOperatingSystemBaseline()"
        )) {
            assertTrue(model.contains(start))
            assertTrue(model.contains(end))
            val action = model.substringAfter(start).substringBefore(end)
            assertTrue(action.contains("requirePremiumLicense()"))
            assertTrue(action.contains("state.ecuIdentityFromSimulation"))
            assertTrue(action.contains("obdManager.isSimulationActive"))
            assertTrue(action.contains("obdManager.isDemoMode"))
            assertTrue(action.contains("Lfx2012FuelReadOnly.isTargetProfile("))
            assertTrue(action.contains("selected.vin.trim().uppercase(java.util.Locale.ROOT)"))
            assertTrue(action.indexOf("isTargetProfile(") < action.indexOf("_calibrationWorkspace.update"))
        }
    }

    @Test fun cancellationRetainsOnlyThePreviousScopedObservationAndNotAFailedNewRead() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val acquisition = model.substringAfter("fun readLfx2012FuelSnapshot()")
            .substringBefore("fun stopLfx2012FuelSnapshot()")
        assertTrue(acquisition.contains("it.verifiedVin == expectedVin && it.verifiedResponder != null"))
        val cancelled = acquisition.substringAfter("catch (cancelled: CancellationException)")
            .substringBefore("catch (error: Exception)")
        assertTrue(cancelled.contains("if (current())"))
        assertTrue(cancelled.contains("fuelReadOnlySnapshot = previousSnapshot"))
        assertTrue(cancelled.contains("R.string.flexfuel_lfx2012_cancelled"))
        val failed = acquisition.substringAfter("catch (error: Exception)")
        assertTrue(failed.contains("fuelReadOnlySnapshot = null"))
        assertFalse(failed.contains("fuelReadOnlySnapshot = previousSnapshot"))
        assertTrue(model.substringAfter("private fun invalidateFuelHistoryForConnectionChange()")
            .substringBefore("private fun clearVehicleEvidence(").contains("fuelReadOnlySnapshot = null"))
        val screen = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
            .substringAfter("internal fun Lfx2012FlexFuelCard(")
        assertTrue(screen.contains("R.string.flexfuel_lfx2012_retained_sample"))
        assertTrue(screen.contains("fuelSnapshot.observedAtUtcMillis"))
    }
}
