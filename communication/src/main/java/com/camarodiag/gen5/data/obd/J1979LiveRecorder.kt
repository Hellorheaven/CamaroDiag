package com.camarodiag.gen5.data.obd

import com.camarodiag.connectors.J1979CampaignSemantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import java.util.Locale

/** Selected physical classic CAN channel, not a functional broadcast.
 * The numeric PID catalog is derived from the shared application decoder. */
data class J1979LiveTarget(val protocol: Int, val responseId: Int, val vin: String) {
    val legacy: Boolean get() = protocol in 1..5
    val requestId: Int? get() = when {
        protocol in setOf(6,8) && responseId in 0x7E8..0x7EF -> responseId-8
        protocol in setOf(7,9) && responseId and 0x1FFFFF00 == 0x18DAF100 &&
            responseId in 0..0x1FFFFFFF && responseId and 255 < 0xF0 ->
                0x18DA00F1 or ((responseId and 255) shl 8)
        else -> null
    }
    val extended: Boolean get() = protocol in setOf(7,9)
    val valid: Boolean get() = (if(legacy)responseId in 1..254&&responseId!=0xF1 else requestId!=null) &&
        vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))
    fun idHex(id: Int) = id.toString(16).uppercase(Locale.ROOT).padStart(if(legacy)2 else if(extended)8 else 3,'0')
}

data class J1979LivePlan(val target: J1979LiveTarget, val pids: List<Int>,
    val cycles: Int = 30, val intervalMs: Long = 1000, val budgetMs: Long = 180000, val rawOnly: Boolean = false) {
    val valid: Boolean get() = target.valid && pids.size in 1..32 && pids.distinct().size == pids.size &&
        pids.all { if(rawOnly) J1979LiveRecorder.rawPid(it) else if(target.legacy) J1979LiveRecorder.legacyNumericPid(it) else J1979LiveRecorder.numericPid(it) } && cycles in 1..1000 && cycles*pids.size <= 10000 &&
        intervalMs in 100..60000 && budgetMs in 1..600000
}
data class J1979LiveValue(val name: String,val number: Double,val unit: String)
data class J1979LiveObservation(val phase: String,val cycle: Int?,val pid: Int?,
    val requestHex: String,val responseHex: String?,val rawAdapterResponse: String?,
    val startedElapsedMs: Long,val elapsedMs: Long,val durationMs: Long,
    val status: String,val detail: String?,val value: J1979LiveValue?,
    val multiSignals: List<ObdJ1979MultiSignal.Signal>? = null)
data class J1979LivePage(val base: Int,val supportedIds: List<Int>,val hasNextPage: Boolean)
data class J1979LiveSummary(val pid: Int,val name: String?,val unit: String?,val attempted: Int,
    val statusCounts: Map<String,Int>,val minimum: Double?,val maximum: Double?,val mean: Double?,
    val lastVerifiedValue: Double?,val lastVerifiedElapsedMs: Long?)
data class J1979LiveChannelSummary(val pid:Int,val name:String,val unit:String,val count:Int,
    val attempted:Int,val missing:Int,val minimum:Double,val maximum:Double,val mean:Double,
    val lastVerifiedValue:Double,val lastVerifiedElapsedMs:Long)
