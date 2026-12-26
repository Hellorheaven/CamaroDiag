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
    @Test fun diagnosticInventoryRetainsIndependentAndCombinedCodeEvidence() {
        val first=entry("first").copy(topic="dtc:P0300")
        val second=entry("second",code="P0301").copy(topic="dtc:P0301")
        val combination=entry("combo").copy(topic="dtc:P0300",requiredDtcs=setOf("P0300","P0302"),minimumMatchingDtcs=2)
        val corpus=KnowledgeCorpus(1,listOf(first,second,combination))
        val hits=KnowledgeIndex.diagnose(corpus,setOf("P0300","P0301"),profile).associateBy { it.entry.id }
        assertEquals(setOf("first","second","combo"),hits.keys)
        assertEquals(setOf("P0301"),hits.getValue("second").matchedDtcs)
        assertEquals(KnowledgeApplicability.UNKNOWN,hits.getValue("combo").applicability)
        assertFalse(hits.getValue("combo").conditionMet)
        assertEquals(KnowledgeApplicability.MATCH,KnowledgeIndex.diagnose(corpus,setOf("P0300","P0302"),profile).single { it.entry.id=="combo" }.applicability)
        assertThrows(IllegalArgumentException::class.java) { KnowledgeIndex.diagnose(corpus,setOf("INVALID"),profile) }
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
        val restricted=entry("fw").let { val scope=it.scope+("firmware" to "test-1"); it.copy(scope=scope, variants=listOf(scope)) }
        assertEquals(KnowledgeApplicability.UNKNOWN,KnowledgeIndex.applicability(restricted,profile))
    }
    @Test fun coverageUsesCompleteCandidateInventoryAndRetainsUncoveredCodeAnalogies(){
        val exact=(1..35).map{entry("exact.$it").copy(topic="dtc:P0300")}
        val analogous=entry("analogous",engine="6.2L LS3",code="P0301").copy(topic="dtc:P0301")
        val corpus=KnowledgeCorpus(1,exact+analogous)
        val result=KnowledgeCoverage.evaluate(corpus,profile,setOf("P0300","P0301","P0302"))
        val rows=result.coverage.codes.associateBy{it.code}
        assertEquals(30,result.hits.size)
        assertEquals(36,result.coverage.totalDocumentaryMatches)
        assertEquals(35,rows.getValue("P0300").documentaryMatches)
        assertEquals(KnowledgeCoverage.Status.DOCUMENTED_SCOPE,rows.getValue("P0300").status)
        assertEquals(KnowledgeCoverage.Status.ANALOGY,rows.getValue("P0301").status)
        assertEquals(KnowledgeCoverage.Status.NO_MATCHING_REFERENCE,rows.getValue("P0302").status)
        assertTrue(rows.getValue("P0300").metadataIncomplete)
        assertFalse(result.coverage.vehicleVerified)
        val uncertain=KnowledgeCoverage.evaluate(corpus,profile.copy(engine=""),setOf("P0300"))
        assertEquals(KnowledgeCoverage.Status.SCOPE_UNCONFIRMED,uncertain.coverage.codes.single().status)
    }

    @Test fun qualificationKeepsAlternativeScopesSeparateAndExplainsCodePrerequisites(){
        val base=entry("alternative").copy(topic="dtc:P0300")
        val market=base.scope+("market" to "Europe")
        val module=(base.scope-"market")+("module" to "ECM")
        val record=base.copy(variants=listOf(market,module),requiredDtcs=setOf("P0300","P0302"),minimumMatchingDtcs=2)
        val corpus=KnowledgeCorpus(1,listOf(record))
        val unknown=profile.copy(market="",module="")
        val hit=KnowledgeIndex.diagnose(corpus,setOf("P0300"),unknown).single()
        val q=requireNotNull(hit.qualification)
        assertEquals(2,q.scopeOptionCount)
        assertEquals(setOf(listOf("market"),listOf("module")),q.scopeOptions.map{it.missing}.toSet())
        assertTrue(q.scopeOptions.all{it.conflicting.isEmpty()})
        assertEquals(listOf("required_dtc_combination"),q.prerequisites)
        val exact=KnowledgeIndex.diagnose(corpus,setOf("P0300","P0302"),unknown.copy(module="ECM")).single()
        assertEquals(KnowledgeApplicability.MATCH,exact.applicability)
        assertEquals(1,exact.qualification!!.scopeOptionCount)
        assertTrue(exact.qualification!!.scopeOptions.single().missing.isEmpty())
        assertTrue(exact.qualification!!.prerequisites.isEmpty())
        val chat=KnowledgeChat.answer(corpus,unknown,KnowledgeChat.parse("P0300"),null)
        assertTrue("physical_observation_unconfirmed" in chat.hits.single().qualification!!.prerequisites)
    }

}
