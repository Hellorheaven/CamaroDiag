package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/**
 * Regression for the seven user-provided 2026-12-13 Camaro 2012 LFX
 * one-setting-at-a-time HPT/BIN comparisons. Not an ECU-protocol test.
 * Execute only during the grouped v2.1.2 release campaign.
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
            E39FlexFuelCandidateInventory.ExperimentalEvidenceStatus.REPORTED_NOT_SOURCE_RECHECKED })
        assertTrue(pairs.none { it.diagnosticWriteIdentifierKnown || it.permitsEcuWrite })
        // User explicitly confirmed: "301" was a typo for ECM 201.
        assertEquals(1, pairs.count { it.editorNumber == 201 })
        assertFalse(pairs.any { it.editorNumber == 301 })
        assertEquals(15, E39FlexFuelCandidateInventory.fields.sumOf { it.length })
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
