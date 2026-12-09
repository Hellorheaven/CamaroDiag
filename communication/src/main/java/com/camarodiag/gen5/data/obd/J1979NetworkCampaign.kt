package com.camarodiag.gen5.data.obd

import com.camarodiag.connectors.J1979CampaignSemantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.Locale

/** PID00 functional discovery followed by separately addressed read campaigns.
 * A functional answer is only evidence of a responding OBD address, never
 * proof of the full vehicle topology or an authorization to write. */
data class J1979NetworkPlan(
    val protocol: Int,
    val vin: String,
    val selectedResponseIds: List<Int> = emptyList(),
    val budgetMs: Long = 180000
) {
    val extended get() = protocol in setOf(7,9)
    val valid get() = protocol in 6..9 &&
        vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
        selectedResponseIds.size <= 32 && selectedResponseIds.distinct().size == selectedResponseIds.size &&
        selectedResponseIds.all { J1979LiveTarget(protocol,it,vin).valid } &&
        budgetMs in 1000..600000
}
data class J1979NetworkFrame(val responseId: Int,val dataHex: String)
data class J1979NetworkResponder(
    val requestId: Int,val responseId: Int,val status: String,val detail: String?,
    val supportedPids: List<Int>?,val nextPage: Boolean?,val negativeCode: Int?,
    val frames: List<J1979NetworkFrame>
)
data class J1979NetworkDiscovery(
    val protocol: Int,val observedProtocol: Int?,val rawProtocol: String?,
    val rawResponse: String?,val requestSent: Boolean,val completed: Boolean,
    val stopReason: String?,val responders: List<J1979NetworkResponder>,
    val frames: List<J1979NetworkFrame>,val ignoredFrames: Int
) {
    val eligibleResponseIds get() = if(completed)responders.filter { it.status=="PASSED" }.map { it.responseId }
        else emptyList()
}
data class J1979NetworkStep(
    val requestHex: String,val responseHex: String?,val rawResponse: String?,
    val status: String,val detail: String?,val durationMs: Long,
    val application: J1979CampaignSemantics.Step?,
    val extendedVehicleInfo: ObdJ1979ExtendedVehicleInfo.Result? = null,
    val multiSignalRecord: ObdJ1979MultiSignal.Record? = null,
    val mode09Data: ObdJ1979Mode09Data.Record? = null
)
/** Derived records are admitted only when the retained decode agrees with
 * the complete positive application response, not merely its echoed ID. */
private fun J1979NetworkStep.verifiedMode09Data():ObdJ1979Mode09Data.Record? {
    if(status !in setOf("PASSED","RAW"))return null
    val decoded=responseHex?.let { ObdJ1979Mode09Data.decode(requestHex,it) }?:return null
    return decoded.takeIf { it==mode09Data && it.requestHex==requestHex && it.responseHex==responseHex }
}

private fun J1979NetworkStep.verifiedMultiSignal():ObdJ1979MultiSignal.Record? =
    ObdJ1979MultiSignal.tryRecord(requestHex,responseHex,status)
        ?.takeIf { it==multiSignalRecord }

private fun J1979NetworkStep.verifiedExtendedInfo():ObdJ1979ExtendedVehicleInfo.Result? {
    val historical=ObdJ1979ExtendedVehicleInfo.tryRaw(requestHex,responseHex,status)
    if(historical!=null)return historical.takeIf { it==extendedVehicleInfo }
    // New CAN extensions require the complete retained data record; do not
    // change the historical CJ/1 RAW projection contract.
    if(status!="RAW")return null
    val record=verifiedMode09Data() ?: return null
    if(record.infoType !in (ObdJ1979ExtendedVehicleInfo.canExtendedTypes-
            ObdJ1979ExtendedVehicleInfo.extendedTypes))return null
    return ObdJ1979ExtendedVehicleInfo.can(record.infoType,
        record.responseHex.chunked(2).map { it.toInt(16) })?.takeIf { it==extendedVehicleInfo }
}

/** A repeated non-VIN InfoType is not independent identity evidence.
 * Keep the original steps, but project one record only if every observation
 * has the same response and independently verified decoded value.
 * VIN is intentionally excluded from deduplication: initial and final
 * identity observations are separate chronological checks. */
private fun <T:Any> List<J1979NetworkStep>.consistentMode09Projection(
    decode:(J1979NetworkStep)->T?
):List<T> {
    val groups=filter { it.requestHex.matches(Regex("09[0-9A-F]{2}")) &&
        it.requestHex!="0902" }.groupBy { it.requestHex }
    val emitted=mutableSetOf<String>()
    return mapNotNull { row ->
        if(row.requestHex=="0902")return@mapNotNull decode(row)
        val observations=groups[row.requestHex]?:return@mapNotNull null
        if(!emitted.add(row.requestHex) ||
            observations.any { it.responseHex!=row.responseHex })return@mapNotNull null
        val value=decode(row)?:return@mapNotNull null
        value.takeIf { observations.all { decode(it)==value } }
    }
}

