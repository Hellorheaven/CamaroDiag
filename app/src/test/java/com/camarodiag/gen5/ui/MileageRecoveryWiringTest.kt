package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class MileageRecoveryWiringTest {
    private val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
    private val model = viewModelSources()

    @Test fun automaticAuditWaitsForIdleAndRestoresHistoryWithoutProprietaryScan() {
        val page = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        assertTrue(page.contains("remember(accountUid, connectionGeneration, vehicle, simulationProfile)"))
        assertTrue(page.contains("!autoAuditRequested && mileageReport == null && !auditBlocked"))
        assertTrue(page.contains("viewModel.restoreMileageExploration()"))
        assertTrue(page.contains("viewModel.runMileageAudit()"))
        assertFalse(page.contains("viewModel.probeMileageRoute("))
        assertTrue(page.contains("onStopAudit = viewModel::stopMileageAudit"))
        assertTrue(page.contains("val auditBlocked = diagnosticAdmissionBlocked ||"))
        assertTrue(page.contains("diagnosticAdmissionRevision, licenseLevel"))
    }

    @Test fun unavailableStandardChannelStillPublishesAnAuditWithoutQueryingTheEcu() {
        val page = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        assertTrue(page.contains("!autoAuditRequested && mileageReport == null && !auditBlocked"))
        assertFalse(page.contains("mileageReport == null && readAvailable && !auditBlocked"))
        val audit = model.substringAfter("fun runMileageAudit(): Boolean")
        val unavailable = audit.substringAfter("val unavailable = MileageAuditEngine.unavailableStandardReading")
            .substringBefore("val observation = if")
        assertTrue(unavailable.contains("if (unavailable != null)"))
        assertTrue(unavailable.contains("readings += unavailable"))
        assertFalse(unavailable.contains("withScopedObdCommandSession"))
        assertFalse(unavailable.contains("readStandardOdometerObservation"))
    }

    @Test fun auditCancellationNeverRepublishesPreviousReportAsFresh() {
        val audit = model.substringAfter("fun runMileageAudit()").substringBefore("fun canRunFirebaseTests(")
        val cancelled = audit.substringAfter("catch (cancelled: CancellationException)").substringBefore("catch (error: Exception)")
        assertTrue(cancelled.contains("if(current())"))
        assertTrue(cancelled.contains("_mileageReport.value=null"))
        assertTrue(cancelled.contains("R.string.mileage_attempt_cancelled"))
        assertFalse(cancelled.contains("_lastVerifiedMileageReport.value="))
        assertFalse(audit.contains("previousReport"))
        assertTrue(audit.contains("withScopedObdCommandSession(::guard)"))
        assertTrue(audit.contains("detachedCanMonitorJob?.isCompleted == false"))
        assertTrue(model.contains("if (_mileageAuditBusy.value) mileageAuditJob?.cancel()"))
        val screen = ui.substringAfter("fun MileageScreen(").substringBefore("\n@Composable")
        assertTrue(screen.contains("OutlinedButton(onClick = onStopAudit"))
        assertTrue(screen.contains("java.util.Date(rep.timestamp)"))
        assertTrue(screen.contains("!externalBusy"))
    }
    @Test fun invalidatedConnectionClearsBothMileageReportsBeforeNextAutomaticRead() {
        val invalidation = model.substringAfter("private fun invalidateEnhancedUdsReads()")
            .substringBefore("internal fun launchEnhancedUdsRead(")
        assertTrue(invalidation.contains("mileageAuditGeneration++"))
        assertTrue(invalidation.contains("mileageAuditJob?.cancel()"))
        assertTrue(invalidation.contains("_mileageReport.value=null"))
        assertTrue(invalidation.contains("_lastVerifiedMileageReport.value=null"))
        val page = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        assertTrue(page.contains("remember(accountUid, connectionGeneration, vehicle, simulationProfile)"))
        assertTrue(page.contains("mileageReport == null"))
    }

    @Test fun busyOrUnavailableMileageAlwaysKeepsAdapterNavigationWithoutARead() {
        val mileage = ui.substringAfter("fun MileageScreen(").substringBefore("\n@Composable")
        val recovery = mileage.substringAfter("// Navigation is not a diagnostic command.")
            .substringBefore("val vehicleSelectionNeedsAttention")
        assertTrue(recovery.contains("(!standardReadAvailable || externalBusy) && onOpenAdapter != null"))
        assertTrue(recovery.contains("onClick = onOpenAdapter"))
        assertFalse(recovery.contains("onRefreshAudit()"))
        assertFalse(recovery.contains("onProbeRoute("))
        val automatic = ui.substringAfter("DiagTab.MILEAGE -> {").substringBefore("DiagTab.UPDATES ->")
        assertTrue(automatic.contains("!autoAuditRequested && mileageReport == null && !auditBlocked"))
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
