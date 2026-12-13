package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class FlexFuelKnowledgeTest {
    private val source=KnowledgeReference(KnowledgeSource("source","Fixture","Fixture","https://example.invalid","document_reviewed"),"page 1")
    private val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
    private val scope=mapOf("make" to "Chevrolet","model" to "Camaro","year_from" to "2012","year_to" to "2012","engine" to "LFX")
    private fun entry(id:String,topic:String,fields:Map<String,String> = scope,dtcs:Set<String> = emptySet())=
        KnowledgeEntry(id,topic,fields,emptyList(),KnowledgeText("Fixture","Fixture"),
            KnowledgeText("Limite","Limit"),listOf(source),requiredDtcs=dtcs)
    @Test fun exactTopicAndScopeOnly(){
        val corpus=KnowledgeCorpus(1,listOf(entry("ff","flexfuel"),entry("pid","pid:01:52"),
            entry("other","flexfuel",scope+("engine" to "LS3")),entry("unrelated","general"),
            entry("condition","flexfuel",dtcs=setOf("P0001"))))
        val r=FlexFuelKnowledge.find(corpus,context)
        assertEquals(setOf("ff","pid"),r.hits.map{it.entry.id}.toSet())
        assertEquals(2,r.total)
    }
    @Test fun bilingualFuelTopicsAreExplicitAndIncludeContextOnlyWhenRelevant(){
        assertEquals(setOf("flexfuel","pid:01:51","pid:01:52","pid:01:05","pid:01:03"),
            FlexFuelKnowledge.questionTopics("e85 liquide de refroidissement boucle fermee"))
        assertEquals(setOf("pid:01:0c"),FlexFuelKnowledge.questionTopics("pid 01 0c"))
        assertTrue(FlexFuelKnowledge.questionTopics("regime moteur").isEmpty())
        assertEquals(setOf("pid:01:06","pid:01:07","pid:01:08","pid:01:09"),
            FlexFuelKnowledge.questionTopics("fuel trims"))
    }
    @Test fun measuredPidCoveragePreservesUnconfirmedAndMissingReferences(){
        val corpus=KnowledgeCorpus(1,listOf(entry("exact","pid:01:52"),
            entry("unknown","pid:01:52",scope+("market" to "US")),
            entry("conditional","pid:01:52",dtcs=setOf("P0001")),
            entry("unrelated","flexfuel")))
        val rows=FlexFuelKnowledge.observedPidCoverage(corpus,context,setOf(0x52,0x05))
        assertEquals(listOf(0x05,0x52),rows.map{it.pid})
        assertEquals(0,rows.first().total)
        assertEquals(1,rows.last().scopedReferences)
        assertEquals(1,rows.last().unconfirmedReferences)
        assertTrue(FlexFuelKnowledge.observedPidCoverage(corpus,context,emptySet()).isEmpty())
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelKnowledge.observedPidCoverage(corpus,context,setOf(0xff))
        }
    }
    @Test fun unknownScopeRemainsUnknownAndCountIsBeforeLimit(){
        val corpus=KnowledgeCorpus(1,listOf(entry("one","flexfuel"),entry("two","pid:01:51",scope+("market" to "US"))))
        val r=FlexFuelKnowledge.find(corpus,context,1)
        assertEquals(2,r.total)
        assertEquals(1,r.unknownCount)
        assertEquals("one",r.hits.single().entry.id)
    }
}