data class J1979LiveReport(val plan: J1979LivePlan,val observedVin: String?,val observedProtocol: Int?,
    val protocolResponse: String?,val advertisedPids: List<Int>,val inventoryPages: List<J1979LivePage>,
    val inventoryComplete: Boolean,val completedCycles: Int,val admission: List<J1979LiveObservation>,
    val observations: List<J1979LiveObservation>,val summaries: List<J1979LiveSummary>,
    val completed: Boolean,val stopReason: String?,val durationMs: Long,
    val legacyExchanges: List<LegacyLiveExchange> = emptyList(),
    val multiSignalSummary: List<J1979LiveChannelSummary> = emptyList(),
    val scalingConfiguration: List<ObdJ1979ScalingContext.Configuration>? = null,
    val trimLayout:ObdJ1979OperatingContext.Layout?=null) {
    val physicallyAddressed get() = !plan.target.legacy
    val scope get() = if(physicallyAddressed)"PHYSICAL_SELECTED_ECU_LIVE" else "FUNCTIONAL_SELECTED_RESPONSE_LIVE"
    val physicalVehicleVerified get() = false
    val wholeVehicleCoverageVerified get() = false
    val vinMatch: String get() = when {
        observedVin == null -> "UNVERIFIED"
        observedVin == plan.target.vin -> "MATCH"
        else -> "MISMATCH"
    }
}
internal object J1979LiveRecorder {
    data class Reply(val payload: ByteArray?,val raw: String?)
    private class EvidenceBoundExceeded : RuntimeException()
    private class DeadlineExpired : RuntimeException()
    private const val MAX_PROTOCOL_TEXT=4096
    private const val MAX_APPLICATION_BYTES=4095
    private const val MAX_NORMAL_RAW_CHARS=16*1024
    private const val MAX_RAW_CAPTURE_CHARS=256*1024
    private const val MAX_RETAINED_BYTES=16*1024*1024
    private fun hex(bytes: ByteArray) = ElmJ1979EvapTest.hex(bytes)
    private fun hex(n: Int) = ElmJ1979EvapTest.hex(n,2)
    fun rawPid(pid: Int): Boolean = pid in 1..255 && pid%32!=0
    fun numericPid(pid: Int): Boolean {
        if(pid !in 1..255 || pid%32==0)return false
        if(ObdJ1979MultiSignal.width(pid)!=null||ObdJ1979OperatingContext.isTrim(pid))return true
        val request="01"+hex(pid)
        return listOf(1,2,4).any { width ->
            J1979CampaignSemantics.decodePositive(request,"41"+hex(pid)+"00".repeat(width))?.measurement()!=null
        }
    }
    fun legacyNumericPid(pid:Int):Boolean=numericPid(pid)&&(ObdJ1979MultiSignal.width(pid)?:0)<=5
    fun allowed(request: ByteArray, rawPlan: J1979LivePlan? = null) = request.contentEquals(byteArrayOf(9,2)) ||
        request.size==2 && request[0]==1.toByte() &&
        ((request[1].toInt() and 255)%32==0 || (request[1].toInt() and 255)==0x1D || ObdJ1979ScalingContext.isConfiguration(request[1].toInt() and 255) || numericPid(request[1].toInt() and 255) ||
            (rawPlan?.rawOnly==true && (request[1].toInt() and 255) in rawPlan.pids))
    private class ChannelAccumulator(private val first:ObdJ1979MultiSignal.Signal) {
        private var count=0
        private var minimum=0.0
        private var maximum=0.0
        private var mean=0.0
        private var last=0.0
        private var lastTime=0L
        fun append(signal:ObdJ1979MultiSignal.Signal,elapsed:Long){
            require(signal.unit==first.unit&&signal.number.isFinite())
            val value=signal.number
            count++
            minimum=if(count==1)value else minOf(minimum,value)
            maximum=if(count==1)value else maxOf(maximum,value)
            mean=if(count==1)value else mean+(value-mean)/count
            last=value;lastTime=elapsed
        }
        fun snapshot(attempts:Int)=J1979LiveChannelSummary(first.pid,first.name,first.unit,
            count,attempts,attempts-count,minimum,maximum,mean,last,lastTime)
    }
    private class Accumulator(private val pid: Int) {
        private val counts=linkedMapOf<String,Int>()
        private var name: String?=null
        private var unit: String?=null
        private var min: Double?=null
        private var max: Double?=null
        private var mean: Double?=null
        private var last: Double?=null
        private var time: Long?=null
        fun append(row: J1979LiveObservation) {
            counts[row.status]=(counts[row.status]?:0)+1
            if(row.status!="PASSED")return
            val value=row.value?:return
            require(value.number.isFinite())
            name=value.name;unit=value.unit
            min=min?.let { minOf(it,value.number) }?:value.number
            max=max?.let { maxOf(it,value.number) }?:value.number
            mean=mean?.let { it+(value.number-it)/counts.getValue("PASSED") }?:value.number
            last=value.number;time=row.elapsedMs
        }
        fun snapshot()=J1979LiveSummary(pid,name,unit,counts.values.sum(),counts.toMap(),
            min,max,mean,last,time)
    }

