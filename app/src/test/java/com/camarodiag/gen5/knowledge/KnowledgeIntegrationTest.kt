package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.util.Base64

class KnowledgeIntegrationTest {
    private val source=KnowledgeSource("ref","Test","Synthetic reference","https://example.invalid/ref")
    private val original=KnowledgeEntry("ref.1","dtc:P0299",mapOf("make" to "Chevrolet","model" to "Camaro","engine" to "LTG","year_from" to "2016","year_to" to "2020"),listOf("P0299","turbo"),KnowledgeText("pression turbo","turbo pressure"),KnowledgeText("Référence","Reference"),listOf(KnowledgeReference(source,"fixture")))
    @Test fun crossMakeFallbackIsExplicitAndNeverOverridesExactMatch(){
        val corpus=KnowledgeCorpus(9,listOf(original));val other=KnowledgeContext("Cadillac","ATS",2017,"LTG")
        assertTrue(KnowledgeIndex.search(corpus,"P0299",other,true).isEmpty())
        assertEquals(KnowledgeApplicability.ANALOGY,KnowledgeIndex.search(corpus,"P0299",other,true,includeAnalogy=true).single().applicability)
        val exact=other.copy(make="Chevrolet",model="Camaro")
        assertEquals(KnowledgeApplicability.MATCH,KnowledgeIndex.search(corpus,"P0299",exact,true,includeAnalogy=true).single().applicability)
        assertTrue(KnowledgeIndex.search(KnowledgeCorpus(9,listOf(original.copy(safetyCritical=true))),"P0299",other,true,includeAnalogy=true).isEmpty())
    }
    @Test fun multipleRequiredCodesCannotBeTreatedAsSingleCodeMatch(){
        val record=original.copy(requiredDtcs=setOf("P0299","P0300"),minimumMatchingDtcs=2,keywords=listOf("P0299","P0300"))
        val c=KnowledgeCorpus(9,listOf(record));val ctx=KnowledgeContext("Chevrolet","Camaro",2017,"LTG")
        assertEquals(KnowledgeApplicability.UNKNOWN,KnowledgeIndex.search(c,"P0299",ctx,true,includeUnknown=true).single().applicability)
        assertEquals(KnowledgeApplicability.MATCH,KnowledgeIndex.search(c,"P0299 P0300",ctx,true).single().applicability)
    }
    @Test fun legacyPublishedShapeIsReadableWithoutInventingSourceMetadata(){
        val json="""{"schema":"camarodiag-knowledge-seed-v1","revision":9,"sources":[{"id":"GM Bulletin","url":"https://example.invalid/ref","verification":"page_reviewed"}],"entries":[{"id":"Legacy Entry","make":"Chevrolet","model":"Camaro","year_from":2016,"year_to":2019,"engine":"LTG","topic":"dtc:P0299","text":"Synthetic reference","source_ids":["GM Bulletin"],"execution_authorized":false}]}"""
        val c=KnowledgeParser.parse(json.toByteArray());assertEquals(9,c.revision);assertEquals("Legacy Entry",c.entries.single().id)
        assertEquals("GM Bulletin",c.entries.single().references.single().source.id)
        val bad=JSONObject(json);bad.getJSONArray("entries").getJSONObject(0).put("execution_authorized",true)
        assertThrows(Exception::class.java){KnowledgeParser.parse(bad.toString().toByteArray())}
    }
    @Test fun variantsAreAlternativesNotContinuousYearRange(){
        val a=original.scope+("year_from" to "2012")+("year_to" to "2012")
        val b=original.scope+("year_from" to "2018")+("year_to" to "2018")
        val e=original.copy(variants=listOf(a,b))
        assertEquals(KnowledgeApplicability.CONFLICT,KnowledgeIndex.applicability(e,KnowledgeContext("Chevrolet","Camaro",2015,"LTG")))
        assertEquals(KnowledgeApplicability.MATCH,KnowledgeIndex.applicability(e,KnowledgeContext("Chevrolet","Camaro",2018,"LTG")))
    }
}
