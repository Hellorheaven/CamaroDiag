package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcScreenPresentationTest {
    @Test fun codesComeBeforeOptionalInformation() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
            .substringAfter("internal fun DtcScreen(")
            .substringBefore("if (confirmClear)")
        val cards = ui.substringAfter("items(dtcs) { dtc ->")
            .substringBefore("Text(stringResource(R.string.dtc_display_information))")
        assertTrue(cards.contains("Text(dtc.code,"))
        assertTrue(cards.contains("localizedDtcStatus(dtc)"))
        assertTrue(cards.contains("localizedDtcDescription(dtc)"))
        assertFalse(cards.contains("R.string.dtc_vehicle_identity_required"))
        assertTrue(ui.indexOf("items(dtcs)") < ui.indexOf("KnowledgePanel("))
        assertTrue(ui.indexOf("items(dtcs)") < ui.indexOf("CamaroDtcCatalog.coverageNotice"))
        assertTrue(ui.contains("localizedDtcDescription(selected)"))
    }

    @Test fun verifiedGuidancePrecedesOptionalAssistant() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
            .substringAfter("selectedDtc?.let")
            .substringBefore("LazyColumn(")
        assertTrue(ui.contains("explanation.meaningFr"))
        assertTrue(ui.contains("explanation.checksFr"))
        assertTrue(ui.indexOf("explanation.meaningFr") < ui.indexOf("KnowledgeDtcAssistant("))
        assertTrue(ui.indexOf("explanation.checksFr") < ui.indexOf("KnowledgeDtcAssistant("))
    }

    @Test fun scopedMonitorExplainsCodesWithoutServiceExplanation() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
            .substringAfter("selectedDtc?.let")
            .substringBefore("val configurationNotice")
        val monitor = ui.substringAfter("else if (gmMonitor != null)")
        assertTrue(monitor.contains("gmMonitor.componentFr"))
        assertTrue(monitor.contains("gmMonitor.strategyFr"))
        assertTrue(monitor.contains("gmMonitor.malfunctionCriteriaFr"))
        assertTrue(ui.indexOf("else if (gmMonitor != null)") <
            ui.indexOf("localizedDtcDescription(selected)"))
    }
    @Test fun detailsRequireConfirmedLicenseAndCardsKeepShortDescriptions() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val screen = ui.substringAfter("internal fun DtcScreen(")
        assertTrue(screen.contains("if (detailsAllowed) selectedDtc?.let"))
        assertTrue(screen.contains("if (detailsAllowed) Modifier.clickable"))
        val cards = screen.substringAfter("items(dtcs) { dtc ->")
        assertTrue(cards.contains("localizedDtcDescription(dtc) ?: stringResource(R.string.dtc_short_unavailable)"))
        assertTrue(ui.contains("DtcDetailAccessPolicy.permits("))
    }
}
