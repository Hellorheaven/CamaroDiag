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
}
