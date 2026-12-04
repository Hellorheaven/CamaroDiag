
package com.camarodiag.gen5.mileageaudit

import com.camarodiag.gen5.domain.model.ConfidenceLevel
import com.camarodiag.gen5.domain.model.MileageAuditReport
import com.camarodiag.gen5.domain.model.MileageSourceReading

/**
 * Analyses only values explicitly returned by a vehicle ECU. It never invents an odometer value.
 * BCM and IPC readings count as independent only when their ECU identity and raw response have
 * actually been verified by a vehicle-specific diagnostic profile.
 */
object MileageAuditEngine {
    private val independentModuleIds = setOf("BCM", "IPC", "ECM_TOTAL_ODO")

    /** Reference routes for Gen5 Global A, NOT a VIN-specific verified profile.
     * Do not grant automatic probing, programming or independent mileage claims
     * merely because a reference address exists. SW-CAN needs separate hardware.
     * Source: public GM ECU ID tables (DPS) and 2012 Camaro data communications SI. */
    enum class Bus { HS_CAN_500K, SW_CAN_33K }
    enum class Route(val tx:Int,val rx:Int,val bus:Bus) {
        ECM(0x7E0,0x7E8,Bus.HS_CAN_500K),
        TCM(0x7E2,0x7EA,Bus.HS_CAN_500K),
        BCM(0x241,0x641,Bus.HS_CAN_500K),
        IPC(0x24C,0x64C,Bus.SW_CAN_33K),
        EBCM(0x243,0x643,Bus.HS_CAN_500K),
        SDM(0x247,0x647,Bus.SW_CAN_33K);
        val stnProtocol get()=if(bus==Bus.HS_CAN_500K)33 else 63
    }

    /** Imported observation from an explicitly addressed diagnostic read.
     * The VIN field is the operator's vehicle context, not proof that the ECU
     * itself returned that VIN. These inputs can only generate candidates. */
    data class ParameterObservation(val route:Route,val bus:Bus,val requestId:Int,
        val responseId:Int,val did:Int,val responseHex:String)
    data class OdometerCapture(val vin:String,val timestampMs:Long,val displayedKm:Double,
        val observations:List<ParameterObservation>)
    enum class CandidateScale(val kmPerCount:Double) {
        KM(1.0), TENTH_KM(0.1), HUNDREDTH_KM(0.01), KM_DIV_64(1.0/64),
        MILES(1.609344), TENTH_MILE(0.1609344), HUNDREDTH_MILE(0.01609344)
    }
    data class Candidate(val route:Route,val did:Int,val width:Int,val scale:CandidateScale,
        val beforeRaw:Long,val afterRaw:Long,val beforeKm:Double,val afterKm:Double,
        val displayDeltaKm:Double,val decodedDeltaKm:Double,val maxAbsoluteErrorKm:Double) {
        // Correlation is not a manufacturer definition, nor proof of physical
        // origin or independent nonvolatile storage. Never promote to HIGH.
        val independentStorageVerified get()=false
        val confidence get()=ConfidenceLevel.MODERATE
    }
    private data class Key(val route:Route,val did:Int)
    private data class RawCounter(val value:Long,val width:Int)

    private fun decodeCandidate(row:ParameterObservation):RawCounter? {
        if(row.bus!=row.route.bus||row.requestId!=row.route.tx||row.responseId!=row.route.rx||
            row.did !in 0..0xFFFF)return null
        val hex=row.responseHex
        // Exact positive 62 + DID + 3 or 4 data octets, no unframed bytes,
        // mixed response, negative response, padding or other ECU accepted.
        if(hex.length !in setOf(12,14)||!hex.matches(Regex("[0-9A-Fa-f]+")))return null
        val expected="62"+row.did.toString(16).padStart(4,'0')
        if(!hex.startsWith(expected,ignoreCase=true))return null
        val width=(hex.length-6)/2
        val raw=hex.substring(6).toLongOrNull(16)?:return null
        if(raw==(if(width==3)0xFFFFFFL else 0xFFFFFFFFL))return null
        return RawCounter(raw,width)
    }

