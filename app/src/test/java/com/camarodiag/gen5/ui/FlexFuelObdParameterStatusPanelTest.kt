package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source guards, not executed before the grouped v2.1.2 release campaign. */
class FlexFuelObdParameterStatusPanelTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt").readText()
    }

    @Test fun physicalIdentityDoesNotGrantUnqualifiedEcuWrite() {
        assertTrue(source.contains("FlexFuelObdParameterPlan.assess("))
        assertTrue(source.contains("FlexFuelObdParameterPlan.missingRequirements(evidence)"))
        assertTrue(source.contains("missingRequirements.forEach"))
        assertTrue(source.contains("FlexFuelObdParameterPlan.missingIdentityFields(evidence)"))
        assertTrue(source.contains("missingIdentityFields.forEach"))
        assertTrue(source.contains("filterNot { it == FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY"))
        listOf("flexfuel_obd_identity_fields_missing", "flexfuel_obd_identity_field_family",
            "flexfuel_obd_identity_field_osid", "flexfuel_obd_identity_field_vin",
            "flexfuel_obd_identity_field_hardware", "flexfuel_obd_identity_field_calibration",
            "flexfuel_obd_identity_field_cvn").forEach { key ->
            assertTrue(source.contains("R.string.$key"))
        }
        assertTrue(source.contains("state.ecuIdentityFromSimulation"))
        assertTrue(source.contains("!state.ecuIdentityFromSimulation"))
        assertTrue(source.contains("state.ecuVinResponse == vin"))
        assertTrue(source.contains("state.vinComparison?.matches == true"))
        assertTrue(source.contains("?.takeIf { it.vin == vin }"))
        assertTrue(source.contains("?.takeIf { it == \"E39\" || it == \"E39A\" }"))
        assertTrue(source.contains("state.gmlanIdentity"))
        assertTrue(source.contains("hardwarePartNumber = null"))
        assertTrue(source.contains("calibrationId = null"))
        assertTrue(source.contains("calibrationVerificationNumber = null"))
        assertTrue(source.contains("never borrow Mode 09 or another screen's values"))
        assertTrue(source.contains("service = FlexFuelObdParameterPlan.ServiceFamily.UNKNOWN"))
        assertFalse(source.contains("ServiceFamily.DOCUMENTED_CALIBRATION_AREA_OBD"))
        assertTrue(source.contains("FlexFuelObdParameterTransaction.qualifiedEditorNumbers.size"))
        assertTrue(source.contains("!state.gmlanIdentityFailed"))
        assertTrue(source.contains("current != null && current.responder == it.responseCanId"))
        assertTrue(source.contains("it.vin == vin"))
        assertTrue(source.contains("MISSING_CALIBRATION_PROGRAMMING_PROFILE"))
        assertFalse(source.contains("writeDataByIdentifier("))
        assertFalse(source.contains("FlexFuelObdParameterTransaction.execute("))
        assertFalse(source.contains("requestDownload("))
        assertFalse(source.contains("FlexFuelOfflineBytePatch.prepare("))
    }

    @Test fun productionParameterCountDoesNotInventAQualificationDenominator() {
        val diagnostic = File("../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterTransaction.kt")
        val transaction = if (diagnostic.exists()) diagnostic.readText() else
            File("../../../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterTransaction.kt").readText()
        assertTrue(transaction.contains("val qualifiedEditorNumbers: Set<Int> = emptySet()"))
        assertTrue(source.contains("FlexFuelObdParameterTransaction.qualifiedEditorNumbers.size),"))
        assertFalse(source.contains("qualifiedEditorNumbers.size, 7"))
        val english = File("src/main/res/values/flexfuel_evidence_strings.xml").readText()
        val french = File("src/main/res/values-fr/flexfuel_evidence_strings.xml").readText()
        val key = "flexfuel_targeted_transaction_status"
        val enLine = english.lineSequence().first { it.contains("name=\"$key\"") }
        val frLine = french.lineSequence().first { it.contains("name=\"$key\"") }
        assertTrue(enLine.contains("%1\$d"))
        assertTrue(frLine.contains("%1\$d"))
        assertFalse(enLine.contains("%2\$d"))
        assertFalse(frLine.contains("%2\$d"))
    }

    @Test fun historyIsAvailableWithoutCorpusAndNotDuplicatedInKnowledgeUi() {
        val identity = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        val knowledge = File("src/main/java/com/camarodiag/gen5/knowledge/FlexFuelKnowledgePanel.kt").readText()
        val candidatePanel = File("src/main/java/com/camarodiag/gen5/knowledge/E39FlexFuelCandidateInventoryPanel.kt").readText()
        assertTrue(identity.contains("E39FlexFuelCandidateInventoryPanel("))
        assertTrue(candidatePanel.contains("experimentalHptBinPairs"))
        assertFalse(knowledge.contains("E39FlexFuelCandidateInventoryPanel("))
        assertFalse(candidatePanel.contains("writeDataByIdentifier("))
    }

    @Test fun panelIsReachableAndBothLanguagesArePresent() {
        val identity = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(identity.contains("FlexFuelObdParameterStatusPanel(state, selectedVin)"))
        val english = File("src/main/res/values/strings.xml").readText()
        val french = File("src/main/res/values-fr/strings.xml").readText()
        listOf("flexfuel_obd_parameters_title", "flexfuel_obd_parameters_route",
            "flexfuel_obd_parameters_identity", "flexfuel_obd_parameters_service",
            "flexfuel_obd_parameters_calibration_programming_profile",
            "flexfuel_obd_parameters_readback", "flexfuel_obd_parameters_backup",
            "flexfuel_obd_parameters_first_write_safety", "flexfuel_obd_parameters_review",
            "flexfuel_obd_parameters_disabled", "flexfuel_obd_parameters_observed_identity",
            "flexfuel_obd_vin_match_verified", "flexfuel_obd_vin_match_unverified").forEach { key ->
            assertTrue(english.contains("name=\"$key\""))
            assertTrue(french.contains("name=\"$key\""))
        }
    }

    @Test fun observedIdentitySummaryIsLocalizedAndUsesOnlyCorroboratedOsEvidence() {
        val english = File("src/main/res/values/strings.xml").readText()
        val french = File("src/main/res/values-fr/strings.xml").readText()
        val identityEn = english.lineSequence().first { it.contains("name=\"flexfuel_obd_parameters_observed_identity\"") }
        val identityFr = french.lineSequence().first { it.contains("name=\"flexfuel_obd_parameters_observed_identity\"") }
        assertTrue(identityEn.contains("family candidate"))
        assertTrue(identityEn.contains("corroborated OS ID"))
        assertTrue(identityFr.contains("famille ECU candidate"))
        assertTrue(identityFr.contains("OS ID corroboré"))
        listOf(
            "flexfuel_obd_parameters_observed_identity",
            "flexfuel_obd_vin_match_verified",
            "flexfuel_obd_vin_match_unverified"
        ).forEach { key ->
            assertTrue("Missing EN resource $key", english.contains("name=\"$key\""))
            assertTrue("Missing FR resource $key", french.contains("name=\"$key\""))
            assertTrue("Missing panel binding $key", source.contains("R.string.$key"))
        }
        assertTrue(source.contains("observedFamily ?: \"—\""))
        assertTrue(source.contains("osId?.toString() ?: \"—\""))
        assertTrue(source.contains("physicallyCorroborated && !state.gmlanIdentityFailed"))
        assertTrue(source.contains("current != null && current.responder == it.responseCanId"))
        assertTrue(source.contains("it == \"E39\" || it == \"E39A\""))
        val evidenceEn = File("src/main/res/values/flexfuel_evidence_strings.xml").readText()
        val evidenceFr = File("src/main/res/values-fr/flexfuel_evidence_strings.xml").readText()
        listOf("flexfuel_obd_identity_fields_missing", "flexfuel_obd_identity_field_family",
            "flexfuel_obd_identity_field_osid", "flexfuel_obd_identity_field_vin",
            "flexfuel_obd_identity_field_hardware", "flexfuel_obd_identity_field_calibration",
            "flexfuel_obd_identity_field_cvn").forEach { key ->
            assertTrue("Missing EN evidence resource $key", evidenceEn.contains("name=\"$key\""))
            assertTrue("Missing FR evidence resource $key", evidenceFr.contains("name=\"$key\""))
        }
    }



    @Test fun flexFuelIdentityPanelCoversSupportedLfxYearsWithoutLeaking2012BinOrVatScope() {
        val screen = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        val identityPanel = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        val identityFr = File("src/main/res/values-fr/flexfuel_identity_audit_strings.xml").readText()
        val identityEn = File("src/main/res/values/flexfuel_identity_audit_strings.xml").readText()
        assertTrue(screen.contains("vehicle.engine.rpo == \"LFX\" && vehicle.modelYear in FlexFuelObdParameterPlan.supportedModelYears"))
        assertTrue(screen.contains("if (vehicle.modelYear == 2012)"))
        assertTrue(screen.contains("showGmlanReadAction = vehicle.modelYear != 2012 || !state.isJ2534BridgeConnected"))
        assertTrue(source.contains("if (modelYear == 2012)"))
        assertTrue(identityPanel.contains("if (modelYear == 2012 && onReadVatCandidates != null)"))
        assertTrue(identityPanel.contains("flexfuel_identity_vat_2012_scope_notice"))
        assertTrue(identityFr.contains("name=\"flexfuel_identity_vat_2012_scope_notice\""))
        assertTrue(identityEn.contains("name=\"flexfuel_identity_vat_2012_scope_notice\""))
    }
}
