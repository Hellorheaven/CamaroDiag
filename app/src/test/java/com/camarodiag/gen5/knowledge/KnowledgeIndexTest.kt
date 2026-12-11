package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeIndexTest {
    private val source=KnowledgeSource("fixture","Test","Synthetic reference","https://example.invalid/reference")
    private fun entry(id:String,engine:String="3.6L LFX",market:String="North America",code:String="P0300") =
        KnowledgeEntry(id,"diagnostic",mapOf("make" to "Chevrolet","model" to "Camaro",
            "year_from" to "2012","year_to" to "2012","engine" to engine,"market" to market),
            listOf(code,"pression"),KnowledgeText("Contrôle documentaire fictif","Synthetic check"),
            KnowledgeText("Non validé","Not verified"),listOf(KnowledgeReference(source,"test")))
    private val profile=KnowledgeContext("Chevrolet","Camaro",2012,"LFX","US/Canada")
    @Test fun exactCodeAndScope() {
        val corpus=KnowledgeCorpus(1,listOf(entry("valid"),entry("v8","6.2L LS3/L99"),entry("other",code="P0301")))
        assertEquals(listOf("valid"),KnowledgeIndex.search(corpus,"p0300",profile,true).map { it.entry.id })
        assertTrue(KnowledgeIndex.search(corpus,"P0300",profile.copy(year=2011),true).isEmpty())
        assertTrue(KnowledgeIndex.search(corpus,"P0300",profile.copy(market="Europe"),true).isEmpty())
        assertTrue(KnowledgeIndex.search(corpus,"P0300",profile.copy(model="CTS"),true).isEmpty())
        assertTrue(KnowledgeIndex.search(corpus,"P0302",profile,true).isEmpty())
        assertTrue(KnowledgeIndex.search(corpus,"P0300 P0301",profile).isEmpty())
    }
    @Test fun missingEngineOrMarketCannotBecomeConfirmed() {
        val corpus=KnowledgeCorpus(1,listOf(entry("unknown"),entry("us",market="US")))
        assertTrue(KnowledgeIndex.search(corpus,"P0300",profile.copy(engine=""),true).isEmpty())
        val hits=KnowledgeIndex.search(corpus,"P0300",profile.copy(engine=""),includeUnknown=true)
        assertEquals(2,hits.size)
        assertTrue(hits.all { it.applicability==KnowledgeApplicability.UNKNOWN })
        assertEquals(listOf("unknown"),KnowledgeIndex.search(corpus,"P0300",profile,true).map{it.entry.id})
        assertEquals(KnowledgeApplicability.UNKNOWN,KnowledgeIndex.applicability(entry("regional",market="US/Canada"),profile.copy(market="North America")))
    }
    @Test fun onlyExplicitCodesCanMatchAndRelatedOnlyRemainsUnconfirmed() {
        val primary=entry("primary").copy(topic="dtc:P0300",keywords=listOf("P0300","P0301"),
            summary=KnowledgeText("Mention P0302","Mention P0302"))
        val corpus=KnowledgeCorpus(1,listOf(primary))
        assertTrue(KnowledgeIndex.search(corpus,"P0302",profile,true,includeUnknown=true).isEmpty())
        assertTrue(KnowledgeIndex.search(corpus,"P0301",profile,true).isEmpty())
        assertEquals(KnowledgeApplicability.UNKNOWN,KnowledgeIndex.search(corpus,"P0301",profile,true,includeUnknown=true).single().applicability)
        assertEquals(KnowledgeApplicability.MATCH,KnowledgeIndex.search(corpus,"P0300",profile,true).single().applicability)
        assertTrue(KnowledgeIndex.search(corpus,"P0301",profile.copy(model="Other"),true,includeUnknown=true,includeAnalogy=true).isEmpty())
    }
    @Test fun accentInsensitiveSearchAndUnknownScope() {
        val corpus=KnowledgeCorpus(1,listOf(entry("valid")))
        assertEquals(1,KnowledgeIndex.search(corpus,"préssion",profile).size)
        val restricted=entry("fw").let { it.copy(scope=it.scope+("firmware" to "test-1")) }
        assertEquals(KnowledgeApplicability.UNKNOWN,KnowledgeIndex.applicability(restricted,profile))
    }
}
