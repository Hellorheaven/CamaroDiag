package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeModelDraftTest {
    private val source=KnowledgeSource("fixture.source","Fixture","Synthetic source","https://example.invalid/ref")
    private val ref=KnowledgeReference(source,"Private fixture locator")
    private fun hit(id:String="fixture.record",summary:String="Synthetic documentary hypothesis",app:KnowledgeApplicability=KnowledgeApplicability.UNKNOWN,
        codes:Set<String> = emptySet(),condition:Boolean=false,critical:Boolean=false,refs:List<KnowledgeReference> = listOf(ref))=
        KnowledgeHit(KnowledgeEntry(id,"fixture.topic",mapOf("engine" to "Private fixture scope"),listOf("private keyword"),
            KnowledgeText(summary,summary),KnowledgeText("Private fixture limitation","Private fixture limitation"),refs,safetyCritical=critical),app,1,codes,condition)
    private fun answer(vararg hits:KnowledgeHit)=KnowledgeChat.Result(KnowledgeChat.Intent.DIAGNOSE,hits.toList(),
        queryCodes=setOf("P0300"),sources=listOf(ref),checks=listOf(KnowledgeDialogue.Check.SCOPE))
    @Test fun packetContainsOnlyDocumentaryExcerptsAndEphemeralTokens(){
        val p=KnowledgeModelDraft.prepare(answer(hit(),hit("fixture.second",app=KnowledgeApplicability.ANALOGY)),true)!!
        assertEquals("fr",p.language);assertEquals(listOf("E1","E2"),p.rows.map{it.token})
        assertEquals(listOf("scope_unconfirmed","analogy"),p.rows.map{it.status})
        val prompt=p.prompt()
        for(privateValue in listOf("fixture.record","fixture.second","fixture.source","example.invalid","Private fixture scope",
            "Private fixture locator","Private fixture limitation","private keyword","P0300"))assertFalse(prompt.contains(privateValue))
        assertTrue(prompt.contains("Synthetic documentary hypothesis"))
        assertTrue(prompt.contains("E1"))
        assertEquals(6,KnowledgeModelDraft.prepare(answer(*(1..10).map{hit("record.$it")}.toTypedArray()),false)!!.rows.size)
    }
    @Test fun noModelForPrivateCriticalOrPhysicallyAssertedEvidence(){
        val invalid=listOf(
            hit(summary="test@example.invalid"),hit(summary="2G1FA1E3XC0000001"),
            hit(summary="https://example.invalid"),hit(summary="Raw reference 0x1234"),
            hit(summary="Private serial 123456789"),hit(summary="Flasher un ECU"),
            hit(critical=true),hit(refs=emptyList()),hit(codes=setOf("P0300")),hit(condition=true),
            hit(app=KnowledgeApplicability.MATCH),hit(app=KnowledgeApplicability.CONFLICT),hit(summary="")
        )
        for(h in invalid)assertNull(KnowledgeModelDraft.prepare(answer(h),false))
        for(intent in KnowledgeChat.Intent.entries.filter{it!=KnowledgeChat.Intent.DIAGNOSE})
            assertNull(KnowledgeModelDraft.prepare(KnowledgeChat.Result(intent,listOf(hit())),false))
        assertNull(KnowledgeModelDraft.prepare(answer(),true))
    }
    @Test fun validDraftRetainsRecordLinksWithoutGrantingAuthority(){
        val p=KnowledgeModelDraft.prepare(answer(hit(),hit("fixture.second")),false)!!
        val result=KnowledgeModelDraft.validate("""{"claims":[{"text":"A documentary hypothesis.","references":["E1","E2"]}]}""",p)
        assertEquals(listOf("fixture.record","fixture.second"),result.claims.single().recordIds)
        assertTrue(result.requiresIndependentVerification);assertFalse(result.executionAuthorized);assertFalse(result.publicationAuthorized)
    }
    @Test fun malformedUncitedOrOperationalOutputRejectsEntireDraft(){
        val p=KnowledgeModelDraft.prepare(answer(hit()),false)!!
        for(raw in listOf(
            """{"claims":[]}""","""{"claims":[{"text":"Invented","references":["E9"]}]}""",
            """{"claims":[{"text":"No sources","references":[]}]}""",
            """{"claims":[{"text":"Flash this ECU","references":["E1"]}]}""",
            """{"claims":[{"text":"test@example.invalid","references":["E1"]}]}""",
            """{"claims":[{"text":"0x1234","references":["E1"]}]}""",
            """{"claims":[{"text":"Draft","references":["E1","E1"]}]}""",
            """{"claims":[{"text":"Draft","references":["E1"],"execute":true}]}""",
            """{"claims":[{"text":"Draft","references":["E1"]}],"publicationAuthorized":true}""",
            """{"claims":[{"text":"Draft","references":["E1"]}]} trailing""",
            "x".repeat(4097)
        ))assertThrows(Exception::class.java){KnowledgeModelDraft.validate(raw,p)}
    }
}
