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
        assertTrue(ui.contains("cross.experimentalWindowComparedBytes"))
        assertTrue(ui.contains("cross.experimentalWindowDifferentBytes"))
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
        assertTrue(evidence.contains("report.experimentalWindowComparedBytes==15"))
        assertTrue(evidence.contains("candidateCountsFitSegments(report.namedSegments, report.experimentalWindowDifferentBytes)"))
        assertTrue(panel.contains("checked.experimentalWindowComparedBytes"))
        assertTrue(panel.contains("checked.experimentalWindowDifferentBytes"))
        assertTrue(evidence.contains("override val sourceIds:List<String> get()=emptyList()"))
        assertTrue(panel.contains("is KnowledgeAssetChatEvidence.CrossLengthSegmentComparison->"))
        assertTrue(panel.contains("without source bytes or generative model"))
        assertTrue(panel.contains("fileEvidence==null"))
    }

    @Test fun detachedCrossLengthEvidenceRejectsInconsistentSourceCoordinates() {
        val windows = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.windows
        val valid = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.CrossLengthReport(
            referenceSize=3_145_728, candidateSize=3_145_568,
            referenceMissingPrefixBytes=0, candidateMissingPrefixBytes=160,
            commonLogicalStart=160, comparedLogicalBytes=3_145_568,
            referenceVariant="2012_CAL_A", candidateVariant="2012_CAL_A",
            precalibrationDifferentBytes=2,
            experimentalWindowComparedBytes=15,
            experimentalWindowDifferentBytes=0,
            namedSegments=windows.map { 
                com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Difference(it.name,0)
            }
        )
        val detached = KnowledgeAssetChatEvidence.crossLengthSegmentComparison(valid)
        assertTrue(detached.sourceIds.isEmpty())
        assertFalse(detached.report.rawFilesIdentical)
        assertFalse(detached.report.compatibleForProgramming)
        try {
            KnowledgeAssetChatEvidence.crossLengthSegmentComparison(
                valid.copy(commonLogicalStart=0))
            fail("Missing prefix was silently reconstructed")
        } catch (_:IllegalArgumentException) { }
        try {
            KnowledgeAssetChatEvidence.crossLengthSegmentComparison(
                valid.copy(experimentalWindowComparedBytes=0))
            fail("Missing experimental candidate byte coverage was silently accepted")
        } catch (_:IllegalArgumentException) { }
        try {
            KnowledgeAssetChatEvidence.crossLengthSegmentComparison(
                valid.copy(experimentalWindowDifferentBytes=16))
            fail("Impossible experimental candidate byte differences were accepted")
        } catch (_:IllegalArgumentException) { }
        try {
            KnowledgeAssetChatEvidence.crossLengthSegmentComparison(
                valid.copy(experimentalWindowDifferentBytes=1))
            fail("Candidate byte changed while Engine and EngineDiag stayed equal")
        } catch (_:IllegalArgumentException) { }
        try {
            KnowledgeAssetChatEvidence.crossLengthSegmentComparison(
                valid.copy(referenceSize=valid.candidateSize))
            fail("Equal lengths incorrectly accepted by cross-length evidence")
        } catch (_:IllegalArgumentException) { }
    }

    @Test fun sameSizeDocumentaryEvidenceRequiresAllFifteenExperimentalBytes() {
        val windows = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.windows
        val report = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Report(
            fileSize=3_145_568,sourcePrefixMissingBytes=160,
            sourceVariantA="2012_CAL_A",sourceVariantB="2012_CAL_A",
            namedSegments=windows.map {
                com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Difference(
                    it.name,if(it.name=="Engine")1 else 0)
            },
            precalibrationDifferentBytes=2,
            experimentalWindowComparedBytes=15,
            experimentalWindowDifferentBytes=1
        )
        val detached=KnowledgeAssetChatEvidence.segmentComparison(report)
        assertTrue(detached.sourceIds.isEmpty())
        val panel=File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt").readText()
        assertTrue(panel.contains("checked.experimentalWindowComparedBytes"))
        assertTrue(panel.contains("checked.experimentalWindowDifferentBytes"))
        try {
            KnowledgeAssetChatEvidence.segmentComparison(report.copy(experimentalWindowComparedBytes=0))
            fail("Incomplete experimental evidence accepted")
        } catch (_:IllegalArgumentException) {}
        try {
            KnowledgeAssetChatEvidence.segmentComparison(report.copy(experimentalWindowDifferentBytes=16))
            fail("Impossible experimental difference count accepted")
        } catch (_:IllegalArgumentException) {}
        try {
            KnowledgeAssetChatEvidence.segmentComparison(report.copy(
                namedSegments=report.namedSegments.map{it.copy(changedBytes=0)}
            ))
            fail("Candidate byte changes with identical Engine segments were accepted")
        } catch (_:IllegalArgumentException) {}
    }

    @Test fun distinctRecognizedVariantsRequireTheirObservedMarkerByteDifferences() {
        val windows = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.windows
        val minimum = mapOf("Speedo" to 4, "EngineDiag" to 5, "Engine" to 1)
        val rows = windows.map {
            com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Difference(it.name, minimum[it.name] ?: 0)
        }
        val equal = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Report(
            3_145_728, 0, "2012_CAL_A", "2012_CAL_B", rows, 0, 15, 0)
        val mixed = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.CrossLengthReport(
            3_145_728, 3_145_568, 0, 160, 160, 3_145_568,
            "2012_CAL_B", "2012_CAL_A", 0, rows, 15, 0)
        assertFalse(KnowledgeAssetChatEvidence.segmentComparison(equal).report.namedRegionsIdentical)
        assertFalse(KnowledgeAssetChatEvidence.crossLengthSegmentComparison(mixed).report.namedRegionsIdentical)
        for (segment in minimum.keys) {
            val impossible = rows.map {
                if (it.segment == segment) it.copy(changedBytes=it.changedBytes-1) else it
            }
            try {
                KnowledgeAssetChatEvidence.segmentComparison(equal.copy(namedSegments=impossible))
                fail("Impossible A/B marker differences accepted in same-size report")
            } catch (_: IllegalArgumentException) {}
            try {
                KnowledgeAssetChatEvidence.crossLengthSegmentComparison(mixed.copy(namedSegments=impossible))
                fail("Impossible B/A marker differences accepted in cross-length report")
            } catch (_: IllegalArgumentException) {}
        }
    }

    @Test fun segmentDisplayIsCandidateOnlyAndResultsAreClearedOnContextChange() {
        assertTrue(source.contains("segmentReport by remember"))
        assertTrue(source.contains("residualReport=null;segmentReport=null"))
        val display = source.substringAfter("segmentReport?.let { segment ->")
            .substringBefore("corroboration?.let{report->")
        assertTrue(display.contains("segment.namedSegments.forEach"))
        assertTrue(display.contains("segment.precalibrationDifferentBytes"))
        assertTrue(display.contains("segment.experimentalWindowComparedBytes"))
        assertTrue(display.contains("segment.experimentalWindowDifferentBytes"))
        assertTrue(display.contains("segment.sourceVariantA"))
        assertTrue(display.contains("segment.sourceVariantB"))
        assertTrue(display.contains("No verdict on chronology, FlexFuel semantics"))
        assertFalse(display.contains("canWriteCalibration"))
        assertFalse(display.contains("FirmwareFlasher"))
    }
}
