package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.domain.model.CamaroEngine
import com.camarodiag.gen5.domain.model.CamaroDtcCatalog
import com.camarodiag.gen5.domain.model.VehicleProfile
import org.junit.Assert.*
import org.junit.Test

class KnowledgeLegacyDtcTest {
    private val lfx=VehicleProfile(modelYear=2012,engine=CamaroEngine.LFX)

    @Test fun historicalExplanationIsSearchableWithoutDownloadedCorpus(){
        val code="P0010"
        val corpus=KnowledgeLegacyDtc.augment(null,lfx,"ECM",code,true)
        val old=requireNotNull(CamaroDtcCatalog.find(code,lfx))
        val row=corpus.entries.single{it.id.endsWith(".explanation")}
        assertTrue(row.summary.fr.contains(old.meaningFr))
        assertTrue(row.summary.en.contains(old.meaningEn))
        assertTrue(old.causesFr.all{row.summary.fr.contains(it)})
        assertTrue(old.checksEn.all{row.limitations.en.contains(it)})
        assertEquals("bundled_catalog",row.recordVerification)
        assertFalse(row.references.any{it.source.verification=="document_reviewed"})
        val answer=KnowledgeChat.answer(corpus,knowledgeContext(lfx,"ECM"),KnowledgeChat.parse(code),null)
        assertTrue(answer.hits.any{it.entry.id==row.id})
        assertTrue(answer.hits.all{it.matchedDtcs.isEmpty()&&!it.conditionMet})
    }

    @Test fun noSpecificCatalogueWithoutMatchedEcuOrWithDifferentModule(){
        for((module,verified) in listOf("ECM" to false,"BCM" to true)){
            val corpus=KnowledgeLegacyDtc.augment(null,lfx,module,"P0010",verified)
            assertTrue(corpus.entries.none{it.id.endsWith(".explanation")||it.id.endsWith(".monitor")})
        }
        assertNull(KnowledgeLegacyDtc.normalize("arbitrary"))
        assertEquals("P0010",KnowledgeLegacyDtc.normalize("p0010-00"))
    }

    @Test fun localProjectionNeverMutatesOriginalCorpusOrDuplicatesEntries(){
        val original=KnowledgeCorpus(10,emptyList())
        val augmented=KnowledgeLegacyDtc.augment(original,lfx,"ECM","P0010",true)
        assertTrue(original.entries.isEmpty())
        assertTrue(original.sourceIndex.isEmpty())
        assertEquals(10,augmented.revision)
        assertTrue(augmented.entries.isNotEmpty())
        assertEquals(augmented,KnowledgeLegacyDtc.augment(augmented,lfx,"ECM","P0010",true))
        assertTrue(augmented.entries.flatMap{it.references}.all{it.source.id in augmented.sourceIndex})
    }
}
