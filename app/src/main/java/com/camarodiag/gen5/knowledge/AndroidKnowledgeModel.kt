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
 * No session caching, tools, function calling, application telemetry or user prompt. */
internal object AndroidKnowledgeModel {
    enum class Availability { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE, ERROR }
    enum class Outcome { GENERATED, NO_EVIDENCE, UNAVAILABLE, FAILED }
    data class Result(val outcome:Outcome,val draft:KnowledgeModelDraft.Draft?=null)
    data class RankingResult(val outcome:Outcome,val selection:KnowledgeModelRanking.Selection?=null)

    data class ScanReviewResult(val outcome:Outcome,val checks:List<KnowledgeScanModel.Check> = emptyList())

    /** Trusted on-device backend only; no external model or URL input. */
    interface Backend {
        suspend fun status(guard:suspend ()->Unit):Availability
        suspend fun download(guard:suspend ()->Unit,onProgress:(Long?)->Unit):Availability
        /** null means device/model unavailable, not an empty generated answer. */
        suspend fun generate(prompt:String,guard:suspend ()->Unit):String?
    }

    /** Separates admission, bounded inference and fail-closed output validation
     * from the system API so the whole flow is testable without a real model. */
    class Runner(private val backend:Backend,private val generationTimeoutMs:Long=45000L){
        init { require(generationTimeoutMs in 1..120000L) }
        private val lock=Mutex()
        private suspend fun guard(assertCurrent:()->Unit){
            currentCoroutineContext().ensureActive()
            assertCurrent()
        }
        suspend fun status(assertCurrent:()->Unit):Availability{
            return try{
                withTimeoutOrNull(10000L){
                    lock.withLock{
                        guard(assertCurrent)
                        backend.status{guard(assertCurrent)}.also{guard(assertCurrent)}
                    }
                }?:Availability.ERROR
            }catch(e:CancellationException){throw e}
            catch(_:Exception){Availability.ERROR}
            catch(_:LinkageError){Availability.UNAVAILABLE}
        }
        suspend fun download(assertCurrent:()->Unit,onProgress:(Long?)->Unit):Availability{
            return try{
                withTimeoutOrNull(900000L){
                    lock.withLock{
                        guard(assertCurrent)
                        backend.download({guard(assertCurrent)}) { progress ->
                            assertCurrent()
                            onProgress(progress)
                        }.also{guard(assertCurrent)}
                    }
                }?:Availability.ERROR
            }catch(e:CancellationException){throw e}
            catch(_:Exception){Availability.ERROR}
            catch(_:LinkageError){Availability.UNAVAILABLE}
        }
        suspend fun rank(answer:KnowledgeChat.Result,assertCurrent:()->Unit):RankingResult{
            guard(assertCurrent)
            return try{
                val packet=KnowledgeModelRanking.prepare(answer)?:return RankingResult(Outcome.NO_EVIDENCE)
                withTimeoutOrNull(generationTimeoutMs){
                    lock.withLock{
                        guard(assertCurrent)
                        val raw=backend.generate(packet.prompt()){guard(assertCurrent)}
                        guard(assertCurrent)
                        if(raw==null)return@withLock RankingResult(Outcome.UNAVAILABLE)
                        val selection=KnowledgeModelRanking.validate(raw,packet)
                        guard(assertCurrent)
                        RankingResult(Outcome.GENERATED,selection)
                    }
                }?:RankingResult(Outcome.FAILED)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){RankingResult(Outcome.FAILED)}
            catch(_:LinkageError){RankingResult(Outcome.UNAVAILABLE)}
        }
        suspend fun reviewScan(group:KnowledgeScanGroup,context:KnowledgeScanContext,hits:List<KnowledgeHit>,assertCurrent:()->Unit):ScanReviewResult{
            return review({KnowledgeScanModel.prepare(group,context,hits)},assertCurrent)
        }
        suspend fun reviewComparison(result:KnowledgeScanComparison.Result,assertCurrent:()->Unit):ScanReviewResult=
            review({KnowledgeScanModel.prepareComparison(result)},assertCurrent)
        suspend fun reviewGdsHistory(
        first:com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.Preview,
        second:com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.Preview,
        assertCurrent:()->Unit
    )=runner.reviewGdsHistory(first,second,assertCurrent)
    suspend fun reviewFuelComparison(pair:com.camarodiag.gen5.data.obd.Lfx2012FuelSessionHistory.EndpointComparison,
            assertCurrent:()->Unit):ScanReviewResult =
            review({KnowledgeScanModel.prepareFuelComparison(pair)},assertCurrent)
        suspend fun reviewGdsHistory(
            first:com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.Preview,
            second:com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.Preview,
            assertCurrent:()->Unit
        ):ScanReviewResult =
            review({KnowledgeScanModel.prepareGdsHistoryComparison(first,second)},assertCurrent)
        private suspend fun review(prepare:()->KnowledgeScanModel.Packet?,assertCurrent:()->Unit):ScanReviewResult{
            guard(assertCurrent)
            return try{
                val packet=prepare()?:return ScanReviewResult(Outcome.NO_EVIDENCE)
                withTimeoutOrNull(generationTimeoutMs){
                    lock.withLock{
                        guard(assertCurrent)
                        val raw=backend.generate(packet.prompt()){guard(assertCurrent)}
                        guard(assertCurrent)
                        if(raw==null)return@withLock ScanReviewResult(Outcome.UNAVAILABLE)
                        val checks=KnowledgeScanModel.validate(raw,packet)
                        guard(assertCurrent)
                        ScanReviewResult(Outcome.GENERATED,checks)
                    }
                }?:ScanReviewResult(Outcome.FAILED)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){ScanReviewResult(Outcome.FAILED)}
            catch(_:LinkageError){ScanReviewResult(Outcome.UNAVAILABLE)}
        }
        suspend fun draft(answer:KnowledgeChat.Result,french:Boolean,assertCurrent:()->Unit):Result{
            guard(assertCurrent)
            return try{
                val packet=KnowledgeModelDraft.prepare(answer,french)?:return Result(Outcome.NO_EVIDENCE)
                withTimeoutOrNull(generationTimeoutMs){
                    lock.withLock{
                        guard(assertCurrent)
                        val text=backend.generate(packet.prompt()){guard(assertCurrent)}
                        guard(assertCurrent)
                        if(text==null)return@withLock Result(Outcome.UNAVAILABLE)
                        val draft=KnowledgeModelDraft.validate(text,packet)
                        guard(assertCurrent)
                        Result(Outcome.GENERATED,draft)
                    }
                }?:Result(Outcome.FAILED)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){Result(Outcome.FAILED)}
            catch(_:LinkageError){Result(Outcome.UNAVAILABLE)}
        }
    }

