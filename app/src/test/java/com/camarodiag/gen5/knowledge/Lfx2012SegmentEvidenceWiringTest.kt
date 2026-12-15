package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source contract: private BINs remain in the existing local-only two-file flow. */
class Lfx2012SegmentEvidenceWiringTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt").readText()
    }

    @Test fun comparisonRemainsOfflineInsideTheAlreadyGuardedFilePicker() {
        val picker = source.substringAfter("val residualPicker=")
            .substringBefore("val validYear=")
        assertTrue(picker.contains("ActivityResultContracts.OpenMultipleDocuments"))
        assertTrue(picker.contains("uris.size==2"))
        assertTrue(picker.contains("withContext(Dispatchers.IO)"))
        assertTrue(picker.contains("CalibrationVinResidualComparer.compare(first,second,guard)"))
        assertTrue(picker.contains("Lfx2012SegmentEvidence.compare(first,second,guard)"))
        assertTrue(picker.contains("finally{second.fill(0)}"))
        assertTrue(picker.contains("finally{first.fill(0)}"))
        assertTrue(picker.contains("segmentReport=compared.second"))
        assertFalse(picker.contains("KnowledgeSyncClient"))
        assertFalse(picker.contains("upload("))
        assertFalse(picker.contains("sendRawCanFrame"))
    }

    @Test fun segmentDisplayIsCandidateOnlyAndResultsAreClearedOnContextChange() {
        assertTrue(source.contains("segmentReport by remember"))
        assertTrue(source.contains("residualReport=null;segmentReport=null"))
        val display = source.substringAfter("segmentReport?.let { segment ->")
            .substringBefore("corroboration?.let{report->")
        assertTrue(display.contains("segment.namedSegments.forEach"))
        assertTrue(display.contains("segment.precalibrationDifferentBytes"))
        assertTrue(display.contains("segment.sourceVariantA"))
        assertTrue(display.contains("segment.sourceVariantB"))
        assertTrue(display.contains("No verdict on chronology, FlexFuel semantics"))
        assertFalse(display.contains("canWriteCalibration"))
        assertFalse(display.contains("FirmwareFlasher"))
    }
}