data class J1979NetworkInventory(
    val mode: Int,val status: String,val advertised: List<Int>,val pages: Int
)
data class J1979NetworkEcu(
    val requestId: Int,val responseId: Int,val observedVin: String?,
    val status: String,val stopReason: String?,val completed: Boolean,
    val steps: List<J1979NetworkStep>,val inventories: List<J1979NetworkInventory>
) {
    val scaledMonitorRecords get()=steps.flatMap {
        ObdCanMonitorRecords.projectSelected(it.requestHex,it.responseHex,it.status)
    }
    val statusRecords get()=steps.mapNotNull {
        ObdJ1979Status.tryRecord(it.requestHex,it.responseHex,it.status)
    }
    val operatingContext get()=ObdJ1979OperatingContext.project(steps.map {
        ObdJ1979OperatingContext.Observation(it.requestHex,it.responseHex,it.status)
    })
    val contextualMeasurements get() = ObdJ1979ScalingContext.project(steps.map {
        ObdJ1979ScalingContext.Observation(it.requestHex,it.responseHex,it.status)
    })
    // Independent replay of Mode 09 support pages from THIS ECU's own steps.
    // Never aggregate InfoTypes across responders or infer their provenance.
    val mode09Availability get() = ObdJ1979Mode09Availability.replay(steps.map {
        ObdJ1979Mode09Availability.Observation(it.requestHex,it.responseHex,it.status)
    })
    // Decoded from the exact application bytes of this ECU, never the
    // functional broadcast or another responder's advertised inventory.
    // Availability and VIN validation remain independent prerequisites.
    val mode09DataRecords get() = steps.consistentMode09Projection { it.verifiedMode09Data() }
}
data class J1979NetworkReport(
    val plan: J1979NetworkPlan,val discovery: J1979NetworkDiscovery,
    val ecus: List<J1979NetworkEcu>,val completed: Boolean,val stopReason: String?,val durationMs: Long
)

/** Direct physical CAN campaign translated from Python j1979.scan.
 * Unlike network discovery, this receives an already pinned physical
 * transport and uses the historical VIN-first, inventory-first order.
 * No new transport is opened and no functional broadcast is emitted. */
data class J1979PhysicalScanResult(val tx:Int,val rx:Int,val declaredVin:String?,
    val observedVin:String?,val steps:List<J1979NetworkStep>,
    val completed:Boolean,val stopReason:String?,val durationMs:Long,
    val finalVin:String?=null,val finalVinChecked:Boolean=false) {
    val vinMatch get()=when {
        declaredVin==null -> "NOT_REQUESTED"
        observedVin==null -> "UNVERIFIED"
        observedVin==declaredVin -> "MATCH"
        else -> "MISMATCH"
    }
    val cancelled get()=stopReason=="CANCELLED"
    val identityVerified get()=completed&&declaredVin!=null&&declaredVin==observedVin&&
        finalVinChecked&&finalVin==declaredVin
    val physicalVehicleVerified=false
    val notExecuted=listOf("MODE_04_CLEAR","MODE_05_LEGACY","MODE_08_CONTROL")
    val summary get()=J1979CampaignSemantics.summarizeObservations(steps.map {
        J1979CampaignSemantics.ObservationRow(it.requestHex,it.responseHex,it.status)
    })
    val advertisedControlTests get()=summary.inventory.first { it.mode==8 }.advertisedIds
    val mode09DataRecords get()=steps.consistentMode09Projection { it.verifiedMode09Data() }
    val mode09Availability get()=ObdJ1979Mode09Availability.replay(steps.map {
        ObdJ1979Mode09Availability.Observation(it.requestHex,it.responseHex,it.status)
    })
    val extendedVehicleInfo get()=steps.consistentMode09Projection { it.verifiedExtendedInfo() }
    val multiSignalRecords get()=steps.mapNotNull { it.verifiedMultiSignal() }
    val statusRecords get()=steps.mapNotNull {
        ObdJ1979Status.tryRecord(it.requestHex,it.responseHex,it.status)
    }
    val contextualMeasurements get()=ObdJ1979ScalingContext.project(steps.map {
        ObdJ1979ScalingContext.Observation(it.requestHex,it.responseHex,it.status)
    })
    val operatingContext get()=ObdJ1979OperatingContext.project(steps.map {
        ObdJ1979OperatingContext.Observation(it.requestHex,it.responseHex,it.status)
    })
    val scaledMonitorRecords get()=steps.flatMap {
        ObdCanMonitorRecords.projectSelected(it.requestHex,it.responseHex,it.status)
    }
}


