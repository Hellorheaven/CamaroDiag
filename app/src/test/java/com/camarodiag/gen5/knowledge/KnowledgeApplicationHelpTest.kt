package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeApplicationHelpTest {
    @Test fun exactResourceSelectsOnlyItsOwnDocumentaryLabel(){
        val clear=KnowledgeApplicationHelp.entry("obd_pid_clear_distance","Distance depuis effacement","Distance since DTC clear")
        val rpm=KnowledgeApplicationHelp.entry("live_pid_rpm","Régime moteur","Engine speed")
        val corpus=KnowledgeCorpus(1,listOf(clear,rpm))
        val query=KnowledgeChat.parse("guide ref obd_pid_clear_distance")
        assertTrue(query.applicationHelpOnly)
        assertEquals("obd_pid_clear_distance",query.applicationHelpKey)
        val answer=KnowledgeChat.answer(corpus,KnowledgeContext(),query,null)
        assertEquals(listOf(clear.id),answer.hits.map{it.entry.id})
        assertTrue(answer.queryCodes.isEmpty())
        assertTrue(answer.hits.all{it.matchedDtcs.isEmpty()&&!it.conditionMet})
        assertFalse(KnowledgeDialogue.Check.LIVE_DATA in answer.checks)
        assertTrue(clear.limitations.en.contains("no formula"))
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("clear P0010").intent)
    }

    @Test fun unknownReferenceCannotReturnUnrelatedHelp(){
        val entry=KnowledgeApplicationHelp.entry("live_pid_rpm","Régime moteur","Engine speed")
        val answer=KnowledgeChat.answer(KnowledgeCorpus(1,listOf(entry)),KnowledgeContext(),
            KnowledgeChat.parse("guide ref unknown_resource"),null)
        assertTrue(answer.hits.isEmpty())
        assertTrue(KnowledgeDialogue.Check.INSUFFICIENT in answer.checks)
    }

    @Test fun sensitiveHelpIsDocumentaryOnly(){
        val entry=KnowledgeApplicationHelp.entry("control_windows_explanation","Commande à vérifier","Verify command")
        assertTrue(entry.safetyCritical)
        val answer=KnowledgeChat.answer(KnowledgeCorpus(1,listOf(entry)),KnowledgeContext(),
            KnowledgeChat.parse("guide ref control_windows_explanation"),null)
        assertEquals(listOf(entry.id),answer.hits.map{it.entry.id})
        assertNull(KnowledgeModelDraft.prepare(answer,true))
        assertNull(KnowledgeModelRanking.prepare(answer))
    }

    @Test fun reviewedCentralHelpWinsButNeverLowersLocalSafetyClassification(){
        val key="control_windows_explanation"
        val local=KnowledgeApplicationHelp.entry(key,"Local FR","Local EN")
        val reviewed=local.copy(summary=KnowledgeText("Révision FR","Reviewed EN"),safetyCritical=false,
            references=local.references.map{it.copy(source=it.source.copy(verification="document_reviewed"))},
            recordVerification="document_reviewed")
        fun merge(row:KnowledgeEntry)=KnowledgeApplicationHelp.merge(KnowledgeCorpus(2,listOf(row)),false){
            KnowledgeApplicationHelp.entry(it.key,"Local FR","Local EN")
        }.entries.single{it.id==local.id}
        assertEquals("Reviewed EN",merge(reviewed).summary.en)
        assertTrue(merge(reviewed).safetyCritical)
        assertEquals("Local EN",merge(reviewed.copy(recordVerification="unreviewed_candidate")).summary.en)
        assertEquals("Local EN",merge(reviewed.copy(topic="help:different")).summary.en)
        assertEquals("Local EN",merge(reviewed.copy(references=emptyList())).summary.en)
    }

    @Test fun nonOwnerDoesNotRetrieveCentralOwnerTestHelp(){
        val row=KnowledgeApplicationHelp.entry("guide_tests_body","Owner FR","Owner EN")
        val corpus=KnowledgeCorpus(2,listOf(row))
        val merged=KnowledgeApplicationHelp.merge(corpus,false){
            KnowledgeApplicationHelp.entry(it.key,"FR","EN")
        }
        assertFalse(merged.entries.any{it.id==row.id||it.topic.startsWith("help:functional-")})
        assertTrue(corpus.entries.contains(row))
    }

    @Test fun followUpRetainsApplicableOriginalControlsButNotAnalogy(){
        val entry=KnowledgeApplicationHelp.entry("guide_connect_step_body","Connexion","Connection")
        val corpus=KnowledgeCorpus(1,listOf(entry))
        val context=KnowledgeContext()
        val first=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("guide ref guide_connect_step_body"),null)
        assertTrue(first.applicationHelpOnly)
        val follow=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Que vérifier"),first)
        assertEquals(first.hits,follow.hits)
        val analogous=first.copy(hits=first.hits.map{it.copy(applicability=KnowledgeApplicability.ANALOGY)})
        assertTrue(KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Que vérifier"),analogous).hits.isEmpty())
        val conflicting=first.copy(hits=first.hits.map{it.copy(applicability=KnowledgeApplicability.CONFLICT)})
        assertTrue(KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Que vérifier"),conflicting).hits.isEmpty())
    }
}
