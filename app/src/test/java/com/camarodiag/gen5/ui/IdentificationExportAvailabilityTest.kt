package com.camarodiag.gen5.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentificationExportAvailabilityTest {
    @Test fun anAddressWithoutObservedIdentityCannotBeExported() {
        val state = CalibrationWorkspaceState(
            ecuNameResponse = "  ",
            respondingEcuAddresses = listOf("7E8")
        )
        assertFalse(state.canExportIdentification)
    }

    @Test fun ecuNameAloneIsExportableOnlyAfterBothReadsHaveFinished() {
        val observed = CalibrationWorkspaceState(ecuNameResponse = "E39")
        assertTrue(observed.canExportIdentification)
        assertFalse(observed.copy(isReading = true).canExportIdentification)
        assertFalse(observed.copy(isGmlanReading = true).canExportIdentification)
    }

    @Test fun moduleInventoryExportSeparatesObservedRespondersFromTopology() {
        val ui = java.io.File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
            .substringAfter("fun ModulesScreen(").substringBefore("\n@Composable")
        assertTrue(ui.contains("R.string.modules_export_inventory"))
        assertTrue(ui.contains("enabled = !scanning && (modules.isNotEmpty() || respondingAddresses.isNotEmpty())"))
        val model = java.io.File("src/main/java/com/camarodiag/gen5/ui/ModulesViewModel.kt").readText()
            .substringAfter("fun exportModuleInventory(").substringBefore("fun exportFullObdScan(")
        assertTrue(model.contains("put(\"responders\", JSONArray"))
        assertTrue(model.contains("put(\"topology\", JSONArray"))
        assertTrue(model.contains("put(\"oemIdentityVerified\", false)"))
        assertTrue(model.contains("put(\"completeVehicleCoverageVerified\", false)"))
        assertTrue(model.contains("put(\"unattributedMode09EcuNames\","))
        assertTrue(model.contains("currentResponders() == responders"))
        assertTrue(model.contains("beforePublish = { check(current()) }"))
    }
}
