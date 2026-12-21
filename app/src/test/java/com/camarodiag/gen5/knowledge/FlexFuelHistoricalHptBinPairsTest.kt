package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/**
 * Regression for seven user-reported 2026-12-13 Camaro 2012 LFX editor/BIN
 * field associations. It does not assert that all seven raw HPT artifacts are
 * present or parsed; the content-addressed archive verifies raw HPT bytes only
 * for editor samples 330 and 3148. Not an ECU-protocol test.
 */
class FlexFuelHistoricalHptBinPairsTest {
    @Test fun allSevenEditorNumbersMapToPreviouslyReportedDistinctFileFields() {
        val pairs = E39FlexFuelCandidateInventory.experimentalHptBinPairs
        val fields = E39FlexFuelCandidateInventory.fields.associateBy { it.key }
        assertEquals(7, pairs.size)
        assertEquals(setOf(201, 20220, 330, 3145, 3146, 3147, 3148),
            pairs.map { it.editorNumber }.toSet())
        assertEquals(fields.keys, pairs.map { it.candidateKey }.toSet())
        assertEquals(
            mapOf(201 to 0x48328, 20220 to 0x48329, 330 to 0x29B3E,
                3145 to 0x4831E, 3146 to 0x4831C, 3147 to 0x48310, 3148 to 0x48314),
            pairs.associate { it.editorNumber to fields.getValue(it.candidateKey).fileStart }
        )
    }

    @Test fun uncertainProvenanceNeverAuthorizesEcuWrite() {
        val pairs = E39FlexFuelCandidateInventory.experimentalHptBinPairs
        assertTrue(pairs.all { it.status ==
            E39FlexFuelCandidateInventory.ExperimentalEvidenceStatus.SOURCE_BIN_RECHECKED })
        assertTrue(pairs.none { it.diagnosticWriteIdentifierKnown || it.permitsEcuWrite })
        // User explicitly confirmed: "301" was a typo for ECM 201.
        assertEquals(1, pairs.count { it.editorNumber == 201 })
        assertFalse(pairs.any { it.editorNumber == 301 })
        assertEquals(15, E39FlexFuelCandidateInventory.fields.sumOf { it.length })
    }

    @Test fun gmlanWriterDefinitionIsNotAQualifiedFlexFuelDid() {
        val gm = E39FlexFuelCandidateInventory.gmlanWriteEvidence
        assertEquals(0x3B, gm.service)
        assertEquals(0x7B, gm.positiveReply)
        assertEquals(1, gm.diagnosticIdentifierBytes)
        assertTrue(gm.requiresEcuCtsDefinition)
        assertNull(gm.verifiedFlexFuelDid)
        assertFalse(gm.physicalServiceSupportVerified)
        assertFalse(gm.permitsEcuWrite)
        // Seven HPT editor IDs and file offsets are not GMLAN DIDs.
        assertTrue(E39FlexFuelCandidateInventory.experimentalHptBinPairs
            .all { !it.diagnosticWriteIdentifierKnown })
    }

    @Test fun calibrationOnlyObdMethodIsDocumentaryAndAffectsTwoFileRegions() {
        val scope = E39FlexFuelCandidateInventory.writeMethodEvidence(2012, "LFX", 12648907L)
            ?: throw AssertionError("2012 LFX evidence should exist")
        assertTrue(scope.documentedExternalObdCalibrationAreaMethod)
        assertEquals(true, scope.targetOsMatchesReference)
        assertEquals(
            setOf(201, 20220, 3145, 3146, 3147, 3148),
            scope.candidateEditorIdsByRegion.getValue(
                E39FlexFuelCandidateInventory.CalibrationFileRegion.ENGINE
            )
        )
        assertEquals(
            setOf(330),
            scope.candidateEditorIdsByRegion.getValue(
                E39FlexFuelCandidateInventory.CalibrationFileRegion.ENGINE_DIAGNOSTICS
            )
        )
        assertFalse(scope.singleParameterObdWriteVerified)
        assertFalse(scope.targetOsProgrammingTransportVerified)
        assertFalse(scope.checksumAndRecoveryVerified)
        assertFalse(scope.physicalEcuWriteEnabled)
        assertFalse(scope.isExecutableObdWritePlan)
    }

    @Test fun unrecognizedOperatingSystemCannotBeSilentlyQualifiedForObdProgramming() {
        val wrongOs = E39FlexFuelCandidateInventory.writeMethodEvidence(2012, "LFX", 12655008L)
            ?: throw AssertionError("Research may show a mismatch but not grant authorization")
        assertEquals(false, wrongOs.targetOsMatchesReference)
        assertFalse(wrongOs.isExecutableObdWritePlan)
        val missingOs = E39FlexFuelCandidateInventory.writeMethodEvidence(2012, "LFX", null)
            ?: throw AssertionError("Reference research is shown even before a physical OS read")
        assertNull(missingOs.targetOsMatchesReference)
        assertFalse(missingOs.isExecutableObdWritePlan)
        assertNull(E39FlexFuelCandidateInventory.writeMethodEvidence(2014, "LFX", null))
        assertNull(E39FlexFuelCandidateInventory.writeMethodEvidence(2012, "LS3", null))
    }

    @Test fun uiShowsHistoricalPairsButDoesNotOfferProgramming() {
        val ui = File("src/main/java/com/camarodiag/gen5/knowledge/E39FlexFuelCandidateInventoryPanel.kt").readText()
        assertTrue(ui.contains("experimentalHptBinPairs"))
        assertTrue(ui.contains("pair.editorNumber"))
        assertTrue(ui.contains("field.fileStart"))
        assertFalse(ui.contains("writeDataByIdentifier("))
        assertFalse(ui.contains("requestDownload("))
        assertFalse(ui.contains("onWriteEcu"))
    }
}
