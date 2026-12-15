package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.VatStringTableReview
import org.junit.Assert.*
import org.junit.Test

class VatSourceChatEvidenceTest {
    private fun report()=VatStringTableReview.Report(2,3,100,
        VatStringTableReview.Topic.entries.associateWith {
            if(it==VatStringTableReview.Topic.ODOMETER) VatStringTableReview.Count(1,1)
            else VatStringTableReview.Count(0,0)
        })
    @Test fun detachesOnlyAggregateEvidence() {
        val original=report()
        val evidence=KnowledgeAssetChatEvidence.vatSource(original)
        assertTrue(evidence.sourceIds.isEmpty())
        assertEquals(original,evidence.report)
        assertFalse(evidence.report.permitsProgramming)
    }
    @Test fun rejectsImpossibleCounts() {
        val original=report()
        val invalid=listOf(original.copy(records=1), original.copy(tableBytes=1),
            original.copy(topics=emptyMap()),
            original.copy(topics=original.topics.mapValues{VatStringTableReview.Count(2,2)}))
        invalid.forEach {
            try { KnowledgeAssetChatEvidence.vatSource(it); fail("Invalid aggregate accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun graphCountsCannotInventSelectionLinksOrTooManyModuleRows() {
        val original=report()
        val g=com.camarodiag.gen5.data.obd.VatObjectGraphReview.Report(
            2,7,2,2,0,0,0,0,1,
            com.camarodiag.gen5.data.obd.VatObjectGraphReview.topicKeys.associateWith {
                com.camarodiag.gen5.data.obd.VatObjectGraphReview.ModuleCount(0,0)
            },0,0,0)
        assertEquals(g,KnowledgeAssetChatEvidence.vatSource(original.copy(graph=g)).report.graph)
        listOf(g.copy(lfxT43Links=1),g.copy(moduleRows=3),g.copy(typedArrayMismatches=3)).forEach {
            try { KnowledgeAssetChatEvidence.vatSource(original.copy(graph=it)); fail("Invalid graph accepted") }
            catch (_: IllegalArgumentException) {}
        }
    }
}
