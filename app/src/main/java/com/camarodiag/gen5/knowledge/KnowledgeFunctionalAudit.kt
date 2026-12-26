package com.camarodiag.gen5.knowledge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Read-only part of the existing owner functional campaign. It deliberately
 * does not trigger a sync, download a model, change cache preferences, submit
 * a contribution, send vehicle identifiers or contact an external AI service.
 */
internal object KnowledgeFunctionalAudit {
    enum class Outcome { PASSED, FAILED, NOT_TESTED }
    data class Check(val id:String,val outcome:Outcome,val detail:String)

    suspend fun run(
        access:KnowledgeReleaseAccess,
        readCache:()->RemoteKnowledgeStore.Cached?,
        context:KnowledgeContext,
        modelStatus:suspend (()->Unit)->AndroidKnowledgeModel.Availability = { AndroidKnowledgeModel.status(it) },
        modelDraft:suspend (KnowledgeChat.Result,()->Unit)->AndroidKnowledgeModel.Result =
            { answer,guard -> AndroidKnowledgeModel.draft(answer,false,guard) },
        modelRank:suspend (KnowledgeChat.Result,()->Unit)->AndroidKnowledgeModel.RankingResult =
            { answer,guard -> AndroidKnowledgeModel.rank(answer,guard) },
        guard:()->Unit,
        publish:(Check)->Unit
    ) {
        fun active() {
            guard()
            access.assertAccount()
        }
        fun mark(id:String,outcome:Outcome,detail:String) {
            active()
            publish(Check(id,outcome,detail))
        }
        // A cache may be evicted or replaced during the documentary or model
        // operation. A stale decrypted object is not proof of the current cache.
        suspend fun requireCurrentCache(expected:RemoteKnowledgeStore.Cached) {
            val current=withContext(Dispatchers.IO) {
                val io=currentCoroutineContext()
                io.ensureActive();active()
                readCache().also { io.ensureActive();active() }
            }
            KnowledgeCacheSnapshot.requireInstalled(expected,current)
            active()
        }
        var verified:RemoteKnowledgeStore.Cached? = null
        try {
            val head=withContext(Dispatchers.IO) {
                val io=currentCoroutineContext()
                io.ensureActive();guard();access.assertAccount()
                access.readHead().also { io.ensureActive();guard();access.assertAccount() }
            }
            mark("ia-head",Outcome.PASSED,"Signed release sequence=${head.sequence}; revision=${head.revision}")
            try {
                val cache=withContext(Dispatchers.IO) {
                    val io=currentCoroutineContext()
                    io.ensureActive();guard();access.assertAccount()
                    readCache().also { io.ensureActive();guard();access.assertAccount() }
                }
                if(cache==null) mark("ia-cache",Outcome.NOT_TESTED,"No installed cache; no automatic download")
                else {
                    KnowledgeReleaseVerifier.checkProgress(head,cache.sequence,cache.manifestHash)
                    if(cache.sequence!=head.sequence||cache.corpus==null)
                        mark("ia-cache",Outcome.NOT_TESTED,"Cache older or evicted; local=${cache.sequence}; remote=${head.sequence}")
                    else {
                        require(cache.corpus.revision==head.revision)
                        verified=cache
                        mark("ia-cache",Outcome.PASSED,"Authenticated local cache matches signed release; revision=${head.revision}")
                    }
                }
            } catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){mark("ia-cache",Outcome.FAILED,error.javaClass.simpleName)}
        } catch(cancelled:CancellationException){throw cancelled}
        catch(error:Exception){mark("ia-head",Outcome.FAILED,error.javaClass.simpleName)}

