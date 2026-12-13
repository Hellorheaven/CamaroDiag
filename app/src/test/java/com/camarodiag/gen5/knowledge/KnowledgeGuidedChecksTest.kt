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

    @Test fun retainsOnlyIdenticalStepsForUnchangedDiagnosticCodes(){
        val steps=KnowledgeGuidedChecks.steps(listOf(KnowledgeHit(entry,KnowledgeApplicability.UNKNOWN,1)),true)
        val before=mapOf(steps[0] to KnowledgeGuidedChecks.Status.REPORTED_ABNORMAL,
            steps[1] to KnowledgeGuidedChecks.Status.REPORTED_NORMAL)
        val codes=setOf("P0010")
        assertEquals(before,KnowledgeGuidedChecks.reconcile(before,codes,codes,steps.reversed()))
        assertEquals(mapOf(steps[0] to KnowledgeGuidedChecks.Status.REPORTED_ABNORMAL),
            KnowledgeGuidedChecks.reconcile(before,codes,codes,listOf(steps[0],steps[1].copy(text="Changed text"))))
        assertTrue(KnowledgeGuidedChecks.reconcile(before,codes,setOf("P0011"),steps).isEmpty())
        assertTrue(KnowledgeGuidedChecks.reconcile(before,emptySet(),emptySet(),steps).isEmpty())
        val counts=KnowledgeGuidedChecks.counts(steps,mapOf(steps[0] to KnowledgeGuidedChecks.Status.REPORTED_ABNORMAL))
        assertEquals(1,counts[KnowledgeGuidedChecks.Status.NOT_CHECKED])
        assertEquals(1,counts[KnowledgeGuidedChecks.Status.REPORTED_ABNORMAL])
    }

    @Test fun nextUncheckedResumesInDocumentOrderAndNeverCallsAReportedOutcomeVerified(){
        val steps=KnowledgeGuidedChecks.steps(listOf(KnowledgeHit(entry,KnowledgeApplicability.UNKNOWN,1)),true)
        val first=steps[0];val second=steps[1]
        assertEquals(0,KnowledgeGuidedChecks.nextUnchecked(steps,emptyMap()))
        assertEquals(1,KnowledgeGuidedChecks.nextUnchecked(steps,mapOf(first to KnowledgeGuidedChecks.Status.REPORTED_NORMAL)))
        assertEquals(0,KnowledgeGuidedChecks.nextUnchecked(steps,mapOf(second to KnowledgeGuidedChecks.Status.REPORTED_ABNORMAL),1))
        assertNull(KnowledgeGuidedChecks.nextUnchecked(steps,mapOf(first to KnowledgeGuidedChecks.Status.REPORTED_NORMAL,
            second to KnowledgeGuidedChecks.Status.NOT_APPLICABLE)))
        assertNull(KnowledgeGuidedChecks.nextUnchecked(emptyList(),emptyMap()))
    }
}
