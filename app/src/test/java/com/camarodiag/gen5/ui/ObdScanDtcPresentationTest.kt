package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdScanDtcPresentationTest {
    private val card = File("src/main/java/com/camarodiag/gen5/ui/ObdScanScreen.kt")
        .readText().substringAfter("private fun DtcResultCard(").substringBefore("// Structured standard CAN")

    @Test fun scanShowsLocalDescriptionAndKeepsDocumentationOptional() {
        assertTrue(card.contains("DtcCatalogRegistry.genericDescription(normalizedCode)"))
        val row = card.substringAfter("val statusColor")
        assertTrue(row.contains("val summary = generic?.let"))
        assertTrue(row.contains("if (isFrench) it.second else it.first"))
        assertTrue(row.contains("R.string.dtc_short_unavailable"))
        assertFalse(row.contains("specific.meaning"))
        assertFalse(row.contains("monitor.component"))
        val dialog = card.substringBefore("val statusColor")
        assertTrue(dialog.contains("specific.meaningFr"))
        assertTrue(dialog.contains("specific.checksFr"))
        assertTrue(dialog.contains("if (showDocumentation) dtcAssistant.invoke"))
        assertTrue(dialog.indexOf("specific.checksFr") < dialog.indexOf("dtcAssistant.invoke"))
        assertFalse(dialog.contains("showLegacy"))
    }

    @Test fun scanRequiresVerifiedIdentityForVehicleSpecificGuidance() {
        assertTrue(card.contains("val specific = if (detailsAllowed && vehicleEcuIdentityConfirmed)"))
        assertTrue(card.contains("val monitor = if (detailsAllowed && vehicleEcuIdentityConfirmed)"))
        assertTrue(card.contains("if (detailsAllowed && showHelp)"))
        assertTrue(card.contains("if (detailsAllowed) Modifier.clickable"))
        assertTrue(card.contains("R.string.dtc_vehicle_identity_required"))
        assertTrue(card.contains("R.string.obd_dtc_help_unavailable"))
    }
}
