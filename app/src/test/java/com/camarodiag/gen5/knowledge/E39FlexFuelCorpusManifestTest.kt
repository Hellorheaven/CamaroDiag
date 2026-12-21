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
        assertEquals("NOT_COMPUTED", corpus.CHECKSUM_VALIDATION)
        assertTrue(corpus.bins.all { it.sourceLabel.contains("[VIN]") })
        assertTrue(corpus.bins.none { Regex("[A-HJ-NPR-Z0-9]{17}").containsMatchIn(it.sourceLabel) })
        assertEquals(
            "91a6871de0a0dc926eeaadb7b55858c7e8101a6297f01dc8e7ea4ee5b0840e0f",
            corpus.bins.single { it.id == "201-enable" }.sha256
        )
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
        assertTrue(corpus.rawHpts.all { it.sourceLabel.contains("[VIN]") })
        assertTrue(corpus.rawHpts.none { Regex("[A-HJ-NPR-Z0-9]{17}").containsMatchIn(it.sourceLabel) })
        assertEquals("c462a8d17b9486b8e35b5bac9733b2489cf09065e9dd979655a8d02b52b6c3b4",
            corpus.rawHpts.single { it.binSampleId == "3148-transition-2l" }.sha256)
        assertEquals("43e7335d3f1208e937506bb69b17d48f00bdafcf275486804e08801e29799198",
            corpus.rawHpts.single { it.binSampleId == "330-diagnostic" }.sha256)
    }

    @Test fun t43LabelRemainsUnclassifiedWithoutRawContent() {
        val pair = E39FlexFuelCorpusManifest.t43Pair
        assertEquals(2_097_152L, pair.binBytes)
        assertEquals(1_922_968L, pair.hptBytes)
        assertTrue(pair.classification.startsWith("UNCLASSIFIED"))
        assertTrue(pair.classification.contains("not sufficient evidence"))
    }
}
