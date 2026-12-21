package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class E39FlexFuelCorpusManifestTest {
    @Test fun archiveHasTenDistinctFullSizeE39ImagesAndNoUnexpectedDiffOffsets() {
        val corpus = E39FlexFuelCorpusManifest
        assertEquals(12648907L, corpus.OS_ID)
        assertEquals(0x300000, corpus.BIN_BYTES)
        assertEquals(10, corpus.bins.size)
        assertEquals(9, corpus.modifiedBins.size)
        assertEquals(10, corpus.distinctContentCount)
        assertTrue(corpus.bins.all { it.sha256.matches(Regex("[a-f0-9]{64}")) })
        assertTrue(corpus.allChangesWithinKnownFields)
        assertTrue(corpus.allAdditiveRegionSumsBalanced)
        assertTrue(corpus.modifiedBins.all { it.changedOffsets.size in 5..11 })
        assertEquals(0, corpus.bins.single { it.id == corpus.REFERENCE_ID }.changedOffsets.size)
    }

    @Test fun editorNumberHptEvidenceDistinguishesLibraryNamesFromRawVerifiedBytes() {
        val corpus = E39FlexFuelCorpusManifest
        assertEquals(7, corpus.editorHptInventory.size)
        assertEquals(2, corpus.rawHpts.size)
        assertEquals(setOf(330, 3148), corpus.rawHpts.map { raw ->
            corpus.editorHptInventory.single { entry ->
                entry.editorNumber == if (raw.binSampleId == "330-diagnostic") 330 else 3148
            }.editorNumber
        }.toSet())
        assertEquals(setOf(201, 20220), corpus.editorHptInventory
            .filter { it.evidence == E39FlexFuelCorpusManifest.HptEvidence.LIBRARY_FILENAME_ONLY }
            .map { it.editorNumber }.toSet())
        assertEquals(setOf(3145, 3146, 3147), corpus.editorHptInventory
            .filter { it.evidence == E39FlexFuelCorpusManifest.HptEvidence.NO_EXACT_EDITOR_LABEL_FOUND }
            .map { it.editorNumber }.toSet())
        assertTrue(corpus.rawHpts.all { it.sha256.matches(Regex("[a-f0-9]{64}")) })
    }

    @Test fun t43LabelRemainsUnclassifiedWithoutRawContent() {
        val pair = E39FlexFuelCorpusManifest.t43Pair
        assertEquals(2_097_152L, pair.binBytes)
        assertEquals(1_922_968L, pair.hptBytes)
        assertTrue(pair.classification.startsWith("UNCLASSIFIED"))
        assertTrue(pair.classification.contains("not sufficient evidence"))
    }
}