    /** Compare two stationary captures taken around a measured drive.
     * Never issues a bus request and never guesses a DID to transmit.
     * Bounds protect imported logs and avoid unbounded duplicate processing. */
    fun correlateOdometer(before:OdometerCapture,after:OdometerCapture,
        toleranceKm:Double=1.0):List<Candidate> {
        require(before.vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))&&before.vin==after.vin)
        require(before.timestampMs>=0&&after.timestampMs>before.timestampMs)
        require(before.displayedKm.isFinite()&&after.displayedKm.isFinite()&&
            before.displayedKm>=0&&after.displayedKm>=0)
        require(toleranceKm.isFinite()&&toleranceKm in 0.05..2.0)
        require(before.observations.size<=4096&&after.observations.size<=4096)
        val delta=after.displayedKm-before.displayedKm
        // Distinguish a real counter increment from unchanged values and
        // rounding uncertainty. Capture a longer drive if display is coarse.
        if(delta<maxOf(2.0,2*toleranceKm))return emptyList()
        fun unique(capture:OdometerCapture):Map<Key,RawCounter> =
            capture.observations.groupBy { Key(it.route,it.did) }.mapNotNull { (key,rows)->
                if(rows.size!=1)null else decodeCandidate(rows.single())?.let { key to it }
            }.toMap()
        val left=unique(before)
        val right=unique(after)
        return left.flatMap { (key,a)->
            val b=right[key]
            if(b==null||a.width!=b.width||b.value<=a.value)emptyList()
            else CandidateScale.entries.mapNotNull { scale->
                val x=a.value*scale.kmPerCount
                val y=b.value*scale.kmPerCount
                val change=(b.value-a.value)*scale.kmPerCount
                val error=maxOf(kotlin.math.abs(x-before.displayedKm),
                    kotlin.math.abs(y-after.displayedKm))
                if(error>toleranceKm||kotlin.math.abs(change-delta)>toleranceKm)null
                else Candidate(key.route,key.did,a.width,scale,a.value,b.value,x,y,delta,change,error)
            }
        }.sortedWith(compareBy<Candidate> { it.maxAbsoluteErrorKm }.thenBy { it.route.ordinal }
            .thenBy { it.did }.thenBy { it.scale.ordinal })
    }

    // One explicitly selected physical route per pass. A reference route
    // is never promoted to verified ECU identity by a positive DID response.
    data class ExplorePlan(val vin:String,val route:Route,val dids:List<Int>,
        val displayedKm:Double,val notes:String="",val intervalMs:Long=100,
        val budgetMs:Long=120000,val timeoutMs:Long=2000) {
        val valid get()=vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
            dids.size in 1..500 && dids.distinct().size==dids.size &&
            dids.all { it in 0..0xFFFF } && displayedKm.isFinite() &&
            displayedKm in 0.0..10_000_000.0 && notes.length<=256 &&
            intervalMs in 40..150 && budgetMs in 1000..180000 &&
            timeoutMs in 250..5000
    }
    enum class ReplyStatus { POSITIVE_62, NEGATIVE_7F, TIMEOUT, HW_UNSUPPORTED,
        INVALID_RESPONSE, RESPONSE_PENDING_UNRESOLVED, TRANSPORT_ERROR, CANCELLED }
    data class Attempt(val timestampMs:Long,val did:Int,val attempt:Int,
        val status:ReplyStatus,val rawHex:String?,val nrc:Int?,val byteLength:Int?,
        val unsignedBe:Long?,val detail:String?)
    data class Exploration(val plan:ExplorePlan,val startedAtMs:Long,val attempts:List<Attempt>,
        val completed:Boolean,val stopReason:String?) {
        val observedVin get()=attempts.mapNotNull(::vinFromAttempt).distinct().singleOrNull()
        val capture get()=OdometerCapture(plan.vin,startedAtMs,plan.displayedKm,
            attempts.filter { it.status==ReplyStatus.POSITIVE_62 && stopReason!="VIN_MISMATCH" &&
                stopReason!="VIN_INVALID" }.mapNotNull { row->
                row.rawHex?.let { ParameterObservation(plan.route,plan.route.bus,plan.route.tx,plan.route.rx,row.did,it) }
            })
        val remainingDids get()=plan.dids.filter { did->attempts.none {
            it.did==did && (it.status==ReplyStatus.POSITIVE_62 ||
                it.status==ReplyStatus.NEGATIVE_7F && it.nrc !in setOf(0x21,0x22))
        } }
    }
    private fun vinFromAttempt(row:Attempt):String? {
        if(row.did!=0xF190||row.status!=ReplyStatus.POSITIVE_62||row.byteLength!=17)return null
        val raw=row.rawHex?:return null
        val vin=raw.substring(6).chunked(2).map { it.toInt(16).toChar() }.joinToString("")
        return vin.takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }
    }
    fun parseDidList(input:String):List<Int> {
        require(input.length in 1..4000)
        val output=linkedSetOf<Int>()
        for(token in input.trim().split(Regex("[,;\\s]+"))){
            val pieces=token.split('-')
            require(pieces.size in 1..2 && pieces.all { it.matches(Regex("[0-9a-fA-F]{1,4}")) })
            val start=pieces.first().toInt(16)
            val end=pieces.last().toInt(16)
            require(end>=start&&end-start<500)
            for(did in start..end)require(output.add(did)&&output.size<=500) { "Duplicate DID or limit exceeded" }
        }
        require(output.isNotEmpty())
        return output.toList()
    }
    fun classifyAttempt(did:Int,attempt:Int,timestamp:Long,reply:ByteArray):Attempt {
        require(did in 0..0xFFFF&&attempt in 1..2)
        val raw=if(reply.size<=4095)reply.joinToString("") { "%02X".format(java.util.Locale.ROOT,it.toInt() and 255) } else null
        fun row(status:ReplyStatus,nrc:Int?=null,width:Int?=null,number:Long?=null,detail:String?=null)=
            Attempt(timestamp,did,attempt,status,raw,nrc,width,number,detail)
        if(reply.size !in 3..4095)return row(ReplyStatus.INVALID_RESPONSE,detail="APPLICATION_LENGTH")
        val sid=reply[0].toInt() and 255
        if(sid==0x7F){
            if(reply.size!=3||reply[1]!=0x22.toByte()||reply[2]==0.toByte())
                return row(ReplyStatus.INVALID_RESPONSE,detail="NEGATIVE_CORRELATION")
            val nrc=reply[2].toInt() and 255
            return row(if(nrc==0x78)ReplyStatus.RESPONSE_PENDING_UNRESOLVED else ReplyStatus.NEGATIVE_7F,nrc)
        }
        if(sid!=0x62||((reply[1].toInt() and 255) shl 8 or (reply[2].toInt() and 255))!=did)
            return row(ReplyStatus.INVALID_RESPONSE,detail="DID_CORRELATION")
        val width=reply.size-3
        if(width==0)return row(ReplyStatus.INVALID_RESPONSE,detail="EMPTY_DID_VALUE")
        val number=if(width in 2..4)reply.drop(3).fold(0L){v,b->(v shl 8) or (b.toLong() and 255)}else null
        return row(ReplyStatus.POSITIVE_62,width=width,number=number)
    }

    /** Pure suspend orchestration. The caller owns one physical session and
     * provides a bounded exchange, a monotonic clock and a cancellable wait.
     * No arbitrary service, retry of pending responses, or implicit ECU switch. */
    suspend fun explore(plan:ExplorePlan,hardwareAvailable:Boolean,
        read:suspend (Int,Long)->ByteArray,wait:suspend (Long)->Unit,
        requireCurrent:()->Unit,clock:()->Long,wallClock:()->Long,
        onUpdate:(Exploration)->Unit={}):Exploration {
        require(plan.valid)
        val scope=plan.copy(dids=plan.dids.toList())
        val started=clock()
        val wall=wallClock()
        val rows=mutableListOf<Attempt>()
        var stop:String?=null
        var lastTick=started
        fun remaining():Long {
            val now=clock()
            if(now<lastTick||now-started<0){stop="CLOCK_REGRESSED";return 0}
            lastTick=now
            return (scope.budgetMs-(now-started)).coerceAtLeast(0)
        }
        fun snapshot(done:Boolean=false)=Exploration(scope,wall,rows.toList(),done,stop)
        fun append(row:Attempt){rows+=row;onUpdate(snapshot())}
        if(!hardwareAvailable){
            stop="UNSUPPORTED_HARDWARE"
            scope.dids.forEach { append(Attempt(wall,it,1,ReplyStatus.HW_UNSUPPORTED,null,null,null,null,stop)) }
            return snapshot()
        }
        try{
            outer@for(did in scope.dids){
                for(attempt in 1..2){
                    requireCurrent()
                    if(rows.isNotEmpty()){
                        val pause=if(attempt==2)200L else scope.intervalMs
                        if(remaining()<=pause){if(stop==null)stop="BUDGET_EXHAUSTED";break@outer}
                        wait(pause)
                    }
                    requireCurrent()
                    val left=remaining()
                    if(left<=0){if(stop==null)stop="BUDGET_EXHAUSTED";break@outer}
                    val stamp=wallClock()
                    val row=try{
                        val reply=read(did,minOf(left,scope.timeoutMs))
                        requireCurrent()
                        if(remaining()<=0){
                            if(stop==null)stop="BUDGET_EXHAUSTED"
                            classifyAttempt(did,attempt,stamp,reply).copy(status=ReplyStatus.INVALID_RESPONSE,
                                unsignedBe=null,detail="LATE_RESPONSE")
                        }else classifyAttempt(did,attempt,stamp,reply)
                    }catch(e:java.util.concurrent.CancellationException){throw e}
                    catch(e:java.util.concurrent.TimeoutException){
                        Attempt(stamp,did,attempt,ReplyStatus.TIMEOUT,null,null,null,null,e.javaClass.simpleName)
                    }catch(e:java.net.SocketTimeoutException){
                        Attempt(stamp,did,attempt,ReplyStatus.TIMEOUT,null,null,null,null,e.javaClass.simpleName)
                    }catch(e:Exception){
                        Attempt(stamp,did,attempt,ReplyStatus.TRANSPORT_ERROR,null,null,null,null,e.javaClass.simpleName)
                    }
                    append(row)
                    when(row.status){
                        ReplyStatus.POSITIVE_62 -> {
                            if(did==0xF190){
                                val vin=vinFromAttempt(row)
                                if(vin==null||vin!=scope.vin){
                                    stop=if(vin==null)"VIN_INVALID"else "VIN_MISMATCH"
                                    break@outer
                                }
                            }
                            break
                        }
                        ReplyStatus.NEGATIVE_7F -> {
                            if(row.nrc in setOf(0x21,0x22)&&attempt==1)continue
                            if(row.nrc==0x31)break
                            // Unsupported service, security and persistent busy
                            // or conditions not correct: stop this ECU pass.
                            stop="NRC_"+row.nrc?.toString(16)?.uppercase()?.padStart(2,'0')
                            break@outer
                        }
                        else -> {if(stop==null)stop=row.status.name;break@outer}
                    }
                }
            }
        }catch(e:java.util.concurrent.CancellationException){
            stop="CANCELLED";onUpdate(snapshot());throw e
        }catch(e:Exception){stop="CONTEXT_OR_TRANSPORT_ERROR";onUpdate(snapshot());throw e}
        return snapshot(stop==null)
    }

    /** CSV contains raw observations, never a claim of ECU identity or mileage.
     * Escape spreadsheet formula prefixes in operator-supplied text. */
    fun explorationCsv(report:Exploration):String {
        fun cell(value:Any?):String {
            val raw=value?.toString().orEmpty()
            val safe=if(raw.trimStart().firstOrNull() in listOf('=','+','-','@','\t','\r'))"'"+raw else raw
            return "\""+safe.replace("\"","\"\"")+"\""
        }
        val p=report.plan
        return buildString {
            append("timestamp_ms,vin,observed_vin,ecu_name,req_id,resp_id,bus_type,did_hex,attempt,status,nrc_hex,raw_hex,byte_length,decoded_u16_be,decoded_u24_be,decoded_u32_be,dash_km_ref,notes,detail,ecu_identity_verified,independent_storage_verified,pass_completed,stop_reason\r\n")
            for(a in report.attempts){
                append(listOf(a.timestampMs,p.vin,report.observedVin,p.route.name,p.route.tx.toString(16).uppercase(),
                    p.route.rx.toString(16).uppercase(),p.route.bus.name,a.did.toString(16).uppercase().padStart(4,'0'),
                    a.attempt,a.status.name,a.nrc?.toString(16)?.uppercase()?.padStart(2,'0'),a.rawHex,a.byteLength,
                    a.unsignedBe.takeIf { a.byteLength==2 },a.unsignedBe.takeIf { a.byteLength==3 },
                    a.unsignedBe.takeIf { a.byteLength==4 },p.displayedKm,p.notes,a.detail,false,false,report.completed,report.stopReason)
                    .joinToString(","){cell(it)})
                append("\r\n")
            }
        }
    }

    fun evaluate(vin: String, readings: List<MileageSourceReading>): MileageAuditReport {
        val valid = readings.filter { reading ->
            reading.kmValue?.let { it.isFinite() && it >= 0.0 } == true
        }

        val independent = valid.filter {
            !it.profileEvidenceReference.isNullOrBlank() &&
                it.confidence == ConfidenceLevel.HIGH &&
                it.moduleId.uppercase() in independentModuleIds
        }.distinctBy { it.moduleId.uppercase() }

        val independentValues = independent.mapNotNull { it.kmValue }

        val independentDelta = if (independentValues.size >= 2)
            independentValues.maxOrNull()!! - independentValues.minOrNull()!! else 0.0

        val allValues = valid.mapNotNull { it.kmValue }

        val observedDelta = if (allValues.size >= 2)
            allValues.maxOrNull()!! - allValues.minOrNull()!! else 0.0

        val discrepancy = independentValues.size >= 2 && independentDelta > 15.0

        val fr = when {
            discrepancy -> "Écart de ${"%.1f".format(independentDelta)} km entre sources indépendantes vérifiées. Contrôler remplacement/reprogrammation des modules et historique. Indice à investiguer, pas preuve isolée de fraude."
            independentValues.size >= 2 -> "Les sources indépendantes vérifiées concordent à ${"%.1f".format(independentDelta)} km près. Cela ne garantit pas l'authenticité de l'historique."
            valid.isEmpty() -> "Aucune valeur totale fiable n'a été lue. BCM et IPC restent non vérifiés ; aucune valeur n'est simulée."
            else -> "Seulement ${valid.size} lecture(s) kilométrique(s) exploitable(s), représentant ${independentValues.size} calculateur(s) indépendant(s) vérifié(s) à haute confiance. Comparaison insuffisante pour conclure."
        }

        val en = when {
            discrepancy -> "${"%.1f".format(independentDelta)} km difference between verified independent sources. Check module replacement/reprogramming and service history. This is an investigation flag, not proof of tampering."
            independentValues.size >= 2 -> "Verified independent sources agree within ${"%.1f".format(independentDelta)} km. This does not guarantee an authentic mileage history."
            valid.isEmpty() -> "No reliable total-odometer value was read. BCM and IPC remain unverified; no value is simulated."
            else -> "Only ${valid.size} usable mileage reading(s), representing ${independentValues.size} high-confidence verified independent ECU(s). Insufficient comparison to conclude."
        }

        return MileageAuditReport(
            timestamp = System.currentTimeMillis(),
            vin = vin,
            readings = readings,
            maxDeltaKm = if (independentValues.size >= 2) independentDelta else observedDelta,
            hasDiscrepancy = discrepancy,
            summaryEn = en,
            summaryFr = fr
        )
    }
}
