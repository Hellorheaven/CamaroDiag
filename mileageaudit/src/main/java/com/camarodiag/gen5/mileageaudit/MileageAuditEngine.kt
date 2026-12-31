
package com.camarodiag.gen5.mileageaudit

import com.camarodiag.gen5.domain.model.ConfidenceLevel
import com.camarodiag.gen5.domain.model.DiagnosticWireEvidence
import com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException
import com.camarodiag.gen5.domain.model.MileageAuditReport
import com.camarodiag.gen5.domain.model.MileageSourceReading

/**
 * Analyses only values explicitly returned by a vehicle ECU. It never invents an odometer value.
 * BCM and IPC readings count as independent only when their ECU identity and raw response have
 * actually been verified by a vehicle-specific diagnostic profile.
 */
object MileageAuditEngine {
    private val independentModuleIds = setOf("BCM", "IPC", "ECM_TOTAL_ODO")

    /** A disconnected adapter is not a simulation; neither can produce actual mileage.
     * Return null only for an available physical standard diagnostic channel. */
    enum class StandardVinStatus { SELECTION_MISSING, ECU_UNVERIFIED, MISMATCH, MATCHED }

    /** Strict admission for an already corroborated physical standard VIN.
     * A value can be attributed only to the selected, valid vehicle identity. */
    fun standardVinStatus(selectedVin: String?, verifiedEcuVin: String?): StandardVinStatus {
        fun valid(value: String?): String? = value?.trim()?.uppercase(java.util.Locale.ROOT)
            ?.takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }
        val selected = valid(selectedVin) ?: return StandardVinStatus.SELECTION_MISSING
        val observed = valid(verifiedEcuVin) ?: return StandardVinStatus.ECU_UNVERIFIED
        return if (selected == observed) StandardVinStatus.MATCHED else StandardVinStatus.MISMATCH
    }

    /** Project an audit for the selected vehicle without modifying its captured evidence or time. */
    fun forSelectedVehicle(selectedVin: String?, report: MileageAuditReport): MileageAuditReport {
        if (standardVinStatus(selectedVin, report.vin) == StandardVinStatus.MATCHED) return report
        if (report.readings.none { it.usableKmValue != null } && !report.hasDiscrepancy &&
            report.maxDeltaKm == 0.0) return report
        return evaluate(report.vin, report.readings.map { it.copy(confidence = ConfidenceLevel.UNAVAILABLE) })
            .copy(timestamp = report.timestamp)
    }

    fun unavailableStandardReading(simulationActive: Boolean, standardAvailable: Boolean,
        bridgeConnected: Boolean): MileageSourceReading? = when {
        simulationActive -> MileageSourceReading(
            "DEMO", "Demo data only", "Données de démonstration uniquement",
            "No vehicle ECU queried", null, ConfidenceLevel.UNAVAILABLE,
            "Demo mode never represents the actual vehicle mileage.",
            "Le mode démo ne représente jamais le kilométrage réel du véhicule."
        )
        standardAvailable -> null
        bridgeConnected -> MileageSourceReading(
            "J2534", "J2534 bridge (UDS only)", "Pont J2534 (UDS uniquement)",
            "Mode 01 OBD-II unavailable on this transport", null, ConfidenceLevel.UNAVAILABLE,
            "The connected PC bridge does not expose a negotiated standard OBD read channel. No odometer PID was queried.",
            "Le pont PC connecté ne propose pas de canal de lecture OBD standard négocié. Aucun PID kilométrique n'a été interrogé."
        )
        else -> MileageSourceReading(
            "NO_PHYSICAL_CONNECTION", "OBD connection unavailable", "Connexion OBD indisponible",
            "No physical standard OBD read channel", null, ConfidenceLevel.UNAVAILABLE,
            "Connect a compatible vehicle adapter to query actual odometer data. No ECU was queried.",
            "Connectez une interface véhicule compatible pour interroger le kilométrage réel. Aucun calculateur n'a été interrogé."
        )
    }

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

    enum class RouteAvailability { AVAILABLE, DISCONNECTED, SIMULATION, HARDWARE_UNSUPPORTED, RECONFIGURE_BRIDGE }
    enum class RouteEvidence { NOT_OBSERVED, RESPONSE_OBSERVED, VIN_MATCHED, VIN_RECHECKED, IDENTITY_CONFLICT }
    enum class RouteAttemptOutcome { IN_PROGRESS, COMPLETE, TIMEOUT, UNAVAILABLE, IDENTITY_UNVERIFIED,
        IDENTITY_CONFLICT, CANCELLED, TRANSPORT_ERROR, INCOMPLETE }
    data class RouteAttemptSummary(val vin:String,val route:Route,val startedAtMs:Long,
        val outcome:RouteAttemptOutcome,val stopReason:String?,val identityOnly:Boolean,
        val unsupportedDids:Int)
    data class RouteInventoryEntry(val route:Route,val availability:RouteAvailability,
        val evidence:RouteEvidence,val captureStartedAtMs:Long?,val observedVin:String?,
        val positiveDids:Int,val candidateDids:Int,val remainingDids:Int,
        val measurementStartedAtMs:Long?=null,
        val lastAttempt:RouteAttemptSummary?=null)

    /** Status of an attempted read is not proof of a physical ECU reply.
     * Keep a timeout or software refusal visible without replacing historical evidence. */
    fun summarizeRouteAttempt(pass:Exploration,running:Boolean=false):RouteAttemptSummary {
        val reason=pass.stopReason
        val outcome=when {
            pass.identityConflict->RouteAttemptOutcome.IDENTITY_CONFLICT
            running && !pass.completed && reason==null->RouteAttemptOutcome.IN_PROGRESS
            reason=="CANCELLED"->RouteAttemptOutcome.CANCELLED
            reason in setOf("UNSUPPORTED_HARDWARE","NO_PHYSICAL_CONNECTION","ROUTE_RECONFIGURATION_REQUIRED")->RouteAttemptOutcome.UNAVAILABLE
            reason?.contains("TIMEOUT")==true->RouteAttemptOutcome.TIMEOUT
            reason?.contains("TRANSPORT_ERROR")==true->RouteAttemptOutcome.TRANSPORT_ERROR
            reason?.contains("VIN_UNVERIFIED")==true->RouteAttemptOutcome.IDENTITY_UNVERIFIED
            pass.completed && pass.vinRechecked->RouteAttemptOutcome.COMPLETE
            pass.completed->RouteAttemptOutcome.IDENTITY_UNVERIFIED
            else->RouteAttemptOutcome.INCOMPLETE
        }
        val unsupported=pass.attempts.filter {
            it.did in pass.plan.dids && it.status==ReplyStatus.NEGATIVE_7F &&
                it.nrc==0x31 && corroboratedAttempt(it)!=null
        }.map { it.did }.distinct().size
        return RouteAttemptSummary(pass.plan.vin,pass.plan.route,pass.startedAtMs,outcome,reason,
            pass.plan.identityOnly,unsupported)
    }

    /** Separate the current connector capability from historical ECU evidence.
     * A route label or a previously responding module never proves that the
     * currently attached hardware supports the corresponding bus. */
    fun routeInventory(vin:String,history:List<Exploration>,
        availability:Map<Route,RouteAvailability>,
        recentAttempts:Map<Route,RouteAttemptSummary> = emptyMap()):List<RouteInventoryEntry> {
        val scoped=history.filter { it.plan.valid && it.plan.vin==vin }
        return Route.entries.map { route->
            // A software-only refusal is not a newer ECU observation.
            // Retain the last real response or rejected wire evidence.
            val actual=scoped.filter { pass ->
                pass.plan.route==route && (pass.identityConflict ||
                    pass.context.any { it.responseHex!=null || it.wireEvidence!=null } ||
                    pass.attempts.any { it.rawHex!=null || it.wireEvidence!=null })
            }
            val last=actual.maxByOrNull { it.startedAtMs }
            val historicalAttempt=scoped.filter { it.plan.route==route }.maxByOrNull { it.startedAtMs }
                ?.let { summarizeRouteAttempt(it) }
            val recent=recentAttempts[route]?.takeIf { it.vin==vin && it.route==route }
            // Prefer a live attempt at equal timestamps; historical captures
            // never turn an active read into a terminal outcome.
            val latestAttempt=if(recent!=null && (historicalAttempt==null ||
                recent.startedAtMs>=historicalAttempt.startedAtMs))recent else historicalAttempt
            val measurement=actual.filterNot { it.plan.identityOnly }.maxByOrNull { it.startedAtMs }
            val evidence=when {
                last==null->RouteEvidence.NOT_OBSERVED
                last.identityConflict->RouteEvidence.IDENTITY_CONFLICT
                last.vinRechecked->RouteEvidence.VIN_RECHECKED
                last.observedVin==vin->RouteEvidence.VIN_MATCHED
                last.linkResponseObserved->RouteEvidence.RESPONSE_OBSERVED
                else->RouteEvidence.NOT_OBSERVED
            }
            RouteInventoryEntry(route,availability[route]?:RouteAvailability.DISCONNECTED,
                evidence,last?.startedAtMs,last?.observedVin,
                measurement?.let { pass ->
                    pass.attempts.filter { it.did in pass.plan.dids &&
                        it.status==ReplyStatus.POSITIVE_62 && corroboratedAttempt(it)!=null }
                        .map { it.did }.distinct().size
                }?:0,
                measurement?.capture?.observations?.size?:0,measurement?.remainingDids?.size?:0,
                measurement?.startedAtMs,latestAttempt)
        }
    }

    /** Imported observation from an explicitly addressed diagnostic read.
     * The VIN field is the operator's vehicle context, not proof that the ECU
     * itself returned that VIN. These inputs can only generate candidates. */
    data class ParameterObservation(val route:Route,val bus:Bus,val requestId:Int,
        val responseId:Int,val did:Int,val responseHex:String)
    data class OdometerCapture(val vin:String,val timestampMs:Long,val displayedKm:Double,
        val observations:List<ParameterObservation>,val vinRechecked:Boolean=false)
    enum class CandidateScale(val kmPerCount:Double) {
        KM(1.0), TENTH_KM(0.1), HUNDREDTH_KM(0.01), KM_DIV_64(1.0/64),
        MILES(1.609344), TENTH_MILE(0.1609344), HUNDREDTH_MILE(0.01609344)
    }
    data class Candidate(val route:Route,val did:Int,val width:Int,val scale:CandidateScale,
        val beforeRaw:Long,val afterRaw:Long,val beforeKm:Double,val afterKm:Double,
        val displayDeltaKm:Double,val decodedDeltaKm:Double,val maxAbsoluteErrorKm:Double,
        val beforeTimestampMs:Long?=null,val afterTimestampMs:Long?=null,
        val vinRecheckedAtBothCaptures:Boolean=false) {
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
                else Candidate(key.route,key.did,a.width,scale,a.value,b.value,x,y,delta,change,error,
                    before.timestampMs,after.timestampMs,before.vinRechecked&&after.vinRechecked)
            }
        }.sortedWith(compareBy<Candidate> { it.maxAbsoluteErrorKm }.thenBy { it.route.ordinal }
            .thenBy { it.did }.thenBy { it.scale.ordinal })
    }

    // One explicitly selected physical route per pass. A reference route
    // is never promoted to verified ECU identity by a positive DID response.
    data class ExplorePlan(val vin:String,val route:Route,val dids:List<Int>,
        val displayedKm:Double,val notes:String="",val intervalMs:Long=100,
        val budgetMs:Long=120000,val timeoutMs:Long=2000,
        val includeFaultHistory:Boolean=true,val identityOnly:Boolean=false,
        /** Stable selected-vehicle profile context; null denotes legacy captures. */
        val vehicleContext:String?=null) {
        val valid get()=vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
            (if(identityOnly) dids.isEmpty()&&!includeFaultHistory&&displayedKm==0.0
                else dids.size in 1..500) &&
            dids.distinct().size==dids.size &&
            dids.all { it in 0..0xFFFF } && displayedKm.isFinite() &&
            displayedKm in 0.0..10_000_000.0 && notes.length<=256 &&
            intervalMs in 40..150 && budgetMs in 1000..180000 &&
            timeoutMs in 250..5000
    }
    enum class ReplyStatus { POSITIVE_62, NEGATIVE_7F, TIMEOUT, HW_UNSUPPORTED, ROUTE_RECONFIGURATION_REQUIRED, NO_PHYSICAL_CONNECTION,
        INVALID_RESPONSE, RESPONSE_PENDING_UNRESOLVED, TRANSPORT_ERROR, CANCELLED }
    data class Attempt(val timestampMs:Long,val did:Int,val attempt:Int,
        val status:ReplyStatus,val rawHex:String?,val nrc:Int?,val byteLength:Int?,
        val unsignedBe:Long?,val detail:String?,val wireEvidence:DiagnosticWireEvidence?=null)
    data class Exploration(val plan:ExplorePlan,val startedAtMs:Long,val attempts:List<Attempt>,
        val completed:Boolean,val stopReason:String?,val context:List<ContextObservation> = emptyList()) {
        val observedVin get()=(attempts.mapNotNull(::vinFromAttempt)+context.mapNotNull(::vinFromContext)).distinct().singleOrNull()
        // A correlated positive or negative reply proves communication only.
        // It does not prove the physical wiring or an independent odometer.
        val linkResponseObserved get()=context.any(::hasVinLinkResponse) ||
            attempts.any { it.did in plan.dids && corroboratedAttempt(it)!=null }
        val initialVin get()=context.filter { it.kind==ContextKind.VIN&&it.status=="POSITIVE" }
            .mapNotNull(::vinFromContext).distinct().singleOrNull()
        val finalVin get()=context.filter { it.kind==ContextKind.FINAL_VIN&&it.status=="POSITIVE" }
            .mapNotNull(::vinFromContext).distinct().singleOrNull()
        val vinRechecked get()=completed&&!identityConflict&&stopReason==null&&
            initialVin==plan.vin&&finalVin==plan.vin&&observedVin==plan.vin
        val identityConflict get()=stopReason in setOf("VIN_MISMATCH","VIN_INVALID","FINAL_VIN_MISMATCH","FINAL_VIN_INVALID")||
            context.any { it.status in setOf("VIN_MISMATCH","VIN_INVALID") }||
            context.mapNotNull { it.vin }.any { it!=plan.vin }||
            context.any { it.kind in setOf(ContextKind.VIN,ContextKind.FINAL_VIN) &&
                it.status=="POSITIVE" && vinFromContext(it)!=plan.vin }||
            attempts.any { it.did==0xF190&&it.status==ReplyStatus.POSITIVE_62&&vinFromAttempt(it)!=plan.vin }
        val capture get()=OdometerCapture(plan.vin,startedAtMs,plan.displayedKm,
            candidateObservations(this),vinRechecked)
        val remainingDids get():List<Int> {
            val groups=attempts.groupBy { it.did }
            return plan.dids.filter { terminalAttempt(groups[it].orEmpty())==null }
        }
    }
    enum class ContextKind { VIN, FINAL_VIN, GM_FAILURE_INDEX, GM_FAILURE_RECORD, UDS_SNAPSHOT_INDEX,
        UDS_SNAPSHOT, UDS_DTC_INDEX, UDS_EXTENDED }
    data class ContextObservation(val timestampMs:Long,val kind:ContextKind,
        val requestHex:String,val responseHex:String?,val status:String,val vin:String?=null,
        val detail:String?=null,val wireEvidence:DiagnosticWireEvidence?=null)
    data class ContextResult(val rows:List<ContextObservation>,val stopReason:String?)
    private fun contextHex(bytes:ByteArray)=bytes.joinToString("") { "%02X".format(java.util.Locale.ROOT,it.toInt() and 255) }
    private fun contextBytes(vararg values:Int)=values.map(Int::toByte).toByteArray()

    /** GMW3110 2010 sections 8.3 and 8.4. First inventory the records;
     * never guess slots or parameter widths. ISO 14229 snapshot inventory
     * is the fallback. Unknown data are preserved without odometer claims. */
    suspend fun collectContext(plan:ExplorePlan,includeRecords:Boolean,
        exchange:suspend (ByteArray,Long)->ByteArray,wait:suspend (Long)->Unit,
        guard:()->Unit,clock:()->Long,wallClock:()->Long,
        onUpdate:(List<ContextObservation>)->Unit={}):ContextResult {
        require(plan.valid)
        val rows=mutableListOf<ContextObservation>()
        var stop:String?=null
        val start=clock()
        val budget=minOf(plan.budgetMs,60000L)
        var tick=start
        fun left():Long{
            val now=clock()
            if(now<tick||now-start<0){stop="CLOCK_REGRESSED";return 0}
            tick=now
            return budget-(now-start)
        }
        fun append(row:ContextObservation){rows+=row;onUpdate(rows.toList());guard()}
        suspend fun read(kind:ContextKind,q:ByteArray,valid:(ByteArray)->Boolean):ByteArray?{
            if(stop!=null)return null
            guard()
            if(rows.isNotEmpty()){
                if(left()<=plan.intervalMs){if(stop==null)stop="CONTEXT_BUDGET";return null}
                wait(plan.intervalMs)
            }
            guard()
            val remaining=left()
            if(remaining<=0){if(stop==null)stop="CONTEXT_BUDGET";return null}
            val stamp=wallClock()
            val requestStart=tick
            val timeout=minOf(remaining,plan.timeoutMs)
            val reply=try{exchange(q.copyOf(),timeout)}
                catch(e:java.util.concurrent.CancellationException){throw e}
                catch(e:java.util.concurrent.TimeoutException){
                    stop="CONTEXT_TIMEOUT"
                    append(ContextObservation(stamp,kind,contextHex(q),null,"TIMEOUT",detail=e.javaClass.simpleName))
                    return null
                }
                catch(e:java.net.SocketTimeoutException){
                    stop="CONTEXT_TIMEOUT"
                    append(ContextObservation(stamp,kind,contextHex(q),null,"TIMEOUT",detail=e.javaClass.simpleName))
                    return null
                }
                catch(e:DiagnosticWireRejectedException){
                    stop="CONTEXT_WIRE_REJECTED"
                    append(ContextObservation(stamp,kind,contextHex(q),null,"WIRE_REJECTED",detail=e.cause?.javaClass?.simpleName,wireEvidence=e.evidence))
                    return null
                }
                catch(e:Exception){
                    stop="CONTEXT_TRANSPORT_ERROR"
                    append(ContextObservation(stamp,kind,contextHex(q),null,"TRANSPORT_ERROR",detail=e.javaClass.simpleName))
                    return null
                }
            val raw=if(reply.size<=4095)contextHex(reply)else null
            if(left()<=0){
                if(stop==null)stop="CONTEXT_BUDGET"
                append(ContextObservation(stamp,kind,contextHex(q),raw,"LATE_RESPONSE"));return null
            }
            guard()
            if(tick-requestStart>=timeout){
                stop="CONTEXT_TIMEOUT"
                append(ContextObservation(stamp,kind,contextHex(q),raw,"LATE_RESPONSE",detail="EXCHANGE_DEADLINE"))
                return null
            }
            if(reply.size==3&&reply[0]==0x7F.toByte()&&reply[1]==q[0]&&reply[2]!=0.toByte()){
                val nrc=reply[2].toInt() and 255
                append(ContextObservation(stamp,kind,contextHex(q),raw,"NEGATIVE_7F",detail="NRC_%02X".format(nrc)))
                if(nrc !in setOf(0x11,0x12,0x31))stop="CONTEXT_NRC_%02X".format(nrc)
                return null
            }
            if(reply.size !in 2..4095||!valid(reply)){
                stop="INVALID_CONTEXT_RESPONSE"
                append(ContextObservation(stamp,kind,contextHex(q),raw,"INVALID_RESPONSE",
                    detail=if(reply.size>4095)"APPLICATION_OVERSIZE" else "APPLICATION_CORRELATION"));return null
            }
            val vin=if(kind==ContextKind.VIN)reply.copyOfRange(q.size,reply.size).toString(Charsets.US_ASCII)else null
            if(vin!=null&&!vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))stop="VIN_INVALID"
            else if(vin!=null&&vin!=plan.vin)stop="VIN_MISMATCH"
            append(ContextObservation(stamp,kind,contextHex(q),raw,
                if(stop==null)"POSITIVE"else requireNotNull(stop),vin))
            return reply
        }
        fun echoes(q:ByteArray,reply:ByteArray,echo:Int):Boolean =
            reply.size>=1+echo&&(reply[0].toInt() and 255) == ((q[0].toInt() and 255)+0x40) &&
                (1..echo).all { reply[it]==q[it] }
        val udsVin=contextBytes(0x22,0xF1,0x90)
        val gmVin=contextBytes(0x1A,0x90)
        val first=read(ContextKind.VIN,udsVin){it.size==20&&echoes(udsVin,it,2)}
        if(first==null&&stop==null)read(ContextKind.VIN,gmVin){it.size==19&&echoes(gmVin,it,1)}
        if(!includeRecords||!plan.includeFaultHistory||stop!=null)return ContextResult(rows.toList(),stop)
        val index=contextBytes(0x12,1)
        val gm=read(ContextKind.GM_FAILURE_INDEX,index){
            it.size>=3&&echoes(index,it,1)&&(it[2].toInt() and 255) in 0..1&&(it.size-3)%4==0
        }
        if(gm!=null){
            val ids=gm.drop(3).chunked(4).map { it.toByteArray() }
            if(ids.size>32||ids.map(::contextHex).distinct().size!=ids.size){
                return ContextResult(rows.toList(),"FAILURE_INDEX_LIMIT_OR_DUPLICATE")
            }
            for(id in ids){
                val q=contextBytes(0x12,2)+id
                read(ContextKind.GM_FAILURE_RECORD,q){echoes(q,it,5)}
                if(stop!=null)break
            }
        }else if(stop==null){
            val q=contextBytes(0x19,3)
            val snapshots=read(ContextKind.UDS_SNAPSHOT_INDEX,q){echoes(q,it,1)&&(it.size-2)%4==0}
            if(snapshots!=null){
                val ids=snapshots.drop(2).chunked(4).map { it.toByteArray() }
                if(ids.size>32||ids.map(::contextHex).distinct().size!=ids.size)
                    return ContextResult(rows.toList(),"SNAPSHOT_INDEX_LIMIT_OR_DUPLICATE")
                for(id in ids){
                    if((id[3].toInt() and 255)==0xFF)continue
                    val request=contextBytes(0x19,4)+id
                    // Status byte precedes the echoed snapshot record number.
                    read(ContextKind.UDS_SNAPSHOT,request){
                        it.size>=8&&echoes(request,it,4)&&it[6]==id[3]
                    }
                    if(stop!=null)break
                }
            }
            // Extended data are not indexed by snapshot record number.
            // Use an independently advertised DTC list and request all
            // extended records for each exact DTC (ISO 14229 19 06 FF).
            // Preserve the result without guessing manufacturer record widths.
            if(stop==null){
                val dtcQuery=contextBytes(0x19,2,0xFF)
                val dtcs=read(ContextKind.UDS_DTC_INDEX,dtcQuery){
                    it.size>=3&&echoes(dtcQuery,it,1)&&(it.size-3)%4==0&&
                        it.drop(3).chunked(4).all { entry->
                            ((entry[3].toInt() and 255) and (it[2].toInt() and 255).inv())==0
                        }
                }
                if(dtcs!=null){
                    val codes=dtcs.drop(3).chunked(4).map { it.take(3).toByteArray() }
                    if(codes.size>32||codes.map(::contextHex).distinct().size!=codes.size)
                        return ContextResult(rows.toList(),"DTC_INDEX_LIMIT_OR_DUPLICATE")
                    for(code in codes){
                        if(code.all { it==0.toByte() })continue
                        val request=contextBytes(0x19,6)+code+contextBytes(0xFF)
                        read(ContextKind.UDS_EXTENDED,request){it.size>=6&&echoes(request,it,4)}
                        if(stop!=null)break
                    }
                }
            }
        }
        return ContextResult(rows.toList(),stop)
    }

    /** A numeric DID without a verified definition is not a lifetime counter.
     * The same numeric encoding can represent a trip, a cycle, or lifetime data. */
    enum class HourScope { LIFETIME, CURRENT_CYCLE, UNKNOWN }
    data class HourObservation(val route:Route,val did:Int,val raw:Long,val hours:Double,
        val scope:HourScope,val definitionReference:String?)
    fun usageAverageKmh(km:Double,hours:HourObservation):Double? =
        if(km.isFinite()&&km>=0&&hours.scope==HourScope.LIFETIME&&
            !hours.definitionReference.isNullOrBlank()&&hours.hours.isFinite()&&hours.hours>0)
            (km/hours.hours).takeIf { it.isFinite() } else null
    fun candidateConversions(attempt:Attempt):Map<CandidateScale,Double> {
        // Even a standalone hypothesis needs a consistent raw ECU reply.
        // Unlike the pass-aware overload, this cannot prove retry or VIN context.
        if(attempt.status!=ReplyStatus.POSITIVE_62||attempt.byteLength !in 3..4||
            corroboratedAttempt(attempt)==null)return emptyMap()
        val raw=attempt.unsignedBe?:return emptyMap()
        if(raw<0||raw>=(if(attempt.byteLength==3)0xFFFFFFL else 0xFFFFFFFFL))return emptyMap()
        return CandidateScale.entries.associateWith { raw*it.kmPerCount }
    }

    /** A terminal reply must match its PDU and the exact permitted retry
     * sequence. A positive after a terminal NRC or transport error is not
     * evidence of a valid acquisition. */
    private fun terminalAttempt(rows:List<Attempt>):Attempt? {
        val last=rows.lastOrNull()?:return null
        if(corroboratedAttempt(last)==null ||
            !(last.status==ReplyStatus.POSITIVE_62 ||
                last.status==ReplyStatus.NEGATIVE_7F && last.nrc==0x31) ||
            rows.size!=last.attempt ||
            rows.dropLast(1).any {
                it.attempt!=1 || it.status!=ReplyStatus.NEGATIVE_7F ||
                    it.nrc !in setOf(0x21,0x22) || corroboratedAttempt(it)==null
            })return null
        return last
    }

    private fun candidateFromTerminal(plan:ExplorePlan,attempt:Attempt):ParameterObservation? {
        if(attempt.status!=ReplyStatus.POSITIVE_62)return null
        val raw=attempt.rawHex?:return null
        val observation=ParameterObservation(plan.route,plan.route.bus,plan.route.tx,plan.route.rx,attempt.did,raw)
        val decoded=decodeCandidate(observation)?:return null
        if(decoded.width!=attempt.byteLength || decoded.value!=attempt.unsignedBe)return null
        return observation
    }

    /** Parse pass-wide identity once, and group terminal rows once per pass.
     * No inconsistent or unplanned attempt can enter correlation. */
    private fun candidateObservations(report:Exploration):List<ParameterObservation> {
        val plan=report.plan
        if(!plan.valid || plan.identityOnly || report.identityConflict)return emptyList()
        val planned=plan.dids.toSet()
        return report.attempts.groupBy { it.did }.mapNotNull { (did,rows)->
            if(did !in planned)null else terminalAttempt(rows)?.let { candidateFromTerminal(plan,it) }
        }
    }

    /** Shared eligibility for interactive hypotheses and exported evidence. */
    private fun candidateObservation(report:Exploration,attempt:Attempt):ParameterObservation? {
        val plan=report.plan
        if(!plan.valid || plan.identityOnly || report.identityConflict || attempt.did !in plan.dids ||
            terminalAttempt(report.attempts.filter { it.did==attempt.did })!=attempt)return null
        return candidateFromTerminal(plan,attempt)
    }

    fun candidateConversions(report:Exploration,attempt:Attempt):Map<CandidateScale,Double> {
        val observation=candidateObservation(report,attempt)?:return emptyMap()
        val decoded=decodeCandidate(observation)?:return emptyMap()
        return CandidateScale.entries.associateWith { decoded.value*it.kmPerCount }
    }

    /** A later unrelated or disjoint partial pass must not hide an earlier
     * comparable capture. Match VIN verification level as well as ECU scope. */
    fun selectComparisonBaseline(history:List<Exploration>,after:Exploration):Exploration? {
        val current=after.capture
        if(current.observations.isEmpty())return null
        val keys=current.observations.map { it.did to decodeCandidate(it)?.width }.toSet()
        return history.asSequence().filter {
            it.plan.vin==after.plan.vin && it.plan.route==after.plan.route &&
                it.vinRechecked==after.vinRechecked && !it.identityConflict &&
                it.startedAtMs<after.startedAtMs &&
                after.plan.displayedKm-it.plan.displayedKm>=2.0
        }.sortedByDescending { it.startedAtMs }.firstOrNull {
            it.capture.observations.any { row->(row.did to decodeCandidate(row)?.width) in keys }
        }
    }

    enum class ComparisonOutcome {
        NO_BASELINE, WIDTH_CHANGED, DISPLAY_DECREASED, DISTANCE_TOO_SHORT,
        COUNTER_UNCHANGED, COUNTER_DECREASED, NO_MATCHING_SCALE, CORRELATED
    }

    /** Explain rejected hypotheses as well as successful correlations.
     * Raw counter changes are not necessarily distance or lifetime data. */
    data class DidComparison(val did:Int,val width:Int,val afterRaw:Long,
        val outcome:ComparisonOutcome,val beforeTimestampMs:Long?=null,
        val beforeRaw:Long?=null,val beforeWidth:Int?=null,val displayDeltaKm:Double?=null,
        val candidates:List<Candidate> = emptyList())

    /**
     * Use the newest comparable baseline per DID/width. A newer eligible
     * counter that fails the distance test must not be hidden by an older
     * agreeing value. Short drives and changed widths do not qualify.
     */
    fun reviewHistory(history:List<Exploration>,after:Exploration):List<DidComparison> {
        val current=after.capture
        // Legacy v1/v2 captures have no selected-profile provenance. Keep
        // their raw evidence viewable, but never infer a cross-capture match.
        if(current.observations.isEmpty()||after.plan.vehicleContext==null||after.identityConflict)return emptyList()
        val wanted=current.observations.mapNotNull { row->
            decodeCandidate(row)?.let { row.did to (row to it) }
        }.toMap()
        data class Baseline(val capture:OdometerCapture,val row:ParameterObservation,val counter:RawCounter)
        val sameWidth=mutableMapOf<Int,Baseline>()
        val anyWidth=mutableMapOf<Int,Baseline>()
        val eligible=mutableMapOf<Int,Baseline>()
        val prior=history.filter {
            it.plan.valid && it.plan.vin==after.plan.vin && it.plan.route==after.plan.route &&
                it.plan.vehicleContext==after.plan.vehicleContext &&
                it.vinRechecked==after.vinRechecked && !it.identityConflict &&
                it.startedAtMs>=0 && it.startedAtMs<after.startedAtMs
        }.sortedByDescending { it.startedAtMs }
        for(pass in prior) {
            val capture=pass.capture
            for(row in capture.observations) {
                val expected=wanted[row.did]?.second?:continue
                val counter=decodeCandidate(row)?:continue
                val baseline=Baseline(capture,row,counter)
                anyWidth.putIfAbsent(row.did,baseline)
                if(counter.width!=expected.width)continue
                sameWidth.putIfAbsent(row.did,baseline)
                if(current.displayedKm-capture.displayedKm>=2.0)
                    eligible.putIfAbsent(row.did,baseline)
            }
            if(eligible.keys.containsAll(wanted.keys))break
        }
        return wanted.map { (did,pair)->
            val (row,now)=pair
            val comparable=eligible[did]
            val previous=comparable?:sameWidth[did]?:anyWidth[did]
            val delta=previous?.let { current.displayedKm-it.capture.displayedKm }
            val candidates=if(comparable!=null && now.value>comparable.counter.value)
                correlateOdometer(comparable.capture.copy(observations=listOf(comparable.row)),
                    current.copy(observations=listOf(row))) else emptyList()
            val outcome=when {
                previous==null->ComparisonOutcome.NO_BASELINE
                previous.counter.width!=now.width->ComparisonOutcome.WIDTH_CHANGED
                comparable==null && delta!=null && delta<0.0->ComparisonOutcome.DISPLAY_DECREASED
                comparable==null->ComparisonOutcome.DISTANCE_TOO_SHORT
                now.value==previous.counter.value->ComparisonOutcome.COUNTER_UNCHANGED
                now.value<previous.counter.value->ComparisonOutcome.COUNTER_DECREASED
                candidates.isEmpty()->ComparisonOutcome.NO_MATCHING_SCALE
                else->ComparisonOutcome.CORRELATED
            }
            DidComparison(did,now.width,now.value,outcome,previous?.capture?.timestampMs,
                previous?.counter?.value,previous?.counter?.width,delta,candidates)
        }.sortedBy { it.did }
    }

    /** Same adjudication for the UI, portable evidence and candidate lists. */
    fun correlateHistory(history:List<Exploration>,after:Exploration):List<Candidate> =
        reviewHistory(history,after).flatMap { it.candidates }.sortedWith(
            compareBy<Candidate>{it.maxAbsoluteErrorKm}.thenBy { it.route.ordinal }
                .thenBy { it.did }.thenBy { it.scale.ordinal })

    /** Select only explicitly observed counters, never guess a DID to transmit.
     * When narrowing the next pass, keep all raw counters as a fallback if
     * the displayed value does not fit any supported distance scale. */
    fun distanceCompatibleDids(report:Exploration,toleranceKm:Double=2.0):List<Int> {
        require(toleranceKm.isFinite()&&toleranceKm in 0.05..2.0)
        return report.capture.observations.mapNotNull { row->
            val counter=decodeCandidate(row)?:return@mapNotNull null
            row.did.takeIf { CandidateScale.entries.any { scale->
                kotlin.math.abs(counter.value*scale.kmPerCount-report.plan.displayedKm)<=toleranceKm
            } }
        }.distinct()
    }

    private fun rawBytes(raw:String?):ByteArray? {
        if(raw==null || raw.length !in 2..8190 || raw.length%2!=0 ||
            !raw.matches(Regex("[0-9A-Fa-f]+")))return null
        return ByteArray(raw.length/2){ i->raw.substring(i*2,i*2+2).toInt(16).toByte() }
    }

    /** Reconstruct the classified application response rather than trusting imported metadata. */
    private fun corroboratedAttempt(row:Attempt):Attempt? {
        if(row.wireEvidence!=null || row.did !in 0..0xFFFF || row.attempt !in 1..2 ||
            row.status !in setOf(ReplyStatus.POSITIVE_62,ReplyStatus.NEGATIVE_7F,
                ReplyStatus.RESPONSE_PENDING_UNRESOLVED))return null
        val bytes=rawBytes(row.rawHex)?:return null
        val decoded=classifyAttempt(row.did,row.attempt,row.timestampMs,bytes)
        return decoded.takeIf { it.status==row.status && it.nrc==row.nrc &&
            it.byteLength==row.byteLength && it.unsignedBe==row.unsignedBe }
    }

    private fun hasVinLinkResponse(row:ContextObservation):Boolean {
        if(row.wireEvidence!=null || row.kind !in setOf(ContextKind.VIN,ContextKind.FINAL_VIN))return false
        val request=row.requestHex.uppercase(java.util.Locale.ROOT)
        val prefix=when(request) {
            "22F190"->"62F190"
            "1A90"->"5A90"
            else->return false
        }
        val raw=row.responseHex?.uppercase(java.util.Locale.ROOT)?:return false
        if(rawBytes(raw)==null)return false
        return when(row.status) {
            "POSITIVE","VIN_MISMATCH","VIN_INVALID"->raw.length==prefix.length+34 && raw.startsWith(prefix)
            "NEGATIVE_7F"->raw.length==6 && raw.startsWith("7F"+request.take(2)) && raw.takeLast(2)!="00"
            else->false
        }
    }

    private fun vinFromContext(row:ContextObservation):String? {
        if(!hasVinLinkResponse(row) || row.status !in setOf("POSITIVE","VIN_MISMATCH"))return null
        val prefix=when(row.requestHex.uppercase(java.util.Locale.ROOT)){
            "22F190"->"62F190"
            "1A90"->"5A90"
            else->return null
        }
        val raw=row.responseHex?:return null
        if(raw.length!=prefix.length+34 || !raw.startsWith(prefix,ignoreCase=true) ||
            !raw.matches(Regex("[0-9A-Fa-f]+")))return null
        val vin=raw.substring(prefix.length).chunked(2).map { it.toInt(16).toChar() }.joinToString("")
        return vin.takeIf { it==row.vin && it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }
    }

    private fun vinFromAttempt(row:Attempt):String? {
        if(row.did!=0xF190||row.status!=ReplyStatus.POSITIVE_62||row.byteLength!=17||
            corroboratedAttempt(row)==null)return null
        val raw=row.rawHex?:return null
        if(raw.length!=40||!raw.startsWith("62F190",ignoreCase=true)||
            !raw.matches(Regex("[0-9A-Fa-f]+")))return null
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
        if(reply.size !in 3..4095)return row(ReplyStatus.INVALID_RESPONSE,detail=
            if(reply.size>4095)"APPLICATION_OVERSIZE" else "APPLICATION_LENGTH")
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
        onUpdate:(Exploration)->Unit={},
        unavailableStatus:ReplyStatus=ReplyStatus.HW_UNSUPPORTED):Exploration {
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
            require(unavailableStatus in setOf(ReplyStatus.HW_UNSUPPORTED,ReplyStatus.ROUTE_RECONFIGURATION_REQUIRED,
                ReplyStatus.NO_PHYSICAL_CONNECTION))
            stop=if(unavailableStatus==ReplyStatus.HW_UNSUPPORTED)"UNSUPPORTED_HARDWARE"else unavailableStatus.name
            scope.dids.forEach { append(Attempt(wall,it,1,unavailableStatus,null,null,null,null,stop)) }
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
                    val requestStart=lastTick
                    val timeout=minOf(left,scope.timeoutMs)
                    val row=try{
                        val reply=read(did,timeout)
                        requireCurrent()
                        if(remaining()<=0){
                            if(stop==null)stop="BUDGET_EXHAUSTED"
                            classifyAttempt(did,attempt,stamp,reply).copy(status=ReplyStatus.INVALID_RESPONSE,
                                unsignedBe=null,detail="LATE_RESPONSE")
                        }else if(lastTick-requestStart>=timeout){
                            stop="TIMEOUT"
                            classifyAttempt(did,attempt,stamp,reply).copy(status=ReplyStatus.TIMEOUT,
                                unsignedBe=null,detail="LATE_RESPONSE")
                        }else classifyAttempt(did,attempt,stamp,reply)
                    }catch(e:java.util.concurrent.CancellationException){throw e}
                    catch(e:java.util.concurrent.TimeoutException){
                        Attempt(stamp,did,attempt,ReplyStatus.TIMEOUT,null,null,null,null,e.javaClass.simpleName)
                    }catch(e:java.net.SocketTimeoutException){
                        Attempt(stamp,did,attempt,ReplyStatus.TIMEOUT,null,null,null,null,e.javaClass.simpleName)
                    }catch(e:DiagnosticWireRejectedException){
                        Attempt(stamp,did,attempt,ReplyStatus.INVALID_RESPONSE,null,null,null,null,"WIRE_REJECTED",e.evidence)
                    }catch(e:Exception){
                        Attempt(stamp,did,attempt,ReplyStatus.TRANSPORT_ERROR,null,null,null,null,e.javaClass.simpleName)
                    }
                    append(row)
                    requireCurrent()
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
            requireCurrent()
        }catch(e:java.util.concurrent.CancellationException){
            stop="CANCELLED";onUpdate(snapshot());throw e
        }catch(e:Exception){stop="CONTEXT_OR_TRANSPORT_ERROR";onUpdate(snapshot());throw e}
        return snapshot(stop==null)
    }

    // A single row model feeds CSV and JSONL. Keep the entire pass identity,
    // including unsupported routes, cancelled passes and raw fault records.
    private val exportColumns="timestamp_ms,vin,vehicle_profile_context,observed_vin,ecu_name,req_id,resp_id,bus_type,did_hex,attempt,status,nrc_hex,raw_hex,byte_length,decoded_u16_be,decoded_u24_be,decoded_u32_be,dash_km_ref,notes,detail,ecu_identity_verified,independent_storage_verified,pass_completed,stop_reason,kind,request_hex,pass_started_ms,initial_vin,final_vin,vin_rechecked,link_response_observed,identity_conflict,context_vin_status,candidate_correlation_eligible,wire_transport,wire_text,wire_original_characters,wire_truncated,event_index,comparison_before_started_ms,comparison_before_raw,comparison_after_raw,comparison_display_delta_km,comparison_scales,fault_history_requested,identity_only,comparison_outcome,comparison_review_before_width,comparison_vin_rechecked,comparison_exclusion_reason".split(',')
    private fun exportRows(report:Exploration,history:List<Exploration>):List<List<Any?>> {
        val p=report.plan
        val comparisons=reviewHistory(history,report).associateBy { it.did }
        // These describe the entire pass and must not be re-parsed for every exported row.
        val observedVin=report.observedVin
        val initialVin=report.initialVin
        val finalVin=report.finalVin
        val vinRechecked=report.vinRechecked
        val identityConflict=report.identityConflict
        val linkResponseObserved=report.linkResponseObserved
        val candidateRows=report.capture.observations.map { it.did }.toSet()
        fun row(timestamp:Long,did:String?,attempt:Int?,status:String,nrc:String?,raw:String?,
            width:Int?,number:Long?,detail:String?,kind:String,request:String?,numeric:Boolean,wire:DiagnosticWireEvidence?=null,candidate:Boolean=false)=listOf(
            timestamp,p.vin,p.vehicleContext,observedVin,p.route.name,p.route.tx.toString(16).uppercase(),
            p.route.rx.toString(16).uppercase(),p.route.bus.name,did,attempt,status,nrc,raw,width,
            number.takeIf { numeric&&width==2 },number.takeIf { numeric&&width==3 },
            number.takeIf { numeric&&width==4 },p.displayedKm.takeUnless { p.identityOnly },p.notes,detail,false,false,
            report.completed,report.stopReason,kind,request,report.startedAtMs,initialVin,finalVin,
            vinRechecked,linkResponseObserved,identityConflict,
            when {
                identityConflict -> "CONFLICT"
                vinRechecked -> "RECHECKED"
                initialVin==p.vin && finalVin==p.vin -> "BOTH_OBSERVED_INCOMPLETE"
                initialVin==p.vin -> "INITIAL_ONLY"
                finalVin==p.vin -> "FINAL_ONLY"
                else -> "UNVERIFIED"
            },
            candidate,
            wire?.transport,wire?.text,wire?.originalCharacters,wire?.truncated)
        fun contextRow(c:ContextObservation):List<Any?> =
            row(c.timestampMs,null,1,c.status,c.responseHex?.takeIf { it.length==6&&it.startsWith("7F") }?.takeLast(2),
                c.responseHex,c.responseHex?.length?.div(2),null,c.detail,c.kind.name,c.requestHex,false,c.wireEvidence)
        // The wall clock may jump or have identical timestamps. Preserve
        // actual phase order rather than sorting evidence by wall time.
        val rows=report.context.filter { it.kind!=ContextKind.FINAL_VIN }.map(::contextRow)+report.attempts.map { a->
            val decoded=corroboratedAttempt(a)?.takeIf {
                a.did in p.dids && it.status==ReplyStatus.POSITIVE_62
            }
            row(a.timestampMs,a.did.toString(16).uppercase().padStart(4,'0'),a.attempt,a.status.name,
                a.nrc?.toString(16)?.uppercase()?.padStart(2,'0'),a.rawHex,a.byteLength,decoded?.unsignedBe,a.detail,
                "DID","22%04X".format(a.did),decoded!=null,a.wireEvidence,
                decoded!=null && a.did in candidateRows)
        }+report.context.filter { it.kind==ContextKind.FINAL_VIN }.map(::contextRow)
        return rows.ifEmpty { listOf(row(report.startedAtMs,null,null,report.stopReason?:"NO_OBSERVATIONS",
            null,null,null,null,null,"PASS",null,false)) }.mapIndexed { index,values->
            val did=(values[exportColumns.indexOf("did_hex")] as? String)?.toIntOrNull(16)
            val review=if(values[exportColumns.indexOf("candidate_correlation_eligible")]==true)comparisons[did] else null
            val candidates=review?.candidates.orEmpty()
            values+listOf(index+1,review?.beforeTimestampMs,review?.beforeRaw,review?.afterRaw,
                review?.displayDeltaKm,candidates.takeIf { it.isNotEmpty() }?.joinToString("|"){it.scale.name},
                p.includeFaultHistory,p.identityOnly,review?.outcome?.name,review?.beforeWidth,
                candidates.takeIf{it.isNotEmpty()}?.all{it.vinRecheckedAtBothCaptures},
                when {
                    values[exportColumns.indexOf("candidate_correlation_eligible")] != true -> null
                    report.identityConflict -> "IDENTITY_CONFLICT"
                    p.vehicleContext == null -> "LEGACY_PROFILE_UNKNOWN"
                    review == null -> "NO_COMPARABLE_BASELINE"
                    else -> null
                })
        }
    }
    fun explorationCsv(report:Exploration):String=explorationsCsv(listOf(report))
    fun explorationsCsv(reports:List<Exploration>):String {
        require(reports.size in 1..(MileageHistoryCodec.MAX_PASSES+1)&&
            reports.map { it.plan.vin }.distinct().size==1 &&
            reports.map { it.plan.vehicleContext }.distinct().size==1)
        fun cell(value:Any?):String {
            val raw=value?.toString().orEmpty()
            val safe=if(raw.firstOrNull() in listOf('\t','\r','\n') ||
                raw.trimStart().firstOrNull() in listOf('=','+','-','@'))"'"+raw else raw
            return "\""+safe.replace("\"","\"\"")+"\""
        }
        return buildString {
            append(exportColumns.joinToString(","));append("\r\n")
            reports.forEachIndexed { index,report->exportRows(report,reports.take(index)).forEach { row->
                append(row.joinToString(","){cell(it)});append("\r\n")
            } }
        }
    }
    private fun json(value:Any?):String=when(value){
        null->"null"
        is Boolean,is Int,is Long->value.toString()
        is Double->if(value.isFinite())value.toString()else "null"
        else->buildString {
            append('"')
            for(c in value.toString())when(c){
                '"'->append("\\\"")
                '\\'->append("\\\\")
                else->if(c.code<32||c.isSurrogate())append("\\u%04X".format(c.code))else append(c)
            }
            append('"')
        }
    }

    /** Snapshot of all configured reference routes, not a fresh vehicle scan.
     * Historical evidence is clearly dated and cannot qualify ECU storage. */
    fun routeInventoryJson(vin:String,generatedAtMs:Long,entries:List<RouteInventoryEntry>,
        vehicleContext:String?=null):String {
        require(vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))&&generatedAtMs>=0)
        require(entries.map { it.route }.toSet()==Route.entries.toSet()&&entries.size==Route.entries.size)
        fun obj(fields:List<Pair<String,Any?>>)=fields.joinToString(",",prefix="{",postfix="}"){
            (key,value)->json(key)+":"+json(value)
        }
        val header=obj(listOf("schema" to "camarodiag-mileage-route-inventory-v1",
            "selected_vin" to vin,"vehicle_profile_context" to vehicleContext,
            "generated_at_ms" to generatedAtMs,
            "fresh_ecu_scan" to false,"reference_routes_only" to true,
            "independent_storage_verified" to false))
        return header.dropLast(1)+",\"routes\":["+
            entries.sortedBy { it.route.ordinal }.joinToString(","){entry->
                val route=entry.route
                obj(listOf("route" to route.name,"request_can_id" to "%03X".format(java.util.Locale.ROOT,route.tx),
                    "response_can_id" to "%03X".format(java.util.Locale.ROOT,route.rx),
                    "bus" to route.bus.name,"protocol_number" to route.stnProtocol,
                    "current_connector_availability" to entry.availability.name,
                    "historical_evidence" to entry.evidence.name,
                    "evidence_timestamp_ms" to entry.captureStartedAtMs,
                    "observed_vin" to entry.observedVin,
                    "measurement_timestamp_ms" to entry.measurementStartedAtMs,
                    "positive_dids" to entry.positiveDids,"candidate_dids" to entry.candidateDids,
                    "remaining_dids" to entry.remainingDids,
                    "last_attempt_timestamp_ms" to entry.lastAttempt?.startedAtMs,
                    "last_attempt_outcome" to entry.lastAttempt?.outcome?.name,
                    "last_attempt_stop_reason" to entry.lastAttempt?.stopReason,
                    "last_attempt_identity_only" to entry.lastAttempt?.identityOnly,
                    "last_attempt_unsupported_dids" to entry.lastAttempt?.unsupportedDids,
                    "independent_storage_verified" to false))
            }+"]}"
    }

    fun explorationsJsonl(reports:List<Exploration>):String {
        require(reports.size in 1..(MileageHistoryCodec.MAX_PASSES+1)&&
            reports.map { it.plan.vin }.distinct().size==1 &&
            reports.map { it.plan.vehicleContext }.distinct().size==1)
        return buildString {
            reports.forEachIndexed { index,report->exportRows(report,reports.take(index)).forEach { row->
                append(exportColumns.zip(row).joinToString(",",prefix="{",postfix="}"){(key,value)->
                    json(key)+":"+json(value)
                });append('\n')
            } }
        }
    }

    fun evaluate(vin: String, readings: List<MileageSourceReading>): MileageAuditReport {
        val valid = readings.filter { it.usableKmValue != null }

        val eligible = valid.filter {
            !it.profileEvidenceReference.isNullOrBlank() &&
                it.confidence == ConfidenceLevel.HIGH &&
                it.moduleId.uppercase(java.util.Locale.ROOT) in independentModuleIds
        }.groupBy { it.moduleId.uppercase(java.util.Locale.ROOT) }
        // Multiple different values from one ECU are not independent sources.
        // Do not choose an arbitrary reading to manufacture agreement or an alert.
        val conflictingModules = eligible.filterValues { rows ->
            rows.mapNotNull { it.kmValue }.distinct().size > 1
        }.keys.sorted()
        val independent = eligible.filterKeys { it !in conflictingModules }
            .values.map { it.first() }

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
            summaryEn = en + if (conflictingModules.isEmpty()) "" else
                " Conflicting readings within the same ECU excluded from independent comparison: " +
                    conflictingModules.joinToString(", ") + ".",
            summaryFr = fr + if (conflictingModules.isEmpty()) "" else
                " Lectures contradictoires d'un même calculateur exclues de la comparaison indépendante : " +
                    conflictingModules.joinToString(", ") + "."
        )
    }
}
