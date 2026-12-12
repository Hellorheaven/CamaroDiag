package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class MileageRecoveryWiringTest {
    private val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
    private val model = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()

    @Test fun automaticAuditWaitsForIdleAndRestoresHistoryWithoutProprietaryScan() {
        val page = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        assertTrue(page.contains("remember(accountUid, connectionGeneration, vehicle)"))
        assertTrue(page.contains("!autoAuditRequested && mileageReport == null && readAvailable && !auditBlocked"))
        assertTrue(page.contains("viewModel.restoreMileageExploration()"))
        assertTrue(page.contains("viewModel.runMileageAudit()"))
        assertFalse(page.contains("viewModel.probeMileageRoute("))
        assertTrue(page.contains("onStopAudit = viewModel::stopMileageAudit"))
        assertTrue(page.contains("val auditBlocked = diagnosticAdmissionBlocked ||"))
        assertTrue(page.contains("diagnosticAdmissionRevision, licenseLevel"))
    }

    @Test fun auditCancellationRestoresOnlyCurrentScopedPreviousReport() {
        val audit = model.substringAfter("fun runMileageAudit()").substringBefore("fun canRunFirebaseTests(")
        assertTrue(audit.contains("val previousReport = _mileageReport.value"))
        assertTrue(audit.contains("if (current()) _mileageReport.value = previousReport"))
        assertTrue(audit.contains("withScopedObdCommandSession(::guard)"))
        assertTrue(audit.contains("detachedCanMonitorJob?.isCompleted == false"))
        assertTrue(model.contains("if (_mileageAuditBusy.value) mileageAuditJob?.cancel()"))
        val screen = ui.substringAfter("fun MileageScreen(").substringBefore("\n@Composable")
        assertTrue(screen.contains("OutlinedButton(onClick = onStopAudit"))
        assertTrue(screen.contains("java.util.Date(rep.timestamp)"))
        assertTrue(screen.contains("!externalBusy"))
    }
    @Test fun crossScreenStopIsExplicitAndBoundToTheCurrentConsole() {
        assertTrue(ui.contains("viewModel.stopConsoleFromOtherScreen(expectedGeneration)"))
        val stop = model.substringAfter("fun stopConsoleFromOtherScreen(")
            .substringBefore("fun stopCanMonitor(")
        assertTrue(stop.contains("state.consoleContextGeneration!=expectedGeneration"))
        assertTrue(stop.contains("if(state.isDoIpActive) cancelDirectDoIp()"))
        assertTrue(stop.contains("state.capturePhase!=CanCapturePhase.RESTORING"))
        assertTrue(stop.contains("stopCanMonitor()"))
        val screen = ui.substringAfter("fun MileageScreen(").substringBefore("\n@Composable")
        assertTrue(screen.contains("R.string.can_stop_blocking_capture"))
        for(locale in listOf("values", "values-fr")) {
            assertTrue(File("src/main/res/$locale/strings.xml").readText()
                .contains("name=\"can_stop_blocking_capture\""))
        }
    }
}
