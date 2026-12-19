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
        assertEquals(listOf("P0300","P0301"),(0 until payload.getJSONArray("dtcs").length()).map{payload.getJSONArray("dtcs").getString(it)})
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

    private fun response(status:String="pending_validation",revision:Long=1,decision:org.json.JSONObject?=null)=
        org.json.JSONObject().put("id",id).put("revision",revision).put("status",status)
            .put("decision",decision?:org.json.JSONObject.NULL)
    private fun decision(route:String,canConfirm:Boolean)=org.json.JSONObject()
        .put("decision","approval_required").put("reviewRoute",route)
        .put("userApprovalCanResolve",canConfirm).put("executionAuthorized",false)

    @Test fun androidResponseRejectsAuthorityAndCoercedOrContradictoryFields(){
        val p=org.json.JSONObject().put("noticeVersion",CommunityContributionContract.NOTICE_VERSION)
            .put("enabled",true).put("revision",1).put("cancellationPending",0)
        assertTrue(CommunityResponseContract.permission(p).enabled)
        for(bad in listOf(org.json.JSONObject(p.toString()).put("revision",0),
            org.json.JSONObject(p.toString()).put("revision","1"),org.json.JSONObject(p.toString()).put("enabled","true"))){
            assertThrows(Exception::class.java){CommunityResponseContract.permission(bad)}
        }
        assertTrue(CommunityResponseContract.review(response("approval_required",2,decision("technical",true))).canConfirm)
        assertFalse(CommunityResponseContract.review(response("approval_required",2,decision("privacy_remediation",false))).canConfirm)
        for(bad in listOf(decision("privacy_remediation",true),decision("unknown",false),
            decision("technical",true).put("executionAuthorized",true),decision("technical",false))){
            assertThrows(Exception::class.java){CommunityResponseContract.review(response("approval_required",2,bad))}
        }
        assertThrows(Exception::class.java){CommunityResponseContract.review(response().put("revision",1.5))}
    }

    @Test fun paginationAndMutationReceiptsMustMatchRequestedScope(){
        fun page(vararg rows:org.json.JSONObject,next:Int?)=org.json.JSONObject()
            .put("items",org.json.JSONArray(rows.toList())).put("nextOffset",next?:org.json.JSONObject.NULL)
        assertEquals(1,CommunityResponseContract.page(page(response(),next=1),0,1).nextOffset)
        assertThrows(Exception::class.java){CommunityResponseContract.page(page(response(),response(),next=null),0,2)}
        assertThrows(Exception::class.java){CommunityResponseContract.page(page(response(),next=9),0,2)}
        assertThrows(Exception::class.java){CommunityResponseContract.page(page(response(),next=1),0,2)}
        assertEquals(3L,CommunityResponseContract.mutation(response(revision=3),id,2,true).revision)
        assertThrows(Exception::class.java){CommunityResponseContract.mutation(response(revision=2),id,2,true)}
        assertThrows(Exception::class.java){CommunityResponseContract.mutation(response("published",3),id,2,true)}
        assertThrows(Exception::class.java){CommunityResponseContract.mutation(response("withdrawn",3).put("id","00000000-0000-4000-8000-000000000001"),id,2,false)}
        assertEquals("published",CommunityResponseContract.mutation(response("published",3),id,2,false).status)
    }

    @Test fun technicalDetailCannotConfirmUnreviewedOrPrivatePayload(){
        val t=CommunityContributionContract.proposal(context,id,listOf("P0300"),emptyList(),"Synthetic","Resolved")
        for(key in listOf("schema","requestId","userConfirmed"))t.remove(key)
        val r=response("approval_required",2,decision("technical",true)).put("technical",t)
        assertEquals(listOf("P0300"),CommunityResponseContract.technicalDetail(r,id).dtcs)
        assertThrows(Exception::class.java){CommunityResponseContract.technicalDetail(
            org.json.JSONObject(r.toString()).put("decision",decision("privacy_remediation",false)),id)}
        t.put("observation","test@example.invalid")
        assertThrows(Exception::class.java){CommunityResponseContract.technicalDetail(r,id)}
        t.put("observation","Synthetic").put("extra","not part of contract")
        assertThrows(Exception::class.java){CommunityResponseContract.technicalDetail(r,id)}
    }
}
