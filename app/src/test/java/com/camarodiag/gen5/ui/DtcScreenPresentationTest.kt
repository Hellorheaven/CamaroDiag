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
        assertFalse(cards.contains("localizedDtcDescription(dtc)"))
        assertFalse(cards.contains("R.string.dtc_vehicle_identity_required"))
        assertTrue(ui.indexOf("items(dtcs)") < ui.indexOf("KnowledgePanel("))
        assertTrue(ui.indexOf("items(dtcs)") < ui.indexOf("CamaroDtcCatalog.coverageNotice"))
        assertTrue(ui.contains("Text(localizedDtcDescription(selected))"))
    }
}
