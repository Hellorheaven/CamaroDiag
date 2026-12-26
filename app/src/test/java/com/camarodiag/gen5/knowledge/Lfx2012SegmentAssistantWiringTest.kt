package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class Lfx2012SegmentAssistantWiringTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt").readText()
    }
    private val evidence by lazy {
        File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetChatEvidence.kt").readText()
    }
    private val chat by lazy {
        File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt").readText()
    }

    @Test fun onlyDetachedAggregateIsHandedToLocalChat() {
        assertTrue(evidence.contains("data class SegmentComparison("))
        assertTrue(evidence.contains("fun segmentComparison("))
        assertTrue(evidence.contains("report.namedSegments.map{it.segment}==windows.map{it.name}"))
        assertTrue(evidence.contains("sourceIds:List<String> get()=emptyList()"))
        assertFalse(evidence.contains("fun flashSegment"))
        assertTrue(source.contains("onExplain(KnowledgeAssetChatEvidence.segmentComparison(segment))"))
        assertTrue(source.contains("sameContext && year.trim() == \"2012\" && engine.trim().equals(\"LFX\",true)"))
    }

    @Test fun chatDoesNotSendPrivateBinEvidenceToGenerativeModel() {
        assertTrue(chat.contains("is KnowledgeAssetChatEvidence.SegmentComparison->"))
        assertTrue(chat.contains("KnowledgeAssetChatEvidence.segmentComparison(report.report).report"))
        assertTrue(chat.contains("if(fileEvidence!=null)"))
        assertTrue(chat.contains("val useModel=modelAllowed&&modelEnabled&&modelStatus==AndroidKnowledgeModel.Availability.AVAILABLE&&fileEvidence==null"))
        assertFalse(chat.contains("AndroidKnowledgeModel.draft(report"))
    }
}
