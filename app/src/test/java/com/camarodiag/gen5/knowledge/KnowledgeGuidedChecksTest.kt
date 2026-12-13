package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeGuidedChecksTest {
    private val reference=KnowledgeReference(KnowledgeSource("fixture","Fixture","Fixture","https://example.invalid"),"p. 1")
    private val entry=KnowledgeEntry("fixture.dtc","dtc:P0010",emptyMap(),listOf("P0010"),
        KnowledgeText("FR","EN"),KnowledgeText("Limite","Limit"),listOf(reference),
        documentedChecks=KnowledgeDocumentedChecks(listOf("Contrôle 1","Contrôle 2"),listOf("Check 1","Check 2")))
    @Test fun orderedOriginalStepsHaveSourceAndUnconfirmedScope(){
        val hit=KnowledgeHit(entry,KnowledgeApplicability.UNKNOWN,1)
        val rows=KnowledgeGuidedChecks.steps(listOf(hit,hit),true)
        assertEquals(listOf("Contrôle 1","Contrôle 2"),rows.map{it.text})
        assertEquals(listOf(0,1),rows.map{it.ordinal})
        assertTrue(rows.all{it.recordId==entry.id&&it.references==listOf(reference)&&it.scope==KnowledgeApplicability.UNKNOWN})
        assertEquals(listOf("Check 1","Check 2"),KnowledgeGuidedChecks.steps(listOf(hit),false).map{it.text})
    }
    @Test fun doesNotPromoteAnalogiesConflictsOrUnsourcedSteps(){
        val hits=listOf(KnowledgeHit(entry,KnowledgeApplicability.ANALOGY,1),
            KnowledgeHit(entry,KnowledgeApplicability.CONFLICT,1),
            KnowledgeHit(entry.copy(references=emptyList()),KnowledgeApplicability.UNKNOWN,1))
        assertTrue(KnowledgeGuidedChecks.steps(hits,true).isEmpty())
    }
    @Test fun documentedChecksAreBounded(){
        assertThrows(IllegalArgumentException::class.java){KnowledgeDocumentedChecks(listOf(" "),emptyList())}
        assertThrows(IllegalArgumentException::class.java){KnowledgeDocumentedChecks(List(65){"Check"},emptyList())}
        assertThrows(IllegalArgumentException::class.java){KnowledgeDocumentedChecks(emptyList(),listOf("x".repeat(513)))}
    }
}
