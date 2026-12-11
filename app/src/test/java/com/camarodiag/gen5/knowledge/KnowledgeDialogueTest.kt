package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeDialogueTest {
    private val source=KnowledgeSource("fixture","Test","Synthetic source","https://example.invalid/ref")
    private val ctx=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
    private fun entry(code:String,summary:String)=KnowledgeEntry(
        code,"dtc:$code",mapOf("make" to "Chevrolet","model" to "Camaro","year_from" to "2012",
            "year_to" to "2012","engine" to "LFX"),listOf(code),KnowledgeText(summary,summary),
        KnowledgeText("Fixture","Fixture"),listOf(KnowledgeReference(source,"test")))
    private val corpus=KnowledgeCorpus(7,listOf(entry("P0300","pression"),entry("P0301","ralenti")))
    @Test fun replacementDoesNotMergeOldCodes() {
        val first=KnowledgeDialogue.evaluate(corpus,ctx,null,KnowledgeDialogue.parse("p0300",""))
        assertEquals(1,first.number)
        assertEquals(setOf("P0300"),first.hits.single().matchedDtcs)
        val second=KnowledgeDialogue.evaluate(corpus,ctx,first,KnowledgeDialogue.parse("P0301","ralenti"))
        assertEquals(2,second.number)
        assertEquals(setOf("P0301"),second.hits.single().matchedDtcs)
        assertTrue(second.checks.contains(KnowledgeDialogue.Check.FREEZE_FRAME))
    }
    @Test fun invalidInputAndIncidentalCodeInSymptomsCannotEnterDialogue() {
        for((codes,symptoms) in listOf("" to "","invalid" to "test","P0300" to "P0301",
            "" to "user@example.invalid","" to "2G1FA1E3XC0000001","" to "https://example.invalid")) {
            assertThrows(IllegalArgumentException::class.java){KnowledgeDialogue.parse(codes,symptoms)}
        }
        val clean=KnowledgeDialogue.parse("p0300, P0300; P0301","test")
        assertEquals(setOf("P0300","P0301"),clean.codes)
    }
    @Test fun emptyEvidenceRemainsInsufficientAndCorpusChangeInvalidatesTurn() {
        val missing=KnowledgeDialogue.evaluate(corpus,ctx,null,KnowledgeDialogue.parse("P0123",""))
        assertTrue(missing.hits.isEmpty())
        assertTrue(missing.checks.contains(KnowledgeDialogue.Check.INSUFFICIENT))
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeDialogue.evaluate(corpus.copy(revision=8),ctx,missing,missing.observation)
        }
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeDialogue.evaluate(corpus,ctx,missing.copy(number=KnowledgeDialogue.MAX_TURNS),missing.observation)
        }
    }
    @Test fun symptomsRankOnlyExistingCodeMatches() {
        val first=entry("P0300","pression").copy(id="a")
        val second=entry("P0300","ralenti").copy(id="b")
        val combined=first.copy(id="c",requiredDtcs=setOf("P0300","P0301"),minimumMatchingDtcs=2)
        val c=KnowledgeCorpus(7,listOf(first,second,combined))
        val hits=KnowledgeIndex.diagnose(c,setOf("P0300"),ctx,"ralenti P0301")
        assertEquals("b",hits.first().entry.id)
        assertFalse(hits.single{it.entry.id=="c"}.conditionMet)
        assertTrue(hits.none{"P0301" in it.matchedDtcs})
    }
}
