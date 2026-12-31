package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeModelRankingTest {
    private val source=KnowledgeReference(KnowledgeSource("fixture","Fixture","Fixture","https://example.invalid"),"Fixture")
    private fun hit(index:Int,analogy:Boolean=false,safety:Boolean=false)=KnowledgeHit(
        KnowledgeEntry("fixture."+index,"dtc:P0300",emptyMap(),emptyList(),
            KnowledgeText("Texte privé fictif","Private fixture text"),KnowledgeText("Fixture","Fixture"),
            listOf(source),safetyCritical=safety),
        if(analogy)KnowledgeApplicability.ANALOGY else KnowledgeApplicability.UNKNOWN,index,conditionMet=false)
    private fun answer(hits:List<KnowledgeHit>)=KnowledgeChat.Result(KnowledgeChat.Intent.DIAGNOSE,hits,
        queryCodes=setOf("P0300"),checks=listOf(KnowledgeDialogue.Check.SCOPE,KnowledgeDialogue.Check.SOURCES))
    @Test fun packetContainsNoSourceTextOrRecordIdentifiers(){
        val p=KnowledgeModelRanking.prepare(answer(listOf(hit(1),hit(2,true))))!!
        val prompt=p.prompt()
        for(privateText in listOf("fixture.1","Private fixture text","https://","P0300","Texte privé"))assertFalse(prompt.contains(privateText))
        assertTrue(prompt.contains("scope_unconfirmed"));assertTrue(prompt.contains("analogy"))
        assertTrue(prompt.contains("conditionMet"));assertEquals(2,p.candidates.size)
    }
    @Test fun strengthAndAllEvidenceArePreserved(){
        val a=answer((1..14).map{hit(it,it>=12)})
        val p=KnowledgeModelRanking.prepare(a)!!
        assertEquals(12,p.candidates.size)
        val tokens=p.candidates.reversed().joinToString(","){ "\""+it.token+"\"" }
        val s=KnowledgeModelRanking.validate("""{"selected":[$tokens],"checks":["consult_documented_sources"]}""",p)
        val ranked=KnowledgeModelRanking.apply(a,s)
        assertEquals(a.hits.toSet(),ranked.hits.toSet())
        assertEquals(a.checks,ranked.checks)
        assertEquals(a.hits.size,ranked.hits.size)
        assertEquals(KnowledgeApplicability.UNKNOWN,ranked.hits.first().applicability)
        assertEquals(KnowledgeApplicability.ANALOGY,ranked.hits.last().applicability)
        assertFalse(s.executionAuthorized);assertFalse(s.publicationAuthorized)
    }
    @Test fun invalidModelOutputsFailClosed(){
        val p=KnowledgeModelRanking.prepare(answer(listOf(hit(1),hit(2))))!!
        for(raw in listOf(
            """{"selected":["E1","E1"],"checks":["consult_documented_sources"]}""",
            """{"selected":["E1","E9"],"checks":["consult_documented_sources"]}""",
            """{"selected":["E1"],"checks":["consult_documented_sources"]}""",
            """{"selected":["E1","E2"],"checks":["write"]}""",
            """{"selected":["E1","E2"],"checks":["read_freeze_frame"]}""",
            """{"selected":["E1","E2"],"checks":["consult_documented_sources"],"executionAuthorized":true}""",
            """{"selected":["E1","E2"],"checks":[]}""",
            """{"selected":["E1","E2"],"checks":["consult_documented_sources"]} garbage"""
        ))assertTrue(raw,runCatching{KnowledgeModelRanking.validate(raw,p)}.isFailure)
    }
    @Test fun safetyCriticalPhysicalAndNonDiagnosticResultsAreNotAdmitted(){
        val a=answer(listOf(hit(1)))
        assertNull(KnowledgeModelRanking.prepare(answer(listOf(hit(1),hit(2,safety=true)))))
        assertNull(KnowledgeModelRanking.prepare(a.copy(hits=listOf(hit(1).copy(conditionMet=true)))))
        assertNull(KnowledgeModelRanking.prepare(a.copy(hits=listOf(hit(1).copy(matchedDtcs=setOf("P0300"))))))
        assertNull(KnowledgeModelRanking.prepare(a.copy(intent=KnowledgeChat.Intent.FIRMWARE)))
        assertNull(KnowledgeModelRanking.prepare(a.copy(hits=emptyList())))
        assertNull(KnowledgeModelRanking.prepare(a.copy(hits=listOf(hit(1),hit(1)))))
    }
}
