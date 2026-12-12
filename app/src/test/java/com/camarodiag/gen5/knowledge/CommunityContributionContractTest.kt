package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class CommunityContributionContractTest {
    private val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX","Europe","ECM")
    private val id="e028bbfd-2779-4ad8-b933-ef84ab4c4123"

    @Test fun onlyGeneralizedVehicleAndTechnicalResultAreConstructed(){
        val payload=CommunityContributionContract.proposal(context,id,listOf("P0301","P0300","P0300"),
            listOf("fixture.source"),"Synthetic observation","Synthetic outcome")
        assertEquals(setOf("schema","requestId","kind","userConfirmed","vehicle","dtcs","referenceIds","observation","resolution"),payload.keys().asSequence().toSet())
        assertEquals(setOf("make","model","year","engine","market","module"),payload.getJSONObject("vehicle").keys().asSequence().toSet())
        assertEquals("repair_confirmed",payload.getString("kind"))
        assertTrue(payload.getBoolean("userConfirmed"))
        assertEquals(id,payload.getString("requestId"))
        assertEquals(listOf("P0300","P0301"),(0 until payload.getJSONArray("dtcs").length).map{payload.getJSONArray("dtcs").getString(it)})
        assertEquals(payload.toString(),CommunityContributionContract.proposal(context,id,listOf("P0300","P0301"),
            listOf("fixture.source"),"Synthetic observation","Synthetic outcome").toString())
    }

    @Test fun rawPrivateTextAndMalformedCodesCannotBeSubmitted(){
        for(text in listOf("2G1FA1E3XC0000001","test@example.invalid","https://example.invalid","secret: example","01:23:45:67:89:AB","bad\ntext")){
            assertThrows(IllegalArgumentException::class.java){
                CommunityContributionContract.proposal(context,id,emptyList(),emptyList(),text,"Synthetic outcome")
            }
        }
        assertThrows(IllegalArgumentException::class.java){CommunityContributionContract.codes("P0300 nonsense")}
        assertEquals(listOf("P0300","P0301"),CommunityContributionContract.codes("p0300, P0301; p0300"))
        assertThrows(IllegalArgumentException::class.java){
            CommunityContributionContract.proposal(context,id,listOf("P0300"),listOf("private@fixture"),"Synthetic","Outcome")
        }
    }

    @Test fun tableReviewRequestContainsOnlyCanonicalSignedCatalogueIds(){
        val a="asset-ref."+"a".repeat(64);val b="asset-ref."+"b".repeat(64)
        val payload=CommunityContributionContract.tableReview(id,b,a)
        assertEquals(setOf("schema","requestId","kind","userConfirmed","referenceBindingId","candidateBindingId"),payload.keys().asSequence().toSet())
        assertEquals("camarodiag-table-review-request-v1",payload.getString("schema"))
        assertEquals(a,payload.getString("referenceBindingId"))
        assertEquals(b,payload.getString("candidateBindingId"))
        assertEquals(payload.toString(),CommunityContributionContract.tableReview(id,a,b).toString())
        assertThrows(IllegalArgumentException::class.java){CommunityContributionContract.tableReview(id,a,a)}
        assertThrows(IllegalArgumentException::class.java){CommunityContributionContract.tableReview(id,"object."+"a".repeat(64),b)}
        assertThrows(IllegalArgumentException::class.java){CommunityContributionContract.tableReview("invalid",a,b)}
    }

    @Test fun serviceOriginAndReviewRevisionAreBounded(){
        assertEquals("https://example.invalid",CommunityContributionContract.origin("https://example.invalid/").toString())
        for(origin in listOf("http://example.invalid","https://user@example.invalid","https://example.invalid/path",
            "https://example.invalid?x=1","https://example.invalid:8443"))
            assertThrows(IllegalArgumentException::class.java){CommunityContributionContract.origin(origin)}
        assertThrows(IllegalArgumentException::class.java){CommunityContributionContract.reviewKey(id,0)}
        assertEquals(2L,CommunityContributionContract.reviewKey(id,2).getLong("revision"))
    }
}
