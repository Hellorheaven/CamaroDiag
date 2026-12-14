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
        guard:()->Unit,
        publish:(Check)->Unit
    ) {
        fun mark(id:String,outcome:Outcome,detail:String) {
            guard()
            publish(Check(id,outcome,detail))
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
        verified?.corpus?.let { corpus ->
            try {
                // A fixed documentary query, never a claim about a real DTC.
                val result=withContext(Dispatchers.Default) {
                    guard()
                    KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("P0300"),null)
                }
                guard()
                require(result.intent==KnowledgeChat.Intent.DIAGNOSE &&
                    result.queryCodes==setOf("P0300") &&
                    result.hits.none { it.conditionMet || it.matchedDtcs.isNotEmpty() })
                answer=result
                mark("ia-documentary",Outcome.PASSED,
                    "Fixed documentary P0300 query; hits=${result.hits.size}; sources=${result.sources.size}; no physical DTC assertion")
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){mark("ia-documentary",Outcome.FAILED,error.javaClass.simpleName)}
        }
        guard()
        val status=try{modelStatus(guard)}catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){AndroidKnowledgeModel.Availability.ERROR}
        mark("ia-model",when(status){
            AndroidKnowledgeModel.Availability.AVAILABLE->Outcome.PASSED
            AndroidKnowledgeModel.Availability.ERROR->Outcome.FAILED
            else->Outcome.NOT_TESTED
        },"On-device model status=$status; no download")
        val evidence=answer
        if(status==AndroidKnowledgeModel.Availability.AVAILABLE && evidence!=null) {
            try {
                val draft=modelDraft(evidence,guard)
                guard()
                val outcome=when(draft.outcome){
                    AndroidKnowledgeModel.Outcome.GENERATED-> {
                        require(draft.draft!=null && !draft.draft.executionAuthorized &&
                            !draft.draft.publicationAuthorized && draft.draft.requiresIndependentVerification)
                        Outcome.PASSED
                    }
                    AndroidKnowledgeModel.Outcome.FAILED->Outcome.FAILED
                    else->Outcome.NOT_TESTED
                }
                mark("ia-draft",outcome,"Local documentary draft outcome=${draft.outcome}; independent verification required")
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){mark("ia-draft",Outcome.FAILED,error.javaClass.simpleName)}
        }
    }
}
