package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/**
 * v2.1.1 user-reported paths: CAN ATMA refusal, odometer no-result and
 * the Pilotage menu. These source-level regression checks run only in
 * the grouped v2.1.2 release campaign; physical adapter testing is separate.
 */
class V211ReportedScreensRecoverySourceTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
    }

    @Test fun cloneWithoutPassiveMonitorCannotOfferMisleadingAutoCapture() {
        assertTrue(source.contains(
            "enabled = !state.autoCanProfileLocked && availableRawCanProfiles.isNotEmpty()"
        ))
        assertTrue(source.contains("canReadObdAvailable"))
        assertTrue(source.contains("monitorUnavailableReason"))
        assertTrue(source.contains("onInspectConnection()"))
        assertTrue(source.contains("onOpenAdapter"))
        assertTrue(source.contains("onStop ="))
    }

    @Test fun odometerRefreshShowsUnavailableTransportEvidenceInsteadOfDeadButton() {
        val mileageScreen = source.substringAfter("fun MileageScreen(")
        assertTrue(mileageScreen.contains("OutlinedButton(onClick = onRefreshAudit,"))
        assertTrue(mileageScreen.contains("enabled = !exploring && !externalBusy"))
        assertFalse(mileageScreen.contains(
            "OutlinedButton(onClick = onRefreshAudit,enabled=standardReadAvailable"
        ))
        val vm = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        assertTrue(vm.contains("MileageAuditEngine.unavailableStandardReading("))
        assertTrue(vm.contains("fun runMileageAudit(): Boolean"))
        assertTrue(vm.contains("MileageAuditEngine.standardVinStatus(selectedVin, auditVin)"))
    }

    @Test fun pilotageClimatePanelExposesDistinctActuatorButtonsButNoUnqualifiedTransport() {
        val ui = source.substringAfter("fun VehicleControlsScreen(")
        assertTrue(ui.contains("VehicleControlGroup.CLIMATE"))
        assertTrue(ui.contains("onExecuteVehicleControl: ((VehicleControlId) -> Unit)? = null"))
        assertTrue(ui.contains("qualifiedVehicleControlIds: Set<VehicleControlId> = emptySet()"))
        assertTrue(ui.contains("VehicleControlCatalog().forVehicle(vehicle, admittedClimateActions)"))
        assertTrue(ui.contains("remember(vehicle, admittedClimateActions)"))
        assertFalse(ui.contains("onExecuteVehicleControl?.invoke(capability.id)"))
        assertTrue(ui.contains("capability.availability == ControlAvailability.AVAILABLE"))
        assertTrue(ui.contains("capability.id in qualifiedVehicleControlIds"))
        assertTrue(ui.contains("ownerAllowed && validVin && camaro2012Body && !busy"))
        assertTrue(ui.contains("VehicleControlTarget.REAR_DEFOG_CIRCUIT"))
        assertTrue(ui.contains("pendingClimateControl"))
        assertTrue(ui.contains("climateConfirmationStage"))
        assertTrue(ui.contains("clearClimateConfirmation()"))
        assertTrue(ui.contains("if (climateConfirmationStage == 0) climateConfirmationStage = 1"))
        assertTrue(ui.contains("onExecuteVehicleControl?.invoke(action)"))
    }

    @Test fun pilotageIsStillListedWithoutClaimingEightCommandsAreImplemented() {
        assertTrue(source.contains("DiagTab.FLEXFUEL, DiagTab.CONTROL"))
        assertTrue(source.contains("DiagTab.CONTROL -> key(accountUid)"))
        assertTrue(source.contains("VehicleControlsScreen("))
        assertTrue(source.contains("pilotage_gds2_definition_not_action"))
        assertTrue(source.contains("Les huit commandes carrosserie non implémentées restent désactivées"))
    }
}