    private fun availability(status:Int):Availability=when(status){
        FeatureStatus.AVAILABLE->Availability.AVAILABLE
        FeatureStatus.DOWNLOADABLE->Availability.DOWNLOADABLE
        FeatureStatus.DOWNLOADING->Availability.DOWNLOADING
        else->Availability.UNAVAILABLE
    }

    private const val OUTPUT_TOKENS=512
    // Use the active device limit, not a guessed Gemini generation or phone model.
    internal fun fitsContext(inputTokens:Int,limit:Int):Boolean =
        inputTokens>0 && limit>OUTPUT_TOKENS && inputTokens<=limit-OUTPUT_TOKENS

    private object Aicore:Backend{
        override suspend fun status(guard:suspend ()->Unit):Availability{
            guard()
            val model=Generation.getClient()
            try{return availability(model.checkStatus()).also{guard()}}
            finally{model.close()}
        }
        override suspend fun download(guard:suspend ()->Unit,onProgress:(Long?)->Unit):Availability{
            guard()
            val model=Generation.getClient()
            try{
                val status=availability(model.checkStatus())
                if(status!=Availability.DOWNLOADABLE)return status
                guard()
                model.download().collect{state->
                    guard()
                    when(state){
                        is DownloadStatus.DownloadProgress->onProgress(state.totalBytesDownloaded)
                        is DownloadStatus.DownloadFailed->error("Model download failed")
                        else->onProgress(null)
                    }
                }
                guard()
                return availability(model.checkStatus())
            }finally{model.close()}
        }
        override suspend fun generate(prompt:String,guard:suspend ()->Unit):String?{
            guard()
            val model=Generation.getClient()
            try{
                if(availability(model.checkStatus())!=Availability.AVAILABLE)return null
                guard()
                val request=generateContentRequest(TextPart(prompt)){
                    temperature=0.1f
                    candidateCount=1
                    maxOutputTokens=OUTPUT_TOKENS
                }
                val limit=model.getTokenLimit()
                guard()
                val inputTokens=model.countTokens(request).totalTokens
                guard()
                // No silent truncation: it could remove an evidence reference.
                require(fitsContext(inputTokens,limit)) { "Local context budget exceeded" }
                val response=model.generateContent(request)
                guard()
                return response.candidates.singleOrNull()?.text?:error("Invalid candidate")
            }finally{model.close()}
        }
    }
    private val runner=Runner(Aicore)
    suspend fun status(assertCurrent:()->Unit)=runner.status(assertCurrent)
    suspend fun download(assertCurrent:()->Unit,onProgress:(Long?)->Unit)=runner.download(assertCurrent,onProgress)
    suspend fun draft(answer:KnowledgeChat.Result,french:Boolean,assertCurrent:()->Unit)=runner.draft(answer,french,assertCurrent)
    suspend fun rank(answer:KnowledgeChat.Result,assertCurrent:()->Unit)=runner.rank(answer,assertCurrent)
    suspend fun reviewScan(group:KnowledgeScanGroup,context:KnowledgeScanContext,hits:List<KnowledgeHit>,assertCurrent:()->Unit)=runner.reviewScan(group,context,hits,assertCurrent)
    suspend fun reviewComparison(result:KnowledgeScanComparison.Result,assertCurrent:()->Unit)=runner.reviewComparison(result,assertCurrent)
    suspend fun reviewFuelComparison(pair:com.camarodiag.gen5.data.obd.Lfx2012FuelSessionHistory.EndpointComparison,
        assertCurrent:()->Unit)=runner.reviewFuelComparison(pair,assertCurrent)
}