internal object J1979NetworkCampaign {
    private const val MAX_DISCOVERY_FRAMES=512
    private const val MAX_RAW_LENGTH=256*1024
    private const val MAX_PROTOCOL_TEXT=4096
    // Classic ISO-TP application payloads stop at 4095 bytes. The ELM text
    // and the sum of retained snapshots have separate, tighter memory limits.
    // Every limit is checked before hex conversion or retaining a frame.
    private const val MAX_ECU_APPLICATION_BYTES=4095
    private const val MAX_ECU_RAW_CHARS_PER_STEP=16*1024
    private const val MAX_ECU_RETAINED_BYTES=1024*1024
    private const val MAX_ECU_STEPS=1100
    private class ReplyEvidenceLimit : RuntimeException()
    internal data class DiscoveryReply(val raw: String,val protocolResponse: String)
    private fun hex(bytes: ByteArray)=ElmJ1979EvapTest.hex(bytes)
    private fun u(value: Byte)=value.toInt() and 255
    private fun fixedProtocol(raw: String): Int? {
        if(raw.length>MAX_PROTOCOL_TEXT)return null
        return raw.replace('>','\n').lineSequence()
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && it!="ATDPN" }
            .toList().singleOrNull()
            ?.takeIf { it.matches(Regex("[6-9]")) }?.toInt()
    }

    private fun target(plan:J1979NetworkPlan,responseId:Int)=J1979LiveTarget(plan.protocol,responseId,plan.vin)

    /** Only ISO15765 single-frame PID00 answers are accepted in discovery.
     * Functional flow control is disabled by the caller. No source is chosen
     * implicitly and conflicting positive/negative answers stay visible. */
    internal fun decodeDiscovery(plan:J1979NetworkPlan,reply:DiscoveryReply):J1979NetworkDiscovery {
        require(plan.valid)
        val observed=fixedProtocol(reply.protocolResponse)
        val frames=mutableListOf<J1979NetworkFrame>()
        val byId=sortedMapOf<Int,MutableList<J1979NetworkResponder>>()
        var ignored=0
        var stop:String?=null
        if(reply.raw.length>MAX_RAW_LENGTH)stop="DISCOVERY_OUTPUT_LIMIT"
        else {
            val lines=reply.raw.replace('\r','\n').replace('>','\n').lineSequence()
                .map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() }
                .take(MAX_DISCOVERY_FRAMES+1).toList()
            if(lines.size>MAX_DISCOVERY_FRAMES)stop="DISCOVERY_FRAME_LIMIT"
            else for(line in lines){
                if(line=="020100CCCCCCCC"||line=="020100"||line=="SEARCHING..."||line=="NO DATA")continue
                if(line.startsWith("FC:")||line.contains("ERROR")||line.contains("BUFFER FULL")||
                    line=="STOPPED"||line=="?"||line=="UNABLE TO CONNECT"){
                    stop="DISCOVERY_ADAPTER_FAILURE";break
                }
                val tokens=line.split(Regex("\\s+"))
                val headerCount=if(plan.extended&&tokens.size>=4&&tokens.take(4).all { it.matches(Regex("[0-9A-F]{2}")) })4 else 1
                val header=tokens.take(headerCount).joinToString("")
                val width=if(plan.extended)8 else 3
                if(header.length!=width||!header.matches(Regex("[0-9A-F]+"))){
                    stop="UNPARSEABLE_DISCOVERY_FRAME";break
                }
                val rx=header.toIntOrNull(16)
                if(rx==null||!target(plan,rx).valid){ignored++;continue}
                val data=tokens.drop(headerCount)
                if(data.isEmpty()||data.size>8||data.any { !it.matches(Regex("[0-9A-F]{2}")) }){
                    stop="MALFORMED_RESPONDER_FRAME";break
                }
                val bytes=data.map { it.toInt(16).toByte() }.toByteArray()
                val frame=J1979NetworkFrame(rx,hex(bytes))
                frames+=frame
                val tx=requireNotNull(target(plan,rx).requestId)
                val invalid=J1979NetworkResponder(tx,rx,"FAILED","INVALID_PID00_FRAME",null,null,null,listOf(frame))
                val response=when {
                    bytes.size>=7&&u(bytes[0])==6&&u(bytes[1])==0x41&&u(bytes[2])==0 -> {
                        val page=J1979CampaignSemantics.decodePositive("0100",hex(bytes.copyOfRange(1,7)))?.supportedPage()
                        if(page==null)invalid else invalid.copy(status="PASSED",detail=null,supportedPids=page.supportedIds,
                            nextPage=page.hasNextPage)
                    }
                    bytes.size>=4&&u(bytes[0])==3&&u(bytes[1])==0x7F&&u(bytes[2])==1&&u(bytes[3])!=0 ->
                        invalid.copy(status="NOT_TESTED",detail=if(u(bytes[3])==0x78)"PENDING_WITHOUT_FINAL_RESPONSE"
                            else "NRC_"+ElmJ1979EvapTest.hex(u(bytes[3]),2),
                            negativeCode=u(bytes[3]).takeUnless { it==0x78 })
                    else -> invalid
                }
                byId.getOrPut(rx){mutableListOf()}.add(response)
            }
        }
        val responders=byId.values.map { group ->
            val terminals=group.filter { it.detail!="PENDING_WITHOUT_FINAL_RESPONSE" }
            val first=terminals.firstOrNull()?:group.first()
            val evidence=group.flatMap { it.frames }
            if(terminals.any { it.copy(frames=emptyList())!=first.copy(frames=emptyList()) })
                first.copy(status="FAILED",detail="CONFLICTING_RESPONSES",supportedPids=null,nextPage=null,
                    negativeCode=null,frames=evidence)
            else first.copy(frames=evidence)
        }
        if(stop==null&&reply.protocolResponse.length>MAX_PROTOCOL_TEXT)
            stop="PROTOCOL_RESPONSE_LIMIT"
        if(stop==null&&observed!=plan.protocol)stop="PROTOCOL_UNVERIFIED"
        if(stop==null&&responders.none { it.status=="PASSED" })stop="NO_VERIFIED_RESPONDER"
        return J1979NetworkDiscovery(plan.protocol,observed,
            reply.protocolResponse.take(MAX_PROTOCOL_TEXT),
            reply.raw.take(MAX_RAW_LENGTH),true,stop==null,stop,responders,frames,ignored)
    }

    fun allowed(request: ByteArray): Boolean = when(request.size){
        1 -> u(request[0]) in setOf(3,7,10)
        2 -> u(request[0]) in setOf(1,6,9) || u(request[0])==8&&u(request[1])%32==0
        3 -> u(request[0])==2&&u(request[2])==0
        else -> false
    }

    suspend fun run(requested:J1979NetworkPlan,
        discover:suspend (Long)->DiscoveryReply,
        open:suspend (J1979LiveTarget,Long)->Unit,
        exchange:suspend (J1979LiveTarget,ByteArray,Long)->J1979LiveRecorder.Reply,
        requireCurrent:()->Unit,
        clock:()->Long={System.nanoTime()/1000000}):J1979NetworkReport {
        val plan=requested.copy(selectedResponseIds=requested.selectedResponseIds.toList())
        require(plan.valid)
        val start=clock()
        var previousTick=start
        var clockRegressed=false
        // A decreasing or overflowing clock cannot reset a diagnostic budget.
        // Fail closed instead of treating the new elapsed interval as zero.
        fun elapsed():Long {
            val tick=clock()
            if(tick<previousTick){
                clockRegressed=true
                return plan.budgetMs
            }
            previousTick=tick
            val delta=tick-start
            if(delta<0L){
                clockRegressed=true
                return plan.budgetMs
            }
            return delta
        }
        fun remaining():Long {
            val used=elapsed()
            return if(clockRegressed || used>=plan.budgetMs)0 else plan.budgetMs-used
        }
        fun budgetReason()=if(clockRegressed)"CLOCK_REGRESSED"else "BUDGET_EXHAUSTED"
        suspend fun guard(){
            currentCoroutineContext().ensureActive()
            requireCurrent()
        }
        var stop:String?=null
        var discovery=J1979NetworkDiscovery(plan.protocol,null,null,null,false,false,
            "NOT_STARTED",emptyList(),emptyList(),0)
        val reports=mutableListOf<J1979NetworkEcu>()
        try {
            guard()
            val reply=discover(minOf(5000,remaining().coerceAtLeast(1)))
            guard()
            discovery=decodeDiscovery(plan,reply)
            if(remaining()<=0)discovery=discovery.copy(completed=false,stopReason=budgetReason())
            stop=discovery.stopReason
            if(stop==null&&!plan.selectedResponseIds.all { it in discovery.eligibleResponseIds })
                stop="SELECTED_RESPONDER_UNVERIFIED"
        }catch(_:CancellationException){stop="CANCELLED"}
        catch(e:Exception){stop=e.javaClass.simpleName}
        if(discovery.stopReason=="NOT_STARTED")discovery=discovery.copy(stopReason=stop)
        for(rx in plan.selectedResponseIds){
            val target=target(plan,rx)
            val tx=requireNotNull(target.requestId)
            if(stop!=null){
                reports+=J1979NetworkEcu(tx,rx,null,"NOT_TESTED",stop,false,emptyList(),emptyList())
                continue
            }
            val steps=mutableListOf<J1979NetworkStep>()
            val inventories=mutableListOf<J1979NetworkInventory>()
            var retainedBytes=0
            var observedVin:String?=null
            suspend fun read(request:ByteArray):J1979CampaignSemantics.Step?{
                if(stop!=null)return null
                guard()
                if(remaining()<=0){stop=budgetReason();return null}
                if(steps.size>=MAX_ECU_STEPS){
                    stop="ECU_STEP_LIMIT"
                    return null
                }
                check(allowed(request))
                val begun=elapsed()
                val allowance=remaining()
                if(allowance<=0){stop=budgetReason();return null}
                val command=hex(request)
                var reply:J1979LiveRecorder.Reply?=null
                var response:String?=null
                var evidence:J1979CampaignSemantics.Step?=null
                var extended:ObdJ1979ExtendedVehicleInfo.Result?=null
                var multi:ObdJ1979MultiSignal.Record?=null
                var mode09Data:ObdJ1979Mode09Data.Record?=null
                var status="NOT_TESTED"
                var detail:String?=null
                try {
                    val incoming=exchange(target,request,minOf(2500L,allowance))
                    val payloadSize=incoming.payload?.size ?: 0
                    val rawLength=incoming.raw?.length ?: 0
                    if(payloadSize>MAX_ECU_APPLICATION_BYTES ||
                        rawLength>MAX_ECU_RAW_CHARS_PER_STEP ||
                        payloadSize>MAX_ECU_RETAINED_BYTES-retainedBytes ||
                        rawLength>MAX_ECU_RETAINED_BYTES-retainedBytes-payloadSize)
                        throw ReplyEvidenceLimit()
                    retainedBytes+=payloadSize+rawLength
                    reply=incoming
                    response=reply.payload?.takeIf { it.isNotEmpty() }?.let(::hex)
                    guard()
                    if(remaining()<=0){stop=budgetReason();detail="LATE_RESPONSE"}
                    else if(reply.payload?.isEmpty()==true){
                        status="FAILED";stop="INVALID_APPLICATION_RESPONSE";detail=stop
                    }
                    else if(response==null){status="TIMEOUT";detail="NO_DATA"}
                    else if(reply.payload?.let { bytes ->
                        bytes.size==3 && u(bytes[0])==0x7F &&
                            bytes[1]==request[0] && u(bytes[2])==0x78
                    }==true) {
                        // A single ELM response-pending notification is not
                        // the final response of this ECU transaction. Stop
                        // before sending an unrelated PID or another InfoType.
                        status="NOT_TESTED"
                        detail="PENDING_WITHOUT_FINAL_RESPONSE"
                        stop=detail
                    }
                    else {
                        evidence=J1979CampaignSemantics.decodePositive(command,response)
                            ?:J1979CampaignSemantics.decodeObservation(command,response,"RAW")
                            ?:J1979CampaignSemantics.decodeObservation(command,response,"NEGATIVE")
                        if(evidence==null){status="FAILED";stop="INVALID_APPLICATION_RESPONSE";detail=stop}
                        else {
                            status=evidence.status
                            detail=evidence.negativeResponseCode()?.let { "NRC_"+ElmJ1979EvapTest.hex(it,2) }
                            if(status in setOf("RAW","PASSED") && request.size==2 &&
                                u(request[0])==6 && u(request[1])%32!=0 &&
                                ObdCanMonitorRecords.projectSelected(command,response,"PASSED").isEmpty()){
                                status="FAILED";detail="INVALID_MODE06_SELECTED_DATA";evidence=null
                                stop=detail
                            }
                            if(status in setOf("RAW","PASSED")&&command=="0141"&&
                                ObdJ1979OperatingContext.decodeCycle(requireNotNull(reply.payload).drop(2).map(::u),null)==null){
                                status="FAILED";detail="INVALID_DRIVE_CYCLE";evidence=null
                            }
                            if(status in setOf("RAW","PASSED") && request.size==2 && u(request[0])==1 &&
                                ObdJ1979ScalingContext.isConfiguration(u(request[1])) &&
                                !ObdJ1979ScalingContext.validConfiguration(u(request[1]),requireNotNull(reply.payload).drop(2).map(::u))){
                                status="FAILED";detail="INVALID_SCALING_CONFIGURATION";evidence=null
                            }
                            if(status in setOf("RAW","PASSED")&&request.size==2&&u(request[0])==1&&
                                ObdJ1979Status.width(u(request[1]))!=null&&
                                ObdJ1979Status.tryRecord(command,response,status)==null){
                                status="FAILED";detail="INVALID_CATEGORICAL_RECORD";evidence=null
                            }
                            if(status in setOf("RAW","PASSED") && request.size==2 &&
                                u(request[0])==1 && ObdJ1979MultiSignal.width(u(request[1]))!=null){
                                multi=ObdJ1979MultiSignal.tryRecord(command,response,status)
                                if(multi==null){
                                    status="FAILED";detail="INVALID_MULTI_SIGNAL";evidence=null
                                }else detail="MULTI_SIGNAL_DECODED"
                            }
                            if(status=="PASSED" && request.size==2 && u(request[0])==9 &&
                                u(request[1])%32==0 &&
                                ObdJ1979Mode09Availability.decode(command,response)==null){
                                status="FAILED"
                                detail="INVALID_MODE09_AVAILABILITY_PAGE"
                                evidence=null
                                stop="INVALID_MODE09_AVAILABILITY_PAGE"
                            }
                            if(status in setOf("RAW", "PASSED") && request.size==2 &&
                                u(request[0])==9 && u(request[1]) in ObdJ1979Mode09Data.canDataTypes) {
                                mode09Data = response?.let {
                                    ObdJ1979Mode09Data.decodeLive(command, it)
                                }
                                if (mode09Data == null) {
                                    status="FAILED"
                                    detail="INVALID_MODE09_DATA"
                                    evidence=null
                                    stop="INVALID_MODE09_DATA"
                                } else detail="MODE09_DATA_DECODED"
                            }
                            if(status=="RAW" && request.size==2 && u(request[0])==9 &&
                                u(request[1]) in ObdJ1979ExtendedVehicleInfo.canExtendedTypes) {
                                extended=reply.payload?.let { bytes ->
                                    ObdJ1979ExtendedVehicleInfo.can(u(request[1]),bytes.map(::u))
                                }
                                if(extended==null){
                                    status="FAILED"
                                    detail="INVALID_EXTENDED_INFOTYPE"
                                    evidence=null
                                }else detail="EXTENDED_INFOTYPE_DECODED"
                            }
                        }
                    }
                }catch(_:CancellationException){status="NOT_TESTED";stop="CANCELLED";detail=stop;evidence=null;extended=null;multi=null;mode09Data=null}
                catch(_:ReplyEvidenceLimit){
                    status="FAILED"
                    stop="ECU_RESPONSE_LIMIT"
                    detail=stop
                    reply=null
                    response=null
                    evidence=null
                    extended=null
                    multi=null
                    mode09Data=null
                }
                catch(e:Exception){status="FAILED";stop="TRANSPORT_OR_CONTEXT_ERROR";detail=e.javaClass.simpleName;evidence=null;extended=null;multi=null;mode09Data=null}
                val duration=(elapsed()-begun).coerceAtLeast(0)
                if(clockRegressed){
                    stop="CLOCK_REGRESSED"
                    status="FAILED"
                    detail=stop
                    evidence=null
                    extended=null
                    multi=null
                    mode09Data=null
                }
                steps+=J1979NetworkStep(command,response,reply?.raw,status,detail,
                    duration,evidence,extended,multi,mode09Data)
                return evidence?.takeIf { status=="PASSED" }
            }
            suspend fun inventory(mode:Int,cached:J1979CampaignSemantics.Step?=null,members:Boolean=true){
                val ids=sortedSetOf<Int>()
                var pages=0
                var complete=false
                for(base in 0..0xE0 step 32){
                    if(stop!=null)break
                    val query=if(mode==2)byteArrayOf(2,base.toByte(),0) else byteArrayOf(mode.toByte(),base.toByte())
                    val page=(if(base==0&&cached!=null)cached else read(query))?.supportedPage()?:break
                    pages++
                    ids.addAll(page.supportedIds)
                    if(members)for(pid in page.supportedIds){
                        if(stop!=null)break
                        // PID/MID/InfoType xx20, xx40, ... are support-page
                        // continuations, not physical data members. Sending
                        // them here would duplicate the page request in the
                        // next iteration and make ECU-local evidence ambiguous.
                        if(pid%32==0 || (mode in setOf(2,9)&&pid==2))continue
                        read(if(mode==2)byteArrayOf(2,pid.toByte(),0)else byteArrayOf(mode.toByte(),pid.toByte()))
                    }
                    if(stop!=null)break
                    if(!page.hasNextPage){complete=true;break}
                }
                inventories+=J1979NetworkInventory(mode,if(complete)"COMPLETE" else if(pages>0)"PARTIAL" else "UNAVAILABLE",
                    ids.toList(),pages)
            }
            try {
                guard()
                if(remaining()<=0)stop=budgetReason()
                else {
                    open(target,remaining())
                    val initial=read(byteArrayOf(1,0))
                    if(initial?.supportedPage()==null&&stop==null)stop="INITIAL_PID00_UNVERIFIED"
                    if(stop==null){
                        observedVin=read(byteArrayOf(9,2))?.observedVin()
                        if(observedVin!=plan.vin&&stop==null)stop=if(observedVin==null)"VIN_UNVERIFIED"else "VIN_MISMATCH"
                    }
                    if(stop==null){
                        for(mode in listOf(3,7,10))read(byteArrayOf(mode.toByte()))
                        inventory(1,initial)
                        val freeze=read(byteArrayOf(2,2,0))?.freezeTrigger()
                        if(freeze?.present==true)inventory(2)
                        else inventories+=J1979NetworkInventory(2,if(freeze==null)"UNAVAILABLE"else "NOT_APPLICABLE",emptyList(),0)
                        inventory(6)
                        inventory(8,members=false)
                        inventory(9)
                        if(stop==null){
                            val finalVin=read(byteArrayOf(9,2))?.observedVin()
                            if(finalVin!=plan.vin&&stop==null)stop=if(finalVin==null)"VIN_UNVERIFIED"else "VIN_MISMATCH"
                        }
                    }
                }
            }catch(_:CancellationException){stop="CANCELLED"}
            catch(e:Exception){stop=e.javaClass.simpleName}
            reports+=J1979NetworkEcu(tx,rx,observedVin,
                if(stop==null)"PASSED"else if(stop=="CANCELLED"||steps.isEmpty())"NOT_TESTED"else "FAILED",
                stop,stop==null,steps.toList(),inventories.toList())
        }
        val total=elapsed()
        if(clockRegressed && stop==null)stop="CLOCK_REGRESSED"
        return J1979NetworkReport(plan,discovery,reports,stop==null,stop,total)
    }

    /** Exclusive native receipt lifecycle: reserve before any adapter setup,
     * persist retained observations on cancellation or restoration failure. */
    suspend fun persistPhysicalScan(target:J1979LiveTarget,output:java.nio.file.Path,version:String,
        run:suspend ((J1979PhysicalScanResult)->Unit)->J1979PhysicalScanResult):org.json.JSONObject {
        require(target.valid&&!target.legacy&&version.isNotBlank())
        val tx=requireNotNull(target.requestId)
        val started=java.time.Instant.now().toString()
        val file=java.nio.channels.FileChannel.open(output,
            setOf(java.nio.file.StandardOpenOption.CREATE_NEW,java.nio.file.StandardOpenOption.WRITE),
            java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")))
        return file.use {
            var result:J1979PhysicalScanResult?=null
            var failure:Exception?=null
            try{
                currentCoroutineContext().ensureActive()
                result=run { retained->result=retained }
            }catch(e:Exception){
                failure=e
                val prior=result
                val reason=prior?.stopReason?:if(e is CancellationException)"CANCELLED"else e.javaClass.simpleName
                result=prior?.copy(completed=false,stopReason=reason)
                    ?:J1979PhysicalScanResult(tx,target.responseId,target.vin,null,emptyList(),false,reason,0)
            }
            val report=requireNotNull(result)
            val json=J1979DerivedEvidenceJson.physicalScan(report,target,version,started,
                java.time.Instant.now().toString(),failure?.javaClass?.simpleName)
            try{
                val bytes=java.nio.ByteBuffer.wrap((json.toString(2)+"\n").toByteArray(Charsets.UTF_8))
                while(bytes.hasRemaining())if(file.write(bytes)<=0)throw java.io.IOException("Incomplete physical scan receipt")
                file.force(true)
            }catch(e:Exception){
                failure?.let { it.addSuppressed(e);throw it }
                throw e
            }
            failure?.let { throw it }
            json
        }
    }

    fun pythonPhysicalPair(tx:Int,rx:Int):Boolean {
        if(tx in 0x7E0..0x7E7)return rx==tx+8
        if(tx !in 0..0x1FFFFFFF || (tx and 0xFF00.inv())!=0x18DA00F1)return false
        val address=(tx ushr 8) and 255
        return address !in setOf(0xF1,0xFE,0xFF) && rx==(0x18DAF100 or address)
    }

    suspend fun runPhysicalRecipe(tx:Int,rx:Int,expectedVin:String?=null,
        exchange:suspend (ByteArray,Long)->ByteArray,
        requireCurrent:()->Unit,budgetMs:Long=180000,
        clock:()->Long={System.nanoTime()/1000000},
        requireFinalIdentity:Boolean=false):J1979PhysicalScanResult {
        require(!requireFinalIdentity||expectedVin!=null)
        require(pythonPhysicalPair(tx,rx)&&budgetMs in 1..600000&&
            (expectedVin==null||expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))))
        val started=clock()
        val steps=mutableListOf<J1979NetworkStep>()
        var retained=0
        var stop:String?=null
        var lastTick=started
        fun elapsed():Long {
            val now=clock()
            if(now<lastTick||now-started<0){stop="CLOCK_REGRESSED";return budgetMs}
            lastTick=now
            return now-started
        }
        suspend fun active(){currentCoroutineContext().ensureActive();requireCurrent()}
        fun query(mode:Int,pid:Int?=null):ByteArray=when {
            pid==null -> byteArrayOf(mode.toByte())
            mode==2 -> byteArrayOf(2,pid.toByte(),0)
            else -> byteArrayOf(mode.toByte(),pid.toByte())
        }
        // This width gate mirrors Python _validate in addition to the
        // historical application catalogue; unknown values remain raw.
        fun legacyWidth(mode:Int,pid:Int):Int?=when {
            pid%32==0 -> 4
            mode==2&&pid==2 -> 2
            pid in setOf(1,0x24,0x25,0x28,0x29,0x34,0x35,0x38,0x39,0xA6) -> 4
            pid in setOf(0x0C,0x10,0x14,0x15,0x16,0x17,0x1F,0x42,0x43,0x44) -> 2
            pid in setOf(4,5,6,7,8,9,10,11,13,14,15,17,19,29,0x45,0x46,0x47,
                0x48,0x49,0x4A,0x4B,0x4C,0x52,0x5B) -> 1
            else -> null
        }
        suspend fun read(request:ByteArray):J1979CampaignSemantics.Step? {
            if(stop!=null)return null
            check(allowed(request))
            val begun=elapsed()
            if(stop!=null)return null
            if(begun>=budgetMs){stop="BUDGET_EXHAUSTED";return null}
            if(steps.size>=MAX_ECU_STEPS){stop="ECU_STEP_LIMIT";return null}
            val q=hex(request)
            var response:String?=null
            var application:J1979CampaignSemantics.Step?=null
            var extended:ObdJ1979ExtendedVehicleInfo.Result?=null
            var multi:ObdJ1979MultiSignal.Record?=null
            var mode09Data:ObdJ1979Mode09Data.Record?=null
            var status="NOT_TESTED"
            var detail:String?=null
            try {
                active()
                val allowance=budgetMs-elapsed()
                if(stop!=null||allowance<=0){
                    if(stop==null)stop="BUDGET_EXHAUSTED"
                    return null
                }
                val reply=exchange(request.copyOf(),minOf(2500L,allowance))
                active()
                if(reply.size>MAX_ECU_APPLICATION_BYTES||reply.size>MAX_ECU_RETAINED_BYTES-retained)
                    throw ReplyEvidenceLimit()
                retained+=reply.size
                response=reply.takeIf { it.isNotEmpty() }?.let(::hex)
                if(elapsed()>=budgetMs){
                    if(stop==null)stop="BUDGET_EXHAUSTED"
                    detail="LATE_RESPONSE"
                } else if(reply.isEmpty()){
                    status="FAILED";stop="INVALID_APPLICATION_RESPONSE";detail=stop
                } else if(reply.size==3 && u(reply[0])==0x7F &&
                    reply[1]==request[0] && u(reply[2])==0x78){
                    // The transaction has not finished. Do not send another
                    // diagnostic request while a final reply may still arrive.
                    stop="PENDING_WITHOUT_FINAL_RESPONSE";detail=stop
                } else {
                    val evidence=J1979CampaignSemantics.decodeObservation(request,reply)
                        ?:run {
                            if(u(request[0])==9)stop=if(u(request[1])%32==0)
                                "INVALID_MODE09_AVAILABILITY_PAGE" else "INVALID_MODE09_DATA"
                            throw IllegalArgumentException(stop?:"Invalid application record")
                        }
                    if(evidence.status=="NEGATIVE"){
                        detail="NRC_"+ElmJ1979EvapTest.hex(requireNotNull(evidence.negativeResponseCode()),2)
                        status="NEGATIVE"
                        application=evidence
                    } else {
                        val mode=u(request[0])
                        val pid=request.getOrNull(1)?.let(::u)
                        if(pid!=null&&mode in setOf(1,2)){
                            val width=reply.size-request.size
                            require(if(ObdJ1979OperatingContext.isTrim(pid))
                                ObdJ1979OperatingContext.validTrim(pid,width)
                                else legacyWidth(mode,pid)?.let { it==width } ?: true)
                        }
                        if(mode==1&&pid!=null){
                            if(ObdJ1979MultiSignal.width(pid)!=null){
                                multi=ObdJ1979MultiSignal.tryRecord(q,response,evidence.status)
                                require(multi!=null){"Invalid multi-signal record"}
                            }
                            if(ObdJ1979Status.width(pid)!=null)
                                require(ObdJ1979Status.tryRecord(q,response,evidence.status)!=null){
                                    "INVALID_CATEGORICAL_RECORD"
                                }
                            if(ObdJ1979ScalingContext.isConfiguration(pid))
                                require(ObdJ1979ScalingContext.validConfiguration(pid,reply.drop(2).map(::u)))
                            if(pid==0x41)require(ObdJ1979OperatingContext.decodeCycle(reply.drop(2).map(::u),null)!=null)
                        }
                        if(mode==6&&pid!=null&&pid%32!=0 &&
                            ObdCanMonitorRecords.projectSelected(q,response,"PASSED").isEmpty()){
                            stop="INVALID_MODE06_SELECTED_DATA"
                            throw IllegalArgumentException(stop)
                        }
                        if(mode==9&&pid!=null&&pid%32==0 &&
                            ObdJ1979Mode09Availability.decode(q,response)==null){
                            stop="INVALID_MODE09_AVAILABILITY_PAGE"
                            throw IllegalArgumentException(stop)
                        }
                        if(mode==9&&pid!=null&&pid in ObdJ1979Mode09Data.canDataTypes){
                            mode09Data=ObdJ1979Mode09Data.decodeLive(q,requireNotNull(response))
                            if(mode09Data==null){
                                stop="INVALID_MODE09_DATA"
                                throw IllegalArgumentException(stop)
                            }
                        }
                        if(mode==9&&pid!=null&&evidence.status=="RAW"&&pid in ObdJ1979ExtendedVehicleInfo.canExtendedTypes){
                            extended=ObdJ1979ExtendedVehicleInfo.can(pid,reply.map(::u))
                            require(extended!=null){"Invalid extended InfoType"}
                        }
                        application=evidence
                        status=evidence.status
                    }
                }
            } catch(_:CancellationException){stop="CANCELLED";detail=stop}
            catch(_:ReplyEvidenceLimit){stop="ECU_RESPONSE_LIMIT";detail=stop;status="FAILED";response=null}
            catch(_:java.net.SocketTimeoutException){status="TIMEOUT";detail="TIMEOUT"}
            catch(_:java.util.concurrent.TimeoutException){status="TIMEOUT";detail="TIMEOUT"}
            catch(e:IllegalArgumentException){status="FAILED";detail=e.message?:"INVALID_RESPONSE"}
            catch(e:Exception){status="FAILED";detail=e.javaClass.simpleName;stop="TRANSPORT_ERROR"}
            val duration=(elapsed()-begun).coerceAtLeast(0)
            if(stop=="CLOCK_REGRESSED"){status="FAILED";detail=stop}
            if(status=="FAILED"||detail=="LATE_RESPONSE"||stop=="CANCELLED"){
                application=null;extended=null;multi=null;mode09Data=null
            }
            steps+=J1979NetworkStep(q,response,null,status,detail,duration,application,extended,multi,mode09Data)
            return application?.takeIf { status=="PASSED" }
        }
        suspend fun inventory(mode:Int):List<Int>{
            val ids=sortedSetOf<Int>()
            for(base in 0..224 step 32){
                val page=read(query(mode,base))?.supportedPage()?:break
                ids.addAll(page.supportedIds)
                if(!page.hasNextPage)break
            }
            return ids.toList()
        }
        val vin=read(query(9,2))?.observedVin()
        if(stop==null&&expectedVin!=null&&vin!=expectedVin)
            stop=if(vin==null)"VIN_UNVERIFIED" else "VIN_MISMATCH"
        for(mode in listOf(3,7,10))read(query(mode))
        for(pid in inventory(1))read(query(1,pid))
        if(read(query(2,2))?.freezeTrigger()?.present==true)
            for(pid in inventory(2))if(pid!=2)read(query(2,pid))
        for(mid in inventory(6))read(query(6,mid))
        inventory(8)
        for(info in inventory(9))if(info!=2)read(query(9,info))
        // The historical Python path keeps its original order. Application
        // callers additionally require independent final identity evidence.
        var finalVin:String?=null
        var finalChecked=false
        if(requireFinalIdentity&&stop==null){
            val before=steps.size
            finalVin=read(query(9,2))?.observedVin()
            finalChecked=steps.size>before
            if(stop==null&&finalVin!=expectedVin)
                stop=if(finalVin==null)"FINAL_VIN_UNVERIFIED"else "FINAL_VIN_MISMATCH"
        }
        val duration=elapsed()
        if(requireFinalIdentity&&stop==null&&duration>=budgetMs)stop="BUDGET_EXHAUSTED"
        return J1979PhysicalScanResult(tx,rx,expectedVin,vin,steps.toList(),stop==null,stop,duration,
            finalVin,finalChecked)
    }
}