        var answer:KnowledgeChat.Result?=null
        verified?.let { snapshot ->
            val corpus=requireNotNull(snapshot.corpus)
            try {
                // A fixed documentary query, never a claim about a real DTC.
                requireCurrentCache(snapshot)
                val result=withContext(Dispatchers.Default) {
                    active()
                    KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("P0300"),null)
                }
                requireCurrentCache(snapshot)
                require(result.intent==KnowledgeChat.Intent.DIAGNOSE &&
                    result.queryCodes==setOf("P0300") &&
                    result.hits.none { it.conditionMet || it.matchedDtcs.isNotEmpty() })
                answer=result.takeIf { it.hits.isNotEmpty() && it.sources.isNotEmpty() }
                mark("ia-documentary",if(answer!=null)Outcome.PASSED else Outcome.NOT_TESTED,
                    "Fixed documentary P0300 query; hits=${result.hits.size}; sources=${result.sources.size}; no physical DTC assertion")
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){mark("ia-documentary",Outcome.FAILED,error.javaClass.simpleName)}
        }
        active()
        val status=try{modelStatus(::active)}catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){AndroidKnowledgeModel.Availability.ERROR}
        mark("ia-model",when(status){
            AndroidKnowledgeModel.Availability.AVAILABLE->Outcome.PASSED
            AndroidKnowledgeModel.Availability.ERROR->Outcome.FAILED
            else->Outcome.NOT_TESTED
        },"On-device model status=$status; no download")
        val evidence=answer
        if(status==AndroidKnowledgeModel.Availability.AVAILABLE && evidence!=null) {
            try {
                val snapshot=requireNotNull(verified)
                requireCurrentCache(snapshot)
                val draft=modelDraft(evidence,::active)
                requireCurrentCache(snapshot)
                val outcome=when(draft.outcome){
                    AndroidKnowledgeModel.Outcome.GENERATED-> {
                        require(draft.draft!=null && !draft.draft.executionAuthorized &&
                            !draft.draft.publicationAuthorized && draft.draft.requiresIndependentVerification)
                        KnowledgeModelDraft.requireValid(draft.draft,requireNotNull(KnowledgeModelDraft.prepare(evidence,false)))
                        Outcome.PASSED
                    }
                    AndroidKnowledgeModel.Outcome.FAILED->Outcome.FAILED
                    else->Outcome.NOT_TESTED
                }
                mark("ia-draft",outcome,"Local documentary draft outcome=${draft.outcome}; independent verification required")
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){mark("ia-draft",Outcome.FAILED,error.javaClass.simpleName)}
            // Ranking is an independent feature. Verify it preserves every
            // original hit, mandatory check and citation, not only model status.
            try {
                val snapshot=requireNotNull(verified)
                requireCurrentCache(snapshot)
                val ranking=modelRank(evidence,::active)
                requireCurrentCache(snapshot)
                val outcome=when(ranking.outcome){
                    AndroidKnowledgeModel.Outcome.GENERATED-> {
                        val selection=requireNotNull(ranking.selection)
                        require(!selection.executionAuthorized&&!selection.publicationAuthorized)
                        requireNotNull(KnowledgeModelRanking.prepare(evidence))
                        val ranked=KnowledgeModelRanking.apply(evidence,selection)
                        require(ranked.hits.size==evidence.hits.size &&
                            ranked.hits.toSet()==evidence.hits.toSet() &&
                            ranked.copy(hits=evidence.hits)==evidence)
                        Outcome.PASSED
                    }
                    AndroidKnowledgeModel.Outcome.FAILED->Outcome.FAILED
                    else->Outcome.NOT_TESTED
                }
                mark("ia-ranking",outcome,"Local documentary ranking outcome=${ranking.outcome}; original evidence retained")
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){mark("ia-ranking",Outcome.FAILED,error.javaClass.simpleName)}
        }
    }
    /**
     * Read-only community service verification, independent of the installed
     * model and cache. Export only aggregate results, never contribution IDs,
     * observations, DTCs, tokens or personal data.
     */
    suspend fun runCommunity(
        access:KnowledgeReleaseAccess,
        readPermission:(()->CommunityPermission)?,
        readReviews:(()->CommunityReviewPage)?,
        guard:()->Unit,
        publish:(Check)->Unit
    ) {
        fun active(){guard();access.assertAccount()}
        suspend fun mark(id:String,outcome:Outcome,detail:String){
            currentCoroutineContext().ensureActive();active()
            publish(Check(id,outcome,detail))
        }
        if(readPermission==null||readReviews==null){
            mark("ia-community-access",Outcome.NOT_TESTED,"Community service not configured")
            mark("ia-community-reviews",Outcome.NOT_TESTED,"Community service not configured")
            return
        }
        try {
            withContext(Dispatchers.IO){
                val io=currentCoroutineContext()
                io.ensureActive();active()
                val permission=readPermission()
                io.ensureActive();active()
                require(permission.revision>=0 && permission.cancellationPending>=0)
            }
            mark("ia-community-access",Outcome.PASSED,"Authenticated participation status; no preference changed")
        }catch(cancelled:CancellationException){throw cancelled}
        catch(error:Exception){
            mark("ia-community-access",Outcome.FAILED,error.javaClass.simpleName)
            mark("ia-community-reviews",Outcome.NOT_TESTED,"Community access not verified")
            return
        }
        try {
            val count=withContext(Dispatchers.IO){
                val io=currentCoroutineContext()
                io.ensureActive();active()
                val page=readReviews()
                io.ensureActive();active()
                require(page.rows.size<=50 && page.rows.map{it.id}.distinct().size==page.rows.size)
                require(page.nextOffset==null || (page.rows.size==50 && page.nextOffset==50))
                page.rows.size
            }
            mark("ia-community-reviews",Outcome.PASSED,"Review page validated; count=$count; no detail read or contribution sent")
        }catch(cancelled:CancellationException){throw cancelled}
        catch(error:Exception){mark("ia-community-reviews",Outcome.FAILED,error.javaClass.simpleName)}
    }

}
