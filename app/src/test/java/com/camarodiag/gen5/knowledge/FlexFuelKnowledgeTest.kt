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
    @Test fun unknownScopeRemainsUnknownAndCountIsBeforeLimit(){
        val corpus=KnowledgeCorpus(1,listOf(entry("one","flexfuel"),entry("two","pid:01:51",scope+("market" to "US"))))
        val r=FlexFuelKnowledge.find(corpus,context,1)
        assertEquals(2,r.total)
        assertEquals(1,r.unknownCount)
        assertEquals("one",r.hits.single().entry.id)
    }
}
