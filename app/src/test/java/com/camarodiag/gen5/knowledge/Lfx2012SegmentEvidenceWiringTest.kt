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
        assertTrue(picker.contains("segmentReport=pair.second"))
        assertFalse(picker.contains("KnowledgeSyncClient"))
        assertFalse(picker.contains("upload("))
        assertFalse(picker.contains("sendRawCanFrame"))
    }

    @Test fun mixedSize2012CorpusPathKeepsVinComparisonSeparateAndNeverRebuildsMissingBytes() {
        val picker = source.substringAfter("val residualPicker=")
            .substringBefore("val validYear=")
        assertTrue(picker.contains("if (first.size != second.size)"))
        assertTrue(picker.contains("Lfx2012SegmentEvidence.compareCrossLength(first,second,guard)"))
        assertTrue(picker.contains("Triple(vin,segments,cross) to crossVin"))
        assertTrue(picker.contains("if(pair.first==null && pair.third==null)"))
        assertTrue(picker.contains("crossSegmentReport=pair.third"))
        assertTrue(picker.contains("crossVinReport=crossVin"))
        assertTrue(picker.contains("CalibrationVinResidualComparer.compareCrossLength2012(first,second,guard)"))
        assertTrue(picker.contains("finally{first.fill(0)}"))
        assertTrue(picker.contains("finally{second.fill(0)}"))
        val ui = source.substringAfter("crossSegmentReport?.let { cross ->")
            .substringBefore("segmentReport?.let { segment ->")
        assertTrue(ui.contains("cross.comparedLogicalBytes"))
        assertTrue(ui.contains("residual.remainingDifferentBytes"))
        assertTrue(ui.contains("residual.candidateVinDifferentBytes"))
        assertTrue(ui.contains("cross.referenceMissingPrefixBytes"))
        assertTrue(ui.contains("cross.candidateMissingPrefixBytes"))
        assertTrue(ui.contains("The missing 160 bytes are neither compared nor reconstructed"))
        assertTrue(ui.contains("onExplain(KnowledgeAssetChatEvidence.crossLengthSegmentComparison(cross))"))
        assertFalse(ui.contains("AndroidKnowledgeModel."))
    }

    @Test fun crossLengthEvidenceUsesDocumentaryAssistantAndNoGenerativeModel() {
        val evidence = File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetChatEvidence.kt").readText()
        val panel = File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt").readText()
        assertTrue(evidence.contains("data class CrossLengthSegmentComparison("))
        assertTrue(evidence.contains("fun crossLengthSegmentComparison("))
        assertTrue(evidence.contains("require(report.referenceSize in sizes && report.candidateSize in sizes"))
        assertTrue(evidence.contains("require(report.commonLogicalStart==160"))
        assertTrue(evidence.contains("override val sourceIds:List<String> get()=emptyList()"))
        assertTrue(panel.contains("is KnowledgeAssetChatEvidence.CrossLengthSegmentComparison->"))
        assertTrue(panel.contains("without source bytes or generative model"))
        assertTrue(panel.contains("fileEvidence==null"))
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