    suspend fun run(requested: J1979LivePlan,exchange: suspend (ByteArray,Long)->Reply,
        verifyProtocol: suspend (Long)->String,requireCurrent: ()->Unit,
        onSample: (J1979LiveObservation)->Unit={},
        clock: ()->Long={System.nanoTime()/1000000},
        sleep: suspend (Long)->Unit={delay(it)},
        requestTimeout: (ByteArray)->Long={2500}): J1979LiveReport {
        val plan=requested.copy(pids=requested.pids.toList())
        require(plan.valid)
        val start=clock()
        var previousTick=start
        var clockRegressed=false
        var lastElapsed=0L
        fun elapsed():Long {
            val tick=clock()
            val duration=tick-start
            if(clockRegressed||tick<previousTick||duration<0L||duration>3600000L){
                clockRegressed=true
                return lastElapsed
            }
            previousTick=tick
            lastElapsed=duration
            return duration
        }
        fun remaining():Long {
            val spent=elapsed()
            return if(clockRegressed||spent>=plan.budgetMs)0 else plan.budgetMs-spent
        }
        fun budgetReason()=if(clockRegressed)"CLOCK_REGRESSED"else "BUDGET_EXHAUSTED"
        val admission=mutableListOf<J1979LiveObservation>()
        val rows=mutableListOf<J1979LiveObservation>()
        val pages=mutableListOf<J1979LivePage>()
        val advertised=sortedSetOf<Int>()
        val stats=plan.pids.associateWith { Accumulator(it) }
        val channels=mutableMapOf<Pair<Int,String>,ChannelAccumulator>()
        var vin: String?=null
        var observedProtocol: Int?=null
        var protocolRaw: String?=null
        var lastIdentity: Long?=null
        var stop: String?=null
        var completeInventory=false
        val requiredConfigs=if(plan.rawOnly) emptyList() else plan.pids.mapNotNull(ObdJ1979ScalingContext::dependency).distinct().sorted()
        var scaling:ObdJ1979ScalingContext.Context?=null
        val needsTrim=!plan.rawOnly&&plan.pids.any(ObdJ1979OperatingContext::isTrim)
        var layout:ObdJ1979OperatingContext.Layout?=null
        fun buildLayout()=ObdJ1979OperatingContext.resolveLayout(admission.map {
            ObdJ1979OperatingContext.Observation(it.requestHex,it.responseHex,it.status)
        })
        fun buildScaling()=ObdJ1979ScalingContext.build(admission.map {
            ObdJ1979ScalingContext.Observation(it.requestHex,it.responseHex,it.status)
        })
        var cycles=0
        var payloadBytes=0L
        var transcriptChars=0L
        suspend fun active(): Boolean {
            if(stop!=null)return false
            currentCoroutineContext().ensureActive()
            requireCurrent()
            if(remaining()<=0){stop=budgetReason();return false}
            return true
        }
        suspend fun query(request: ByteArray,phase: String,cycle: Int?=null,pid: Int?=null):
            Pair<J1979LiveObservation,J1979CampaignSemantics.Step?>? {
            if(!active())return null
            check(allowed(request,plan))
            val begun=elapsed()
            val command=hex(request)
            var reply: Reply?=null
            var response: String?=null
            var evidence: J1979CampaignSemantics.Step?=null
            var value: J1979LiveValue?=null
            var multi: List<ObdJ1979MultiSignal.Signal>?=null
            var status="NOT_TESTED"
            var detail: String?=null
            try {
                val limit=requestTimeout(request)
                require(limit in 1..30000)
                currentCoroutineContext().ensureActive()
                requireCurrent()
                val sentAt=elapsed()
                val allowance=plan.budgetMs-sentAt
                if(clockRegressed||allowance<=0)throw DeadlineExpired()
                val timeout=minOf(limit,allowance)
                val incoming=exchange(request,timeout)
                val size=incoming.payload?.size?:0
                val chars=incoming.raw?.length?:0
                if(size>MAX_APPLICATION_BYTES ||
                    chars>(if(plan.rawOnly)MAX_RAW_CAPTURE_CHARS else MAX_NORMAL_RAW_CHARS) ||
                    payloadBytes+size>MAX_RETAINED_BYTES ||
                    transcriptChars+chars>MAX_RETAINED_BYTES)
                    throw EvidenceBoundExceeded()
                payloadBytes+=size
                transcriptChars+=chars
                reply=incoming
                // Empty adapter payloads are invalid, not received PDUs.
                // Keep the original adapter transcript in reply.raw.
                response=reply.payload?.takeIf { it.isNotEmpty() }?.let(::hex)
                currentCoroutineContext().ensureActive()
                requireCurrent()
                val receivedAt=elapsed()
                if(clockRegressed){stop=budgetReason();detail=stop}
                else if(receivedAt>=plan.budgetMs||receivedAt-sentAt>=timeout){
                    stop=if(receivedAt>=plan.budgetMs)"BUDGET_EXHAUSTED"else "EXCHANGE_DEADLINE_EXCEEDED"
                    detail="LATE_RESPONSE"
                }
                else if(reply.payload?.isEmpty()==true){
                    status="FAILED";stop="INVALID_APPLICATION_RESPONSE";detail=stop
                }
                else if(response==null){status="TIMEOUT";detail="NO_DATA"}
                else if(reply.payload?.let { p ->
                    p.size==3 && p[0]==0x7F.toByte() && p[1]==request[0] &&
                        p[2]==0x78.toByte()
                }==true) {
                    // An ELM response-pending NRC is not the final ECU answer.
                    // Do not advance to another PID or send a new transaction.
                    stop="PENDING_WITHOUT_FINAL_RESPONSE"
                    status="NOT_TESTED"
                    detail=stop
                }
                else if(plan.rawOnly&&phase=="SAMPLE"){
                    val p=requireNotNull(reply.payload)
                    val max=if(plan.target.legacy)7 else 4095
                    val b=p.map { it.toInt() and 255 }
                    if(b.size==3&&b[0]==0x7F&&b[1]==1&&b[2] !in setOf(0,0x78)){
                        status="NEGATIVE";detail="NRC_"+hex(b[2])
                    }else if(b.size in 3..max&&b[0]==0x41&&b[1]==pid){
                        status="RAW";detail="RAW_UNINTERPRETED"
                    }else{
                        status="FAILED";stop="INVALID_APPLICATION_RESPONSE";detail=stop
                    }
                }
                else {
                    val raw=response
                    evidence=J1979CampaignSemantics.decodePositive(command,raw)
                        ?:J1979CampaignSemantics.decodeObservation(command,raw,"RAW")
                        ?:J1979CampaignSemantics.decodeObservation(command,raw,"NEGATIVE")
                    if(evidence==null){
                        status="FAILED";stop="INVALID_APPLICATION_RESPONSE";detail=stop
                    }else {
                        status=evidence.status
                        if(status=="NEGATIVE")detail="NRC_"+hex(requireNotNull(evidence.negativeResponseCode()))
                        if(phase=="SCALING"&&status in setOf("RAW","PASSED")&&
                            !ObdJ1979ScalingContext.validConfiguration(request[1].toInt() and 255,
                                requireNotNull(reply.payload).drop(2).map { it.toInt() and 255 })){
                            status="FAILED";stop="INVALID_APPLICATION_RESPONSE";detail=stop;evidence=null
                        }else if(phase=="SAMPLE"&&status in setOf("RAW","PASSED")&&
                            pid!=null&&ObdJ1979OperatingContext.isTrim(pid)){
                            multi=ObdJ1979OperatingContext.liveSignals(command,raw,layout?:buildLayout())
                            if(multi==null){status="FAILED";stop="INVALID_MEASUREMENT";detail=stop;evidence=null}
                            else if(multi.size<raw.length/2-2)detail="UPPER_BANK_UNVERIFIED"
                        }else if(phase=="SAMPLE"&&status in setOf("RAW","PASSED")&&
                            pid!=null&&ObdJ1979MultiSignal.width(pid)!=null){
                            // Numeric signals must not hide a malformed categorical
                            // part of the same PDU. Raw-only recording is separate.
                            val data=raw.drop(4).chunked(2).map { it.toInt(16) }
                            multi=if(SafeObdRequestPolicy.acceptsMode01Data(pid,data))
                                ObdJ1979MultiSignal.decodeResponse(command,raw) else null
                            if(multi==null){
                                status="FAILED";stop="INVALID_MEASUREMENT";detail=stop;evidence=null
                            }else if(scaling!=null&&ObdJ1979ScalingContext.dependency(pid)!=null){
                                val contextual=scaling?.decode(command,raw)
                                if(contextual==null||contextual.signals.size!=multi.size||contextual.signals.any { it.number==null }){
                                    status="FAILED";stop="SCALING_UNVERIFIED";detail=stop;evidence=null;multi=null
                                }else multi=multi.zip(contextual.signals).map { (signal,scaled)->signal.copy(number=requireNotNull(scaled.number)) }
                            }
                        }else if(phase=="SAMPLE"&&status=="PASSED"){
                            val m=evidence.measurement()
                            if(m==null||m.pid!=pid||m.mode!=1||!m.number.isFinite()){
                                status="FAILED";stop="INVALID_MEASUREMENT";detail=stop;evidence=null
                            }else {
                                val number=if(scaling!=null&&ObdJ1979ScalingContext.dependency(m.pid)!=null)
                                    scaling?.decode(command,raw)?.signals?.singleOrNull()?.number else m.number
                                if(number==null){status="FAILED";stop="SCALING_UNVERIFIED";detail=stop;evidence=null}
                                else value=J1979LiveValue(m.name,number,m.unit)
                            }
                        }
                    }
                }
            }catch(_:CancellationException){
                stop="CANCELLED";detail=stop;evidence=null;value=null;multi=null;status="NOT_TESTED"
            }catch(_:DeadlineExpired){
                stop=budgetReason();detail=stop;evidence=null;value=null;multi=null;status="NOT_TESTED"
            }catch(_:EvidenceBoundExceeded){
                stop="EVIDENCE_LIMIT";detail=stop
                reply=null;response=null;evidence=null;value=null;multi=null;status="FAILED"
            }catch(e:Exception){
                stop="TRANSPORT_OR_CONTEXT_ERROR";detail=e.javaClass.simpleName
                evidence=null;value=null;multi=null;status="FAILED"
            }
            val end=elapsed()
            if(clockRegressed){
                stop="CLOCK_REGRESSED"
                detail=stop
                evidence=null
                value=null
                multi=null
                reply=null
                response=null
                status="FAILED"
            }
            val row=J1979LiveObservation(phase,cycle,pid,command,response,reply?.raw,begun,end,
                (end-begun).coerceAtLeast(0),status,detail,value,multi)
            if(phase=="SAMPLE"){
                rows+=row
                stats.getValue(requireNotNull(pid)).append(row)
                for(signal in multi.orEmpty()){
                    val key=signal.pid to signal.name
                    channels.getOrPut(key){ChannelAccumulator(signal)}.append(signal,end)
                }
                onSample(row)
            }else admission+=row
            return row to evidence
        }
        suspend fun identity(phase: String): Boolean {
            val (_,evidence)=query(byteArrayOf(9,2),phase)?:return false
            if(stop!=null)return false
            val found=evidence?.observedVin()
            if(phase=="INITIAL_VIN")vin=found
            if(found!=plan.target.vin){
                stop=if(found==null)"VIN_UNVERIFIED" else "VIN_MISMATCH"
                return false
            }
            lastIdentity=elapsed()
            return true
        }
        suspend fun protocol(): Boolean {
            if(!active())return false
            val reply=verifyProtocol(minOf(1500,remaining()))
            if(reply.length>MAX_PROTOCOL_TEXT){
                stop="PROTOCOL_RESPONSE_LIMIT"
                return false
            }
            protocolRaw=reply
            if(!active())return false
            val values=protocolRaw.orEmpty().replace('>','\n').lineSequence()
                .map { it.trim().uppercase(Locale.ROOT) }
                .filter { it.isNotEmpty() && it!="ATDPN" }.toList()
            observedProtocol=values.singleOrNull()?.takeIf { it.matches(
                if(plan.target.legacy)Regex("[1-5]") else Regex("[6-9]")) }?.toInt()
            if(observedProtocol!=plan.target.protocol){stop="PROTOCOL_UNVERIFIED";return false}
            return true
        }
        suspend fun inventory() {
            for(base in 0..0xE0 step 32){
                val (row,evidence)=query(byteArrayOf(1,base.toByte()),"INVENTORY")?:break
                if(stop!=null)break
                val page=evidence?.supportedPage()
                if(row.status!="PASSED"||page==null||page.mode!=1||page.base!=base)break
                val ids=page.supportedIds.filter { it%32!=0 }
                pages+=J1979LivePage(base,ids,page.hasNextPage)
                advertised.addAll(ids)
                if(!page.hasNextPage){completeInventory=true;break}
                if(plan.pids.all { it in advertised }&&(requiredConfigs.isEmpty()||base>=0x40))break
            }
            if(stop==null&&!plan.pids.all { it in advertised })stop="SELECTED_PID_NOT_VERIFIED"
        }
        suspend fun pause(target: Long): Boolean {
            while(active()){
                val left=target-elapsed()
                if(left<=0)return true
                val before=elapsed()
                val allowance=remaining()
                if(allowance<=0){stop=budgetReason();return false}
                sleep(minOf(200,left,allowance))
                if(elapsed()<=before){stop=if(clockRegressed)"CLOCK_REGRESSED"else "CLOCK_STALLED";return false}
            }
            return false
        }
        try {
            // VIN establishes application response on the selected CAN
            // channel; ATDPN then confirms the fixed electrical profile.
            if(identity("INITIAL_VIN")&&protocol())inventory()
            if(stop==null&&requiredConfigs.isNotEmpty()){
                for(config in requiredConfigs){
                    if(config in advertised)query(byteArrayOf(1,config.toByte()),"SCALING")
                    if(stop!=null)break
                }
                scaling=buildScaling()
                if(stop==null&&scaling!!.configurations.any { it.pid in requiredConfigs && it.state=="UNVERIFIED" })
                    stop="SCALING_UNVERIFIED"
            }
            if(stop==null&&needsTrim){
                if(0x1D in advertised)query(byteArrayOf(1,0x1D),"TRIM_LAYOUT")
                layout=buildLayout()
            }
            if(stop==null){
                var next=elapsed()
                for(cycle in 1..plan.cycles){
                    if(!pause(next))break
                    if(elapsed()-(lastIdentity?:0)>=30000&&(!identity("PERIODIC_VIN")||!protocol()))break
                    val actual=elapsed()
                    var done=true
                    for(pid in plan.pids){
                        if(query(byteArrayOf(1,pid.toByte()),"SAMPLE",cycle,pid)==null||stop!=null){
                            done=false;break
                        }
                    }
                    if(!done)break
                    cycles++
                    next=maxOf(actual+plan.intervalMs,elapsed())
                }
            }
            if(stop==null&&cycles==plan.cycles&&identity("FINAL_VIN"))protocol()
            if(stop==null){
                if(plan.rawOnly&&plan.pids.any { pid->rows.none { it.pid==pid&&it.status=="RAW" } })
                    stop="NO_RAW_RESPONSE_FOR_SELECTED_PID"
                else if(!plan.rawOnly&&rows.none { it.value!=null||!it.multiSignals.isNullOrEmpty() })
                    stop="NO_VERIFIED_MEASUREMENT"
            }
        }catch(_:CancellationException){stop="CANCELLED"}
        catch(_:Exception){stop="TRANSPORT_OR_CONTEXT_ERROR"}
        val total=elapsed()
        if(clockRegressed&&stop==null)stop="CLOCK_REGRESSED"
        return J1979LiveReport(plan,vin,observedProtocol,protocolRaw,advertised.toList(),pages.toList(),
            completeInventory,cycles,admission.toList(),rows.toList(),plan.pids.map { stats.getValue(it).snapshot() },
            stop==null&&cycles==plan.cycles,stop,total,multiSignalSummary=channels.entries
                .sortedWith(compareBy({it.key.first},{it.key.second}))
                .map { (key,acc)->acc.snapshot(stats.getValue(key.first).snapshot().attempted) },
            scalingConfiguration=if(requiredConfigs.isEmpty())null else (scaling?:buildScaling()).configurations,
            trimLayout=if(needsTrim)layout?:buildLayout() else null)
    }
}
