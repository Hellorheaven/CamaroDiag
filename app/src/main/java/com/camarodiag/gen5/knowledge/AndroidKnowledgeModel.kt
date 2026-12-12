package com.camarodiag.gen5.knowledge

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Optional system-provided Gemini Nano inference, with no cloud fallback.
 * A fresh model request contains only the minimized signed evidence packet.
 * No session caching, tools, function calling, telemetry or raw user prompt. */
internal object AndroidKnowledgeModel {
    enum class Availability { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE, ERROR }
    enum class Outcome { GENERATED, NO_EVIDENCE, UNAVAILABLE, FAILED }
    data class Result(val outcome:Outcome,val draft:KnowledgeModelDraft.Draft?=null)
    private val lock=Mutex()
    private fun availability(status:Int):Availability=when(status){
        FeatureStatus.AVAILABLE->Availability.AVAILABLE
        FeatureStatus.DOWNLOADABLE->Availability.DOWNLOADABLE
        FeatureStatus.DOWNLOADING->Availability.DOWNLOADING
        else->Availability.UNAVAILABLE
    }
    private suspend fun guard(assertCurrent:()->Unit){
        currentCoroutineContext().ensureActive()
        assertCurrent()
    }
    suspend fun status(assertCurrent:()->Unit):Availability=lock.withLock{
        try{
            withTimeoutOrNull(10000L){
                guard(assertCurrent)
                val model=Generation.getClient()
                try{availability(model.checkStatus()).also{guard(assertCurrent)}}finally{model.close()}
            }?:Availability.ERROR
        }catch(e:CancellationException){throw e}
        catch(_:Exception){Availability.ERROR}
        catch(_:LinkageError){Availability.UNAVAILABLE}
    }
    /** Explicit foreground request only; never invoked by a question or sync. */
    suspend fun download(assertCurrent:()->Unit,onProgress:(Long?)->Unit):Availability=lock.withLock{
        try{
            guard(assertCurrent)
            val model=Generation.getClient()
            try{
                if(availability(model.checkStatus())!=Availability.DOWNLOADABLE)return@withLock availability(model.checkStatus())
                withTimeoutOrNull(900000L){
                    guard(assertCurrent)
                    model.download().collect{state->
                        guard(assertCurrent)
                        when(state){
                            is DownloadStatus.DownloadProgress->onProgress(state.totalBytesDownloaded)
                            is DownloadStatus.DownloadFailed->error("Model download failed")
                            else->onProgress(null)
                        }
                    }
                    guard(assertCurrent)
                    availability(model.checkStatus())
                }?:Availability.ERROR
            }finally{model.close()}
        }catch(e:CancellationException){throw e}
        catch(_:Exception){Availability.ERROR}
        catch(_:LinkageError){Availability.UNAVAILABLE}
    }
    suspend fun draft(answer:KnowledgeChat.Result,french:Boolean,assertCurrent:()->Unit):Result{
        val packet=KnowledgeModelDraft.prepare(answer,french)?:return Result(Outcome.NO_EVIDENCE)
        return lock.withLock{
            try{
                withTimeoutOrNull(45000L){
                    guard(assertCurrent)
                    val model=Generation.getClient()
                    try{
                        if(availability(model.checkStatus())!=Availability.AVAILABLE)return@withTimeoutOrNull Result(Outcome.UNAVAILABLE)
                        guard(assertCurrent)
                        val response=model.generateContent(generateContentRequest(TextPart(packet.prompt())){
                            temperature=0.1f
                            candidateCount=1
                            maxOutputTokens=512
                        })
                        guard(assertCurrent)
                        val text=response.candidates.singleOrNull()?.text?:error("Invalid candidate")
                        val draft=KnowledgeModelDraft.validate(text,packet)
                        guard(assertCurrent)
                        Result(Outcome.GENERATED,draft)
                    }finally{model.close()}
                }?:Result(Outcome.FAILED)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){Result(Outcome.FAILED)}
            catch(_:LinkageError){Result(Outcome.UNAVAILABLE)}
        }
    }
}
