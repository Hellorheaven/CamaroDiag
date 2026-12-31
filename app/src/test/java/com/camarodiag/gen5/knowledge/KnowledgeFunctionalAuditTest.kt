package com.camarodiag.gen5.knowledge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class KnowledgeFunctionalAuditTest {
    private val head=KnowledgeRelease(9,"a".repeat(64),"b".repeat(32),9,
        "https://example.invalid/fixture",32,"c".repeat(64),16,32,ByteArray(12),ByteArray(1))
    private val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
    private val ref=KnowledgeReference(KnowledgeSource("fixture","Fixture","Fixture P0300",
        "https://example.invalid/fixture"),"test")
    private val corpus=KnowledgeCorpus(9,listOf(KnowledgeEntry("fixture-p0300","dtc:P0300",
        mapOf("make" to "Chevrolet","model" to "Camaro","year_from" to "2012","year_to" to "2012","engine" to "LFX"),
        listOf("P0300"),KnowledgeText("Hypothèse documentaire","Documentary hypothesis"),
        KnowledgeText("Non vérifié","Unverified"),listOf(ref))))
    private val access=object:KnowledgeReleaseAccess {
        override fun assertAccount() {}
        override fun readHead()=head
        override fun readKey(head:KnowledgeRelease):ByteArray=error("Read-only audit must not request key")
    }

    @Test fun matchingCacheRunsDocumentaryQueryWithoutDownload() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        val cache=RemoteKnowledgeStore.Cached(head.sequence,head.manifestHash,corpus)
        KnowledgeFunctionalAudit.run(access,{cache},context,
            modelStatus={AndroidKnowledgeModel.Availability.UNAVAILABLE},
            modelDraft={_,_->error("No installed model")},
            guard={},publish={checks.add(it)})
        assertEquals(listOf("ia-head","ia-cache","ia-documentary","ia-model"),checks.map{it.id})
        assertTrue(checks.take(3).all{it.outcome==KnowledgeFunctionalAudit.Outcome.PASSED})
        assertEquals(KnowledgeFunctionalAudit.Outcome.NOT_TESTED,checks.last().outcome)
    }

    @Test fun rollbackCacheCannotBeUsedForDocumentaryInference() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        val cache=RemoteKnowledgeStore.Cached(10,"d".repeat(64),KnowledgeCorpus(10,emptyList()))
        KnowledgeFunctionalAudit.run(access,{cache},context,
            modelStatus={AndroidKnowledgeModel.Availability.AVAILABLE},
            modelDraft={_,_->error("Unverified cache must never reach model")},
            guard={},publish={checks.add(it)})
        assertEquals(KnowledgeFunctionalAudit.Outcome.FAILED,checks.single{it.id=="ia-cache"}.outcome)
        assertFalse(checks.any{it.id=="ia-documentary"||it.id=="ia-draft"})
    }

    @Test fun evictedCacheDoesNotCauseKeyDownloadOrModelInference() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        KnowledgeFunctionalAudit.run(access,{RemoteKnowledgeStore.Cached(9,head.manifestHash,null)},context,
            modelStatus={AndroidKnowledgeModel.Availability.DOWNLOADABLE},
            modelDraft={_,_->error("No model download or draft allowed")},guard={},publish={checks.add(it)})
        assertEquals(KnowledgeFunctionalAudit.Outcome.NOT_TESTED,checks.single{it.id=="ia-cache"}.outcome)
        assertEquals(KnowledgeFunctionalAudit.Outcome.NOT_TESTED,checks.single{it.id=="ia-model"}.outcome)
        assertFalse(checks.any{it.id=="ia-draft"})
    }

    @Test fun missingDocumentaryCoverageIsNotAQualifiedSearchOrModelResult() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        val cache=RemoteKnowledgeStore.Cached(head.sequence,head.manifestHash,KnowledgeCorpus(9,emptyList()))
        KnowledgeFunctionalAudit.run(access,{cache},context,
            modelStatus={AndroidKnowledgeModel.Availability.AVAILABLE},
            modelDraft={_,_->error("No evidence must never reach the model")},
            guard={},publish={checks.add(it)})
        assertEquals(KnowledgeFunctionalAudit.Outcome.NOT_TESTED,checks.single{it.id=="ia-documentary"}.outcome)
        assertFalse(checks.any{it.id=="ia-draft"})
    }

    @Test fun evictedCacheDuringModelInferenceCannotPublishSuccessfulDraft() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        var cache=RemoteKnowledgeStore.Cached(head.sequence,head.manifestHash,corpus)
        KnowledgeFunctionalAudit.run(access,{cache},context,
            modelStatus={AndroidKnowledgeModel.Availability.AVAILABLE},
            modelDraft={_,_->
                cache=cache.copy(corpus=null)
                AndroidKnowledgeModel.Result(AndroidKnowledgeModel.Outcome.GENERATED,
                    KnowledgeModelDraft.Draft(listOf(KnowledgeModelDraft.Claim("Hypothesis",listOf("fixture-p0300")))))
            },guard={},publish={checks.add(it)})
        assertEquals(KnowledgeFunctionalAudit.Outcome.FAILED,checks.single{it.id=="ia-draft"}.outcome)
    }

    @Test fun rankingIsIndependentAndCannotRemoveEvidenceOrChecks() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        val cache=RemoteKnowledgeStore.Cached(head.sequence,head.manifestHash,corpus)
        var ranks=0
        KnowledgeFunctionalAudit.run(access,{cache},context,
            modelStatus={AndroidKnowledgeModel.Availability.AVAILABLE},
            modelDraft={_,_->AndroidKnowledgeModel.Result(AndroidKnowledgeModel.Outcome.UNAVAILABLE)},
            modelRank={answer,_->
                ranks++
                val packet=requireNotNull(KnowledgeModelRanking.prepare(answer))
                val selected=packet.candidates.map{it.index}
                AndroidKnowledgeModel.RankingResult(AndroidKnowledgeModel.Outcome.GENERATED,
                    KnowledgeModelRanking.Selection(selected,listOf(KnowledgeDialogue.Check.SOURCES)))
            },guard={},publish={checks.add(it)})
        assertEquals(1,ranks)
        assertEquals(KnowledgeFunctionalAudit.Outcome.NOT_TESTED,checks.single{it.id=="ia-draft"}.outcome)
        assertEquals(KnowledgeFunctionalAudit.Outcome.PASSED,checks.single{it.id=="ia-ranking"}.outcome)
    }

    @Test fun rankingCannotReportSuccessfulGenerationWithoutValidSelection() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        val cache=RemoteKnowledgeStore.Cached(head.sequence,head.manifestHash,corpus)
        KnowledgeFunctionalAudit.run(access,{cache},context,
            modelStatus={AndroidKnowledgeModel.Availability.AVAILABLE},
            modelDraft={_,_->AndroidKnowledgeModel.Result(AndroidKnowledgeModel.Outcome.NO_EVIDENCE)},
            modelRank={_,_->AndroidKnowledgeModel.RankingResult(AndroidKnowledgeModel.Outcome.GENERATED,
                KnowledgeModelRanking.Selection(emptyList(),emptyList()))},
            guard={},publish={checks.add(it)})
        assertEquals(KnowledgeFunctionalAudit.Outcome.FAILED,checks.single{it.id=="ia-ranking"}.outcome)
    }

    @Test fun cancellationIsNotAReportedFailure() {
        var publications=0
        assertThrows(CancellationException::class.java){
            runBlocking {
                KnowledgeFunctionalAudit.run(access,{error("Cancelled before cache")},context,
                    modelStatus={error("Cancelled before model")},guard={throw CancellationException("fixture")},
                    publish={publications++})
            }
        }
        assertEquals(0,publications)
    }
    @Test fun unconfiguredCommunityIsNotTested() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        KnowledgeFunctionalAudit.runCommunity(access,null,null,{}, {checks.add(it)})
        assertEquals(listOf("ia-community-access","ia-community-reviews"),checks.map{it.id})
        assertTrue(checks.all{it.outcome==KnowledgeFunctionalAudit.Outcome.NOT_TESTED})
    }

    @Test fun communityAuditExportsOnlyAggregateReviewCounts() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        val page=CommunityReviewPage(listOf(CommunityReview("private-review-id",1,"pending",null,false)),null)
        KnowledgeFunctionalAudit.runCommunity(access,{CommunityPermission(false,1,0)},{page},{},{checks.add(it)})
        assertEquals(2,checks.size)
        assertTrue(checks.all{it.outcome==KnowledgeFunctionalAudit.Outcome.PASSED})
        assertTrue(checks.last().detail.contains("count=1"))
        assertFalse(checks.any{it.detail.contains("private-review-id")})
    }

    @Test fun deniedCommunityAccessSkipsReviewRead() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        var reads=0
        KnowledgeFunctionalAudit.runCommunity(access,{throw SecurityException("private-token")},{
            reads++;CommunityReviewPage(emptyList(),null)
        },{},{checks.add(it)})
        assertEquals(0,reads)
        assertEquals(KnowledgeFunctionalAudit.Outcome.FAILED,checks.first().outcome)
        assertEquals(KnowledgeFunctionalAudit.Outcome.NOT_TESTED,checks.last().outcome)
        assertFalse(checks.any{it.detail.contains("private-token")})
    }

    @Test fun duplicateReviewRowsCannotPassFunctionalAudit() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        val row=CommunityReview("private-review-id",1,"pending",null,false)
        KnowledgeFunctionalAudit.runCommunity(access,{CommunityPermission(true,1,0)},
            {CommunityReviewPage(listOf(row,row),null)},{},{checks.add(it)})
        assertEquals(KnowledgeFunctionalAudit.Outcome.PASSED,checks.first().outcome)
        assertEquals(KnowledgeFunctionalAudit.Outcome.FAILED,checks.last().outcome)
    }

    @Test fun cancelledCommunityReadNeverPublishesSuccess() {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        assertThrows(CancellationException::class.java){
            runBlocking {
                KnowledgeFunctionalAudit.runCommunity(access,{throw CancellationException("fixture")},
                    {error("Cancelled before review read")},{},{checks.add(it)})
            }
        }
        assertTrue(checks.isEmpty())
    }

    @Test fun generatedDraftMustReferenceTheActualDocumentaryPacket() = runBlocking {
        val checks=mutableListOf<KnowledgeFunctionalAudit.Check>()
        val cache=RemoteKnowledgeStore.Cached(head.sequence,head.manifestHash,corpus)
        KnowledgeFunctionalAudit.run(access,{cache},context,
            modelStatus={AndroidKnowledgeModel.Availability.AVAILABLE},
            modelDraft={_,_->AndroidKnowledgeModel.Result(AndroidKnowledgeModel.Outcome.GENERATED,
                KnowledgeModelDraft.Draft(listOf(KnowledgeModelDraft.Claim("Hypothesis",listOf("invented.record")))))},
            modelRank={_,_->AndroidKnowledgeModel.RankingResult(AndroidKnowledgeModel.Outcome.UNAVAILABLE)},
            guard={},publish={checks.add(it)})
        assertEquals(KnowledgeFunctionalAudit.Outcome.FAILED,checks.single{it.id=="ia-draft"}.outcome)
    }

}
