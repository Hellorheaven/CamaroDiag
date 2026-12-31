package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class KnowledgeVinLocalWiringTest {
    @Test fun twoFileResidualComparisonUsesLocalPickerAndWipesBothBinaryArrays() {
        val panel = File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt").readText()
        assertTrue(panel.contains("ActivityResultContracts.OpenMultipleDocuments()"))
        assertTrue(panel.contains("uris.size==2"))
        assertTrue(panel.contains("CalibrationVinResidualComparer.compare(first,second,guard)"))
        assertTrue(panel.contains("finally{second.fill(0)}"))
        assertTrue(panel.contains("finally{first.fill(0)}"))
        assertTrue(panel.contains("r.remainingDifferentBytes"))
        assertTrue(panel.contains("residualRejected=true"))
        assertFalse(panel.contains("onExplain(residualReport"))
        assertFalse(panel.contains("KnowledgeSyncClient.uploadVinResidual"))
    }

    @Test fun localVinInspectionIsNotPublishedToKnowledgeOrForwardedToChat() {
        val panel = File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt").readText()
        assertTrue(panel.contains("CalibrationVinCandidateScanner.inspect(observed,guard)"))
        assertTrue(panel.contains("localVinCandidates=r.localVinCandidates"))
        assertTrue(panel.contains("showLocalVin=false"))
        assertTrue(panel.contains("if(showLocalVin)"))
        assertTrue(panel.contains("candidate.sourceFileOffset"))
        assertTrue(panel.contains("candidate.vin"))
        // The chat receives only the anonymous structure statistics.
        assertTrue(panel.contains("KnowledgeAssetChatEvidence.Structure(report)"))
        assertFalse(panel.contains("KnowledgeAssetChatEvidence.Structure(local"))
        assertFalse(panel.contains("onExplain(localVinCandidates"))
        assertFalse(panel.contains("put(\"vinCandidates\""))
        assertFalse(panel.contains("KnowledgeSyncClient.uploadVin"))
    }
}
