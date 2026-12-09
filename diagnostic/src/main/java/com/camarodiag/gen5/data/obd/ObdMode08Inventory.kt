package com.camarodiag.gen5.data.obd

import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Supported control tests only, not evidence of a successful actuation. */
data class ObdMode08Page(val base: Int, val command: String, val rawResponse: String,
    val positiveRecords: List<List<Int>>, val recordsByResponder: Map<String, List<Int>> = emptyMap(),
    val rawAttempts: List<String> = listOf(rawResponse))
data class ObdMode08Inventory(val supportedTests: Set<Int>, val complete: Boolean,
    val pages: List<ObdMode08Page>, val physicalResponder: String? = null,
    val supportedTestsByResponder: Map<String, Set<Int>> = emptyMap())

/** SAE J1979-DA OCT2011 Annex F, table F1. Documentary names, not TX permissions. */
object ObdMode08Definition {
    const val REFERENCE = "SAE-J1979DA-2011-F1"

    // Availability is not permission. UNKNOWN is required when the bitmap
    // is missing or not attributable; silence is not an unsupported TID.
    enum class TidStatus { UNKNOWN, UNSUPPORTED, SUPPORTED_VERIFIED, PROVISIONAL_UNVERIFIED, SPEC_INCOMPLETE }
    data class TidEvent(val tid:Int,val status:TidStatus,val nrc:Int?,val reason:String,
        val rawResponse:String,val responder:String? = null) {
        val retryAllowed:Boolean get() = false
        // This is a read-only evidence model; TID 01 has a separate guarded recipe.
        val executionAuthorized:Boolean get() = false
    }
    fun status(tid:Int,advertised:Boolean?):TidStatus = when {
        tid !in 1..255 || tid%32==0 || advertised==null -> TidStatus.UNKNOWN
        !advertised -> TidStatus.UNSUPPORTED
        tid==1 -> TidStatus.SUPPORTED_VERIFIED
        else -> TidStatus.PROVISIONAL_UNVERIFIED
    }

    /** One admitted inventory page. Invalid layouts yield unknown, not absent. */
    internal fun bitmapSupport(tid:Int,basis:Int,legacy:Boolean,payload:List<Int>):Boolean? {
        val offset=if(legacy)3 else 2
        if(basis !in 0..0xE0 || basis%32!=0 || tid !in (basis+1)..(basis+31) ||
            payload.size!=offset+4 || payload.any { it !in 0..255 } ||
            payload[0]!=0x48 || payload[1]!=basis ||
            (legacy&&payload[2]!=0) || (basis==0xE0&&payload.last() and 1!=0))return null
        val bit=tid-basis-1
        return payload[offset+bit/8] and (0x80 shr (bit%8))!=0
    }

    /** Only for a request-correlated, single-source application PDU from
     * an already retained exchange. NRCs echo service, not TID: never
     * assign an unsolicited or inventory NRC to TID 02/03. No TX here. */
    fun observeTid(tid:Int,advertised:Boolean?,raw:String,pdu:List<Int>?,
        responder:String?=null,correlated:Boolean=false):TidEvent {
        val initial=status(tid,advertised)
        val nrc=pdu?.takeIf { correlated && tid in 1..255 && tid%32!=0 &&
            it.size==3 && it[0]==0x7F && it[1]==8 && it[2] in 1..255 }?.get(2)
        val next=when(nrc){
            0x11,0x12 -> TidStatus.UNSUPPORTED
            0x13,0x31 -> TidStatus.SPEC_INCOMPLETE
            else -> initial
        }
        val reason=when(nrc){
            0x11 -> "SERVICE_NOT_SUPPORTED"
            0x12 -> "SUBFUNCTION_NOT_SUPPORTED"
            0x13 -> "INVALID_LENGTH_OR_FORMAT"
            0x31 -> "REQUEST_OUT_OF_RANGE"
            0x22 -> "CONDITIONS_NOT_CORRECT"
            0x33 -> "SECURITY_ACCESS_DENIED"
            0x78 -> "RESPONSE_PENDING"
            null -> "UNVERIFIED_RESPONSE"
            else -> "ECU_REFUSAL"
        }
        return TidEvent(tid,next,nrc,reason,raw,responder)
    }

    /** Project only admitted inventory pages. Unknown first-page sources
     * remain UNKNOWN; later advertised controls retain their own raw page.
     * Anonymous bitmaps are observations, not physical attribution. */
    fun inventoryEvents(inventory:ObdMode08Inventory):List<TidEvent> {
        val first=inventory.pages.singleOrNull { it.base==0 }
        fun event(tid:Int,source:String?,advertised:Boolean?,page:ObdMode08Page?)=
            TidEvent(tid,status(tid,advertised),null,"INVENTORY_ONLY",page?.rawResponse.orEmpty(),source)
        val rows=mutableListOf<TidEvent>()
        // Rebuild every attributed page from its retained raw reply, not
        // from the derived bitmap alone. Late or rejected pages have no
        // admitted record and cannot establish support or absence.
        fun verifiedPage(page:ObdMode08Page?,source:String):List<Int>? {
            page ?: return null
            if(page.base !in 0..0xE0 || page.base%32!=0 ||
                page.command!="08%02X".format(Locale.ROOT,page.base) ||
                SafeObdRequestPolicy.hasDiagnosticAdapterFailure(page.rawResponse))return null
            val admitted=page.recordsByResponder[source] ?: return null
            val clean=withoutEcho(page.rawResponse,page.command)
            if(!ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)&&
                inventory.physicalResponder!=source)return null
            val raw=singleSourcePdu(clean,source,inventory.physicalResponder) ?: return null
            return raw.takeIf { it==admitted&&bitmapSupport(page.base+1,page.base,false,it)!=null }
        }
        fun verifiedChain(base:Int,source:String):List<Int>? {
            for(previous in 0 until base step 32) {
                val pdu=verifiedPage(inventory.pages.singleOrNull { it.base==previous },source) ?: return null
                if(pdu.last() and 1==0)return null
            }
            return verifiedPage(inventory.pages.singleOrNull { it.base==base },source)
        }
        val firstSources=first?.recordsByResponder.orEmpty()
        val observed=first?.let {
            val clean=withoutEcho(it.rawResponse,it.command)
            ObdNumberedIdentityFrames.parsePhysicalByResponder(clean,strictConsole=true)?.keys
        }.orEmpty()
        if(firstSources.isNotEmpty()||observed.isNotEmpty()||inventory.physicalResponder!=null){
            val sources=(inventory.physicalResponder?.let { setOf(it) }
                ?: (firstSources.keys+observed)).toSortedSet()
            for(source in sources){
                val pdu=verifiedPage(first,source)
                for(tid in 1..3)rows+=event(tid,source,pdu?.let { bitmapSupport(tid,0,false,it) },first)
            }
            for((source,tids) in inventory.supportedTestsByResponder.toSortedMap()){
                for(tid in tids.sorted().filter { it in 4..255&&it%32!=0 }){
                    val page=inventory.pages.singleOrNull { it.base==(tid/32)*32 }
                    val pdu=verifiedChain((tid/32)*32,source)
                    if(page!=null&&pdu!=null&&bitmapSupport(tid,page.base,false,pdu)==true)
                        rows+=event(tid,source,true,page)
                }
            }
        }else{
            fun anonymousPage(page:ObdMode08Page?):List<List<Int>> =
                page?.let { row ->
                    val legacy=row.command.length==14
                    val command="08%02X".format(Locale.ROOT,row.base)+if(legacy)"0000000000" else ""
                    val clean=withoutEcho(row.rawResponse,row.command)
                    if(row.command!=command||SafeObdRequestPolicy.hasDiagnosticAdapterFailure(row.rawResponse)||
                        ObdNumberedIdentityFrames.hasPhysicalHeaders(clean))emptyList()
                    else {
                        val raw=ObdNumberedIdentityFrames.parseAll(clean).orEmpty().filter {
                            bitmapSupport(row.base+1,row.base,legacy,it)!=null
                        }
                        // A changed retained projection is not a valid bitmap.
                        if(raw==row.positiveRecords)raw else emptyList()
                    }
                }.orEmpty()
            fun anonymousChain(base:Int):List<List<Int>> {
                val firstPage=inventory.pages.singleOrNull { it.base==0 } ?: return emptyList()
                for(previous in 0 until base step 32) {
                    val page=inventory.pages.singleOrNull { it.base==previous } ?: return emptyList()
                    // Anonymous continuation requires exactly one preceding
                    // response; never invent continuity across mixed ECUs.
                    val raw=anonymousPage(page).singleOrNull() ?: return emptyList()
                    if(raw.last() and 1==0||page.command.length!=firstPage.command.length)return emptyList()
                }
                val page=inventory.pages.singleOrNull { it.base==base } ?: return emptyList()
                if(page.command.length!=firstPage.command.length)return emptyList()
                val records=anonymousPage(page)
                return if(base==0)records else records.singleOrNull()?.let { listOf(it) }.orEmpty()
            }
            for(tid in (setOf(1,2,3)+inventory.supportedTests).sorted().filter { it in 1..255&&it%32!=0 }){
                val page=inventory.pages.singleOrNull { it.base==(tid/32)*32 }
                val valid=anonymousChain((tid/32)*32)
                val advertised=valid.any { pdu ->
                    bitmapSupport(tid,(tid/32)*32,pdu.size==7,pdu)==true
                }
                rows+=event(tid,null,if(advertised)true else if(valid.isNotEmpty()&&inventory.complete&&tid<=3)false else null,page)
            }
        }
        return rows
    }

    fun key(tid: Int): String? = when(tid) {
        1 -> "evap-leak-test-preparation"
        2 -> "diesel-particulate-filter-regeneration-request"
        else -> null
    }
    // TID 03 is listed in the 2023 Au OBD2 CAN simulator manual, table 4-12.
    // Its exact wire contract and OEM enable conditions are not established.
    // Keep documentary recognition separate from F1 request construction.
    fun documentaryKey(tid:Int):String? =
        if(tid==3) "inducement-system-reinitialization" else key(tid)

    /** F1 application PDU only. Building bytes never grants TX permission. */
    fun requestPayload(tid: Int, legacy: Boolean): ByteArray? {
        if (key(tid) == null) return null
        return if (legacy) byteArrayOf(8,tid.toByte(),0,0,0,0,0)
            else byteArrayOf(8,tid.toByte())
    }
    /** Decode an offline exchange only if the original request matches F1. */
    fun classifyExchange(request: ByteArray, legacy: Boolean, response: ByteArray): Reply {
        val tid = request.getOrNull(1)?.toInt()?.and(255)
        val expected = tid?.let { requestPayload(it,legacy) }
        return if (expected == null || !expected.contentEquals(request))
            Reply("UNCERTAIN","INVALID_OR_INCOMPLETE_REQUEST")
        else classify(requireNotNull(tid),legacy,response)
    }
    data class Reply(val outcome: String, val reason: String? = null)

    /** Read-only evidence from ONE already correlated ECU and capture.
     * Each field is independent. Neither support nor telemetry authorizes
     * a regeneration; the manufacturer defines its enable/start/stop rules.
     */
    data class DpfObservation(val request: List<Int>, val response: List<Int>?, val accepted: Boolean)
    data class DpfAssessment(val support: String, val fuelType: Int?, val regeneration: String,
        val regenerationType: String, val speedKmh: Int?, val rpm: Double?,
        val measurements: List<ObdJ1979MultiSignal.Signal> = emptyList()) {
        val activationAuthorized: Boolean get() = false
        val reason: String get() = when {
            support == "NOT_ADVERTISED" -> "TID_02_NOT_ADVERTISED"
            support != "ADVERTISED" -> "TID_02_UNVERIFIED"
            regeneration == "IN_PROGRESS" -> "REGENERATION_ALREADY_IN_PROGRESS"
            fuelType == null || regeneration == "UNVERIFIED" || speedKmh == null || rpm == null ->
                "OPERATING_EVIDENCE_INCOMPLETE"
            else -> "OEM_CONDITIONS_REQUIRED"
        }
    }

    /** Compare two ordered observations already correlated by the caller.
     * A change is not proof of cause, completion, success, or chronology. */
    fun compareDpfState(first: DpfAssessment, second: DpfAssessment): String {
        if (first.support != "ADVERTISED" || second.support != "ADVERTISED" ||
            first.fuelType == null || second.fuelType == null)
            return "INSUFFICIENT_EVIDENCE"
        if (first.fuelType != second.fuelType) return "FUEL_TYPE_CHANGED"
        val known = setOf("IN_PROGRESS","NOT_IN_PROGRESS")
        if (first.regeneration !in known || second.regeneration !in known)
            return "INSUFFICIENT_EVIDENCE"
        return when {
            first.regeneration == second.regeneration -> "NO_OBSERVED_STATE_CHANGE"
            second.regeneration == "IN_PROGRESS" -> "OBSERVED_INACTIVE_TO_ACTIVE"
            else -> "OBSERVED_ACTIVE_TO_INACTIVE"
        }
    }

    /** UI-only snapshot, derived from the retained scan. Never use a garage
     * VIN or an anonymous response to correlate different captures. */
    data class DpfComparisonSnapshot(val vin: String, val transportScope: String,
        val byResponder: Map<String,DpfAssessment>)

    fun comparisonSnapshot(report: ObdScanReport): DpfComparisonSnapshot? {
        if (report.nativeUsbEvidence != null || report.adapterInfo["IDENTIFICATION"]
                .orEmpty().contains("SIMULATED",ignoreCase=true) ||
            report.pidInventoryComplete != true || report.pidAttributionIncomplete || report.mode08?.complete != true) return null
        val vin = report.vin?.takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) } ?: return null
        val identity = report.mode09IdentityEvidence[2] ?: return null
        if (identity.physicalAttributionIncomplete || identity.unattributedValues.isNotEmpty()) return null
        val physical = report.physicalCanResponder
        val transport = if (physical != null) "PHYSICAL:$physical"
            else report.negotiatedElmProtocol?.takeIf { it in 6..9 }?.let { "ELM:$it" } ?: return null
        val candidates = report.dpfAssessmentByResponder.filter { (source,dpf) ->
            source.matches(Regex("7E[8-F]|18DAF1[0-9A-F]{2}")) &&
                (physical == null || source == physical) &&
                source !in identity.unresolvedResponders &&
                identity.recordsByResponder[source]?.singleOrNull() == vin &&
                dpf.support == "ADVERTISED"
        }
        if (candidates.isEmpty()) return null
        return DpfComparisonSnapshot(vin,transport,candidates.toSortedMap())
    }

    /** Caller supplies the order. The result does not authenticate either capture. */
    fun compareSnapshots(first: DpfComparisonSnapshot, second: DpfComparisonSnapshot):
        Map<String,String> {
        if (first.vin != second.vin || first.transportScope != second.transportScope) return emptyMap()
        return first.byResponder.keys.intersect(second.byResponder.keys).sorted().associateWith { source ->
            compareDpfState(first.byResponder.getValue(source),second.byResponder.getValue(source))
        }
    }

    // Exhaust temperatures retain their standardized sensor identities.
    // In particular an EGT sensor must not be relabeled as DPF inlet/outlet.
    private val dpfMeasurementPids = listOf(0x78,0x79,0x7A,0x7B,0x7C,0x86,0x8B,0x98,0x99,0xC6)
    private val dpfEvidencePids = dpfMeasurementPids.toSet()+setOf(0x51,0x0D,0x0C)

    /** Do not combine source maps or accept duplicate/failed admissions.
     * The caller supplies raw PDUs, not cached values or a union bitmap.
     * Legacy layout applies only to the Mode 08 inventory reply.
     */
    fun assessDpf(observations: List<DpfObservation>, legacy: Boolean = false): DpfAssessment {
        fun read(request: List<Int>, prefix: List<Int>, length: Int): List<Int>? {
            val row = observations.filter { it.request == request }.singleOrNull() ?: return null
            val bytes = row.response ?: return null
            return bytes.takeIf { row.accepted && it.size == length &&
                it.all { value -> value in 0..255 } && it.take(prefix.size) == prefix }
        }
        val bitmap = if (legacy)
            read(listOf(8,0,0,0,0,0,0),listOf(0x48,0,0),7)
            else read(listOf(8,0),listOf(0x48,0),6)
        val support = when (bitmap?.let { bitmapSupport(2,0,legacy,it) }) {
            true -> "ADVERTISED"
            false -> "NOT_ADVERTISED"
            null -> "UNVERIFIED"
        }
        val fuel = read(listOf(1,0x51),listOf(0x41,0x51),3)?.get(2)
        val aftertreatment = read(listOf(1,0x8B),listOf(0x41,0x8B),9)
        val states = aftertreatment?.let { ObdJ1979Status.decodeResponse(listOf(1,0x8B),it) }
        val regeneration = when(states?.singleOrNull { it.name=="dpf-regeneration" }?.code) {
            "ACTIVE" -> "IN_PROGRESS"
            "INACTIVE" -> "NOT_IN_PROGRESS"
            else -> "UNVERIFIED"
        }
        val type = states?.singleOrNull { it.name=="dpf-regeneration-type" }?.code ?: "UNVERIFIED"
        val speed = read(listOf(1,0x0D),listOf(0x41,0x0D),3)?.get(2)
        val rpm = read(listOf(1,0x0C),listOf(0x41,0x0C),4)?.let { (it[2]*256+it[3])/4.0 }
        val measurements = dpfMeasurementPids.flatMap { pid ->
            val width = ObdJ1979MultiSignal.width(pid) ?: return@flatMap emptyList()
            val raw = read(listOf(1,pid),listOf(0x41,pid),width+2) ?: return@flatMap emptyList()
            ObdJ1979MultiSignal.decodeData(pid,raw.drop(2)).orEmpty()
        }
        return DpfAssessment(support,fuel,regeneration,type,speed,rpm,measurements)
    }

    private fun withoutEcho(raw: String, command: String): String =
        raw.lineSequence().filterNot {
            it.trim().removeSuffix(">").filterNot(Char::isWhitespace)
                .equals(command,ignoreCase=true)
        }.joinToString("\n")

    private fun singleSourcePdu(clean: String, source: String, physicalResponder: String?): List<Int>? {
        if (ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)) {
            val groups = ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true) ?: return null
            if (physicalResponder != null && groups.keys != setOf(physicalResponder)) return null
            return groups[source]?.singleOrNull()?.bytes
        }
        // Only a previously selected physical channel can attribute a
        // headerless PDU. A functional scan must never do so.
        if (source != physicalResponder) return null
        return ObdNumberedIdentityFrames.parseAll(clean)?.singleOrNull()
    }

    /** Project only addressed inventory sources from the same scan. Raw
     * replies are re-parsed; a cached decoded value or another ECU's PID
     * cannot fill a missing field. Anonymous legacy evidence stays separate.
     */
    fun projectDpfByResponder(inventory: ObdMode08Inventory?, reads: List<ObdMode01Read>,
        supportedByResponder: Map<String,Set<Int>>, physicalResponder: String?,
        physicallyAdvertised: Set<Int> = emptySet()): Map<String,DpfAssessment> =
        projectMode08Evidence(inventory,reads,supportedByResponder,physicalResponder,
            physicallyAdvertised,dpfEvidencePids).mapValues { assessDpf(it.value) }

    /** Evidence for the documented TID 03 name, not a standardized wire
     * contract or a verification that a repair/reinitialization succeeded. */
    data class InducementAssessment(val support:String,
        val states:List<ObdJ1979Status.State>,
        val measurements:List<ObdJ1979MultiSignal.Signal>,
        val scrHistoryPduHex:String? = null) {
        val activationAuthorized:Boolean get() = false
        val reason:String get() = when(support) {
            "ADVERTISED" -> "WIRE_CONTRACT_AND_OEM_CONDITIONS_REQUIRED"
            "NOT_ADVERTISED" -> "TID_03_NOT_ADVERTISED"
            else -> "TID_03_UNVERIFIED"
        }
    }

    /** J1979-DA OCT2011 B115: audit an independently correlated pair of
     * complete 01 88 replies with retained historical overlap. Distance
     * must be independently verified at the PID's whole-km resolution.
     * Four or more rotations, reprogramming and unknown chronology are not assessed.
     * A consistent history never proves a TID 03 command or repair succeeded.
     */
    fun auditScrHistory(before:List<Int>,after:List<Int>,
        sameScopeAndChronologyVerified:Boolean,distanceKm:Int?):String {
        if(!sameScopeAndChronologyVerified||distanceKm==null||distanceKm<0)
            return "CONTEXT_UNVERIFIED"
        fun word(p:List<Int>,i:Int)=(p[i] shl 8) or p[i+1]
        fun valid(p:List<Int>)=ObdJ1979Status.decodeResponse(listOf(1,0x88),p)!=null&&
            word(p,7)<10000&&word(p,5)<=word(p,7)&&
            listOf(9,11,13).all { word(p,it)<=10000 }
        if(!valid(before)||!valid(after))return "INVALID_HISTORY_RECORD"
        val expected=word(before,7).toLong()+distanceKm
        if(expected>=40000)return "ROTATION_UNVERIFIED"
        if(expected>=20000){
            val rotations=(expected/10000).toInt()
            if(word(after,7).toLong()!=expected%10000)return "DISTANCE_COUNTER_MISMATCH"
            // The initially active block is still retained as history block 2 or 3.
            val completed=word(after,7+2*rotations)-word(before,5)
            if(completed !in 0..(10000-word(before,7)))return "ACTIVE_COUNTER_MISMATCH"
            fun cause(p:List<Int>,block:Int)=(p[3+block/2] shr (4*(block%2))) and 0x0F
            if(cause(before,0) and cause(after,rotations).inv()!=0)return "CURRENT_HISTORY_BITS_LOST"
            for(block in 1..(3-rotations)){
                if(cause(before,block)!=cause(after,block+rotations) ||
                    word(before,7+2*block)!=word(after,7+2*(block+rotations)))
                    return "OLDER_HISTORY_CHANGED"
            }
            return "CONSISTENT_RETAINED_HISTORY"
        }
        if(expected>=10000){
            if(word(after,7).toLong()!=expected-10000)return "DISTANCE_COUNTER_MISMATCH"
            val completed=word(after,9)-word(before,5)
            if(completed !in 0..(10000-word(before,7)))return "ACTIVE_COUNTER_MISMATCH"
            if((before[3] and 0x0F) and (after[3] shr 4).inv()!=0)
                return "CURRENT_HISTORY_BITS_LOST"
            if((before[3] shr 4)!=(after[4] and 0x0F) ||
                (before[4] and 0x0F)!=(after[4] shr 4) ||
                word(before,9)!=word(after,11)||word(before,11)!=word(after,13))
                return "OLDER_HISTORY_CHANGED"
            return "CONSISTENT_SINGLE_ROTATION"
        }
        if(word(after,7).toLong()!=expected)return "DISTANCE_COUNTER_MISMATCH"
        val increment=word(after,5)-word(before,5)
        if(increment<0||increment>distanceKm)return "ACTIVE_COUNTER_MISMATCH"
        if(before[3] and 0x0F and after[3].inv()!=0)return "CURRENT_HISTORY_BITS_LOST"
        // A definite contradiction takes precedence over an inconclusive
        // change in the current block at zero whole kilometers.
        if(before[3] and 0xF0 != after[3] and 0xF0 ||
            before[4]!=after[4]||before.subList(9,15)!=after.subList(9,15))
            return "OLDER_HISTORY_CHANGED"
        if(distanceKm==0 && before[3] and 0x0F != after[3] and 0x0F)
            return "STATIONARY_HISTORY_CHANGE_UNVERIFIED"
        return "CONSISTENT_WITHIN_BLOCK"
    }

    /** Conditional offline review of two supplied application PDUs.
     * The caller declares the same ECU, chronology and distance; this
     * function does not authenticate any of those assertions. */
    data class ScrHistoryReview(val outcome:String,val declaredDistanceKm:Int,
        val conditionalOnly:Boolean=true,val contextVerified:Boolean=false,
        val reinitializationVerified:Boolean=false,
        val inducementTransition:String="UNVERIFIED")

    fun reviewScrHistoryHex(before:String,after:String,distanceKm:Int):ScrHistoryReview {
        require(distanceKm>=0)
        fun bytes(hex:String):List<Int> {
            require(hex.length==30&&hex.all { it in "0123456789ABCDEF" })
            return hex.chunked(2).map { it.toInt(16) }
        }
        val first=bytes(before)
        val second=bytes(after)
        val outcome=auditScrHistory(first,second,true,distanceKm)
        // The current-state flag is independent of historical continuity.
        // Do not infer reset success or causality from a change of state.
        val transition=if(outcome=="INVALID_HISTORY_RECORD")"UNVERIFIED" else {
            val a=first[2] and 0x80 != 0
            val b=second[2] and 0x80 != 0
            when {
                a && !b -> "OBSERVED_ACTIVE_TO_INACTIVE"
                !a && b -> "OBSERVED_INACTIVE_TO_ACTIVE"
                a -> "OBSERVED_STILL_ACTIVE"
                else -> "OBSERVED_STILL_INACTIVE"
            }
        }
        return ScrHistoryReview(outcome,distanceKm,inducementTransition=transition)
    }

    private val inducementEvidencePids = setOf(0x85,0x88,0x94,0xC6,0xC8)

    fun assessInducement(observations:List<DpfObservation>, legacy:Boolean = false):InducementAssessment {
        fun read(mode:Int,pid:Int,width:Int):List<Int>? {
            val row=observations.filter { it.request==listOf(mode,pid) }.singleOrNull() ?: return null
            return row.response?.takeIf { row.accepted && it.size==width+2 &&
                it.all { byte -> byte in 0..255 } && it.take(2)==listOf(mode+0x40,pid) }?.drop(2)
        }
        // The legacy availability page has an additional fixed zero byte.
        // Its presence proves only advertised support, not a TID 03 TX contract.
        val bitmap=if (legacy) {
            val row=observations.filter { it.request==listOf(8,0,0,0,0,0,0) }.singleOrNull()
            row?.takeIf { it.accepted }?.response?.takeIf { it.size==7 &&
                it.all { byte -> byte in 0..255 } && it.take(3)==listOf(0x48,0,0) }
        } else read(8,0,4)?.let { listOf(0x48,0)+it }
        val support=when (bitmap?.let { bitmapSupport(3,0,legacy,it) }) {
            true -> "ADVERTISED"
            false -> "NOT_ADVERTISED"
            null -> "UNVERIFIED"
        }
        // Keep the original raw exchange in the scan, but do not publish
        // an invalid rolling history as trusted TID 03 engineering evidence.
        val scr=read(1,0x88,13)?.let { listOf(0x41,0x88)+it }
        val validScr=scr?.takeIf { auditScrHistory(it,it,true,0)=="CONSISTENT_WITHIN_BLOCK" }
        val states=inducementEvidencePids.flatMap { pid ->
            if(pid==0x88 && validScr==null)return@flatMap emptyList()
            val width=ObdJ1979Status.width(pid) ?: return@flatMap emptyList()
            val data=read(1,pid,width) ?: return@flatMap emptyList()
            ObdJ1979Status.decodeData(pid,data).orEmpty()
        }
        val measurements=inducementEvidencePids.flatMap { pid ->
            if(pid==0x88 && validScr==null)return@flatMap emptyList()
            val width=ObdJ1979MultiSignal.width(pid) ?: return@flatMap emptyList()
            val data=read(1,pid,width) ?: return@flatMap emptyList()
            ObdJ1979MultiSignal.decodeData(pid,data).orEmpty()
        }
        val history=validScr
            ?.joinToString("") { "%02X".format(Locale.ROOT,it) }
        return InducementAssessment(support,states,measurements,history)
    }

    fun projectInducementByResponder(inventory:ObdMode08Inventory?,reads:List<ObdMode01Read>,
        supportedByResponder:Map<String,Set<Int>>,physicalResponder:String?,
        physicallyAdvertised:Set<Int> = emptySet()):Map<String,InducementAssessment> =
        projectMode08Evidence(inventory,reads,supportedByResponder,physicalResponder,
            physicallyAdvertised,inducementEvidencePids).mapValues { assessInducement(it.value) }
            .filter { (source,assessment) -> assessment.support=="ADVERTISED" ||
                3 in inventory?.supportedTestsByResponder?.get(source).orEmpty() ||
                (source==physicalResponder && 3 in inventory?.supportedTests.orEmpty()) }

    private fun projectMode08Evidence(inventory:ObdMode08Inventory?, reads:List<ObdMode01Read>,
        supportedByResponder:Map<String,Set<Int>>, physicalResponder:String?,
        physicallyAdvertised:Set<Int>, evidencePids:Set<Int>):Map<String,List<DpfObservation>> {
        val mode = inventory ?: return emptyMap()
        if (mode.physicalResponder != null && mode.physicalResponder != physicalResponder)
            return emptyMap()
        val allFirstPages = mode.pages.filter { it.base == 0 }
        val firstPages = allFirstPages.filter { it.command == "0800" }
        val sources = firstPages.flatMap { it.recordsByResponder.keys }.toSortedSet()
        return sources.filter { physicalResponder == null || it == physicalResponder }.associateWith { source ->
            val evidence = mutableListOf<DpfObservation>()
            for (page in firstPages) {
                val clean = withoutEcho(page.rawResponse,page.command)
                val raw = singleSourcePdu(clean,source,
                    physicalResponder)
                // Match inventoryEvents: even a second page with a different
                // command invalidates the retained first-page evidence.
                val accepted = allFirstPages.size == 1 &&
                    !SafeObdRequestPolicy.hasDiagnosticAdapterFailure(page.rawResponse) &&
                    (ObdNumberedIdentityFrames.hasPhysicalHeaders(clean) || mode.physicalResponder == source) &&
                    raw != null && raw == page.recordsByResponder[source]
                evidence += DpfObservation(listOf(8,0),raw,accepted)
            }
            for (read in reads) {
                val pid = read.pid
                if(pid !in evidencePids)continue
                val advertised = if(supportedByResponder.isNotEmpty())
                    pid in supportedByResponder[source].orEmpty()
                else source == physicalResponder && pid in physicallyAdvertised
                if(!advertised)continue
                // Unlike the display-oriented PID parser, require a complete
                // application envelope. A positive row plus NRC, wrong PID,
                // or incomplete ISO-TP on the same source is not one reply.
                val command = "01%02X".format(Locale.ROOT,pid)
                val clean = withoutEcho(read.rawResponse,command)
                val raw = singleSourcePdu(clean,source,physicalResponder)
                val scan = read.observations.filter { it.responder == source }.singleOrNull()
                val accepted = !SafeObdRequestPolicy.hasDiagnosticAdapterFailure(read.rawResponse) &&
                    raw != null && raw.take(2) == listOf(0x41,pid) &&
                    scan != null && scan.bytes == raw.drop(2) && scan.eligibleForDecode && scan.wireRecordCount == 1
                evidence += DpfObservation(listOf(1,pid),raw,accepted)
            }
            evidence.toList()
        }
    }

    /** Payload from an already correlated, single ECU exchange only.
     * ACK does not prove execution, completion or a safe vehicle state.
     * Never initiates a request, authorizes a TID, or schedules a retry.
     */
    fun classify(tid: Int, legacy: Boolean, payload: ByteArray): Reply {
        val uncertain = Reply("UNCERTAIN", "INVALID_OR_INCOMPLETE_RESPONSE")
        if (key(tid) == null) return uncertain
        val b = payload.map { it.toInt() and 255 }
        if (b.size == 3 && b[0] == 0x7F && b[1] == 8 && b[2] != 0) {
            // A pending response is not a final refusal, ACK, or permission to retry.
            if (b[2] == 0x78) return Reply("UNCERTAIN", "NRC_78_PENDING")
            return Reply("REFUSED", "NRC_%02X".format(Locale.ROOT,b[2]))
        }
        if (b.size != (if (legacy) 7 else 2) || b[0] != 0x48 || b[1] != tid)
            return uncertain
        if (!legacy) return Reply("ACKNOWLEDGED")
        if (b.drop(3).any { it != 0 }) return uncertain
        return if (b[2] == 0) Reply("ACKNOWLEDGED")
            else Reply("REFUSED", "LEGACY_DATA_A_%02X".format(Locale.ROOT,b[2]))
    }
}

/** ISO 15031-5:2006 sections 6.8.2.1/2 and 7.8.2.1/2.
 * Only bitmap queries are generated, never a control test request. */
internal object ObdMode08Discovery {
    suspend fun discover(legacy: Boolean, physicalResponder: String? = null,
        budgetMs: Long = 20_000L,
        clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
        requireAddressed: Boolean = false,
        retryNoData: Boolean = false,
        request: suspend (String, Long) -> String): ObdMode08Inventory {
        require(budgetMs > 0)
        val deadline = J1979ScanDeadline(budgetMs,clockMs)
        val supported = linkedSetOf<Int>()
        val supportedBySource = linkedMapOf<String, MutableSet<Int>>()
        val pages = mutableListOf<ObdMode08Page>()
        var complete = false
        var allPagesComplete = true
        var addressedInventory: Boolean? = null
        var expectedResponders: Set<String>? = null
        var retriesRemaining = 2
        for (base in 0..0xE0 step 32) {
            currentCoroutineContext().ensureActive()
            val command = "08%02X".format(Locale.ROOT, base) + if (legacy) "0000000000" else ""
            val ticket = deadline.begin(2500L) ?: break
            var raw = request(command,ticket.timeoutMs)
            currentCoroutineContext().ensureActive()
            var timely = deadline.finish(ticket)
            val attempts = mutableListOf(raw)
            // This loop generates bitmap requests only. No actuation is
            // authorized by a successful inventory or by this retry policy.
            if (timely && retryNoData && !legacy && requireAddressed &&
                physicalResponder == null && retriesRemaining > 0 &&
                raw.lineSequence().map { it.trim().removeSuffix(">").trim().uppercase(Locale.ROOT) }
                    .filter { it.isNotEmpty() && it != command && it != "SEARCHING..." }
                    .toList() == listOf("NO DATA")) {
                currentCoroutineContext().ensureActive()
                val retry = deadline.begin(2500L)
                if (retry != null) {
                    retriesRemaining--
                    raw = request(command,retry.timeoutMs)
                    attempts += raw
                    currentCoroutineContext().ensureActive()
                    timely = deadline.finish(retry)
                }
            }
            // Keep late replies in the raw log without admitting their bitmap.
            if (!timely) {
                pages += ObdMode08Page(base, command, raw, emptyList(),rawAttempts=attempts.toList())
                break
            }
            val clean = raw.lineSequence().filterNot {
                it.trim().removeSuffix(">").filterNot(Char::isWhitespace)
                    .equals(command, ignoreCase = true)
            }.joinToString("\n")
            val offset = if (legacy) 3 else 2
            fun valid(record: List<Int>): Boolean =
                ObdMode08Definition.bitmapSupport(base+1,base,legacy,record)!=null
            val headers = !legacy && ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)
            val addressed = !legacy && (headers || physicalResponder != null)
            var pageComplete = false
            var admittedBySource = emptyMap<String, List<Int>>()
            val records = when {
                SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw) ||
                    (requireAddressed && !headers && physicalResponder == null) ||
                    addressedInventory?.let { it != addressed } == true -> emptyList()
                addressed -> {
                    val groups = if (headers)
                        ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true)?.mapValues { (_, rows) ->
                            rows?.map { it.bytes }
                        }
                    else mapOf(requireNotNull(physicalResponder) to ObdNumberedIdentityFrames.parseAll(clean))
                    if (groups == null ||
                        (physicalResponder != null && groups.keys != setOf(physicalResponder))) emptyList()
                    else {
                        val admitted = groups.mapNotNull { (source, rows) ->
                            if (expectedResponders != null && source !in expectedResponders.orEmpty())
                                return@mapNotNull null
                            // Do not collapse repeated PDUs into a single correlated
                            // record: duplicates also invalidate FAP evidence.
                            val record = rows?.singleOrNull() ?: return@mapNotNull null
                            if (!valid(record)) return@mapNotNull null
                            source to record
                        }.toMap()
                        pageComplete = admitted.isNotEmpty() && admitted.keys == groups.keys &&
                            (expectedResponders == null || admitted.keys == expectedResponders)
                        expectedResponders = admitted.filterValues { it.last() and 1 != 0 }.keys
                        admittedBySource = admitted
                        admitted.values.toList()
                    }
                }
                else -> {
                    val messages = ObdNumberedIdentityFrames.parseAll(clean).orEmpty()
                    val admitted = messages.filter(::valid)
                    // Without source headers, multiple responders cannot be
                    // correlated across continuation pages. Retain the first
                    // page as partial observations, but do not follow a mixed
                    // continuation chain or admit an ambiguous later page.
                    val ambiguousContinuation = messages.size > 1 &&
                        (base != 0 || admitted.any { it.last() and 1 != 0 })
                    pageComplete = admitted.isNotEmpty() &&
                        admitted.size == messages.size && !ambiguousContinuation
                    if (base != 0 && ambiguousContinuation) emptyList() else admitted
                }
            }
            pages += ObdMode08Page(base, command, raw, records, admittedBySource,attempts.toList())
            if (records.isEmpty()) break
            for ((source, record) in admittedBySource) {
                val tests = supportedBySource.getOrPut(source) { linkedSetOf() }
                for (bit in 0 until 31) {
                    if (record[offset + bit / 8] and (1 shl (7 - bit % 8)) != 0)
                        tests += base + bit + 1
                }
            }
            addressedInventory = addressed
            for (record in records) for (bit in 0 until 31) {
                if (record[offset + bit / 8] and (1 shl (7 - bit % 8)) != 0)
                    supported += base + bit + 1
            }
            allPagesComplete = allPagesComplete && pageComplete
            // Continue only the independently verified addressed responders.
            // A missing or malformed source can never make the aggregate
            // complete again; anonymous/selected acquisitions still stop.
            if (!pageComplete && (!addressed || physicalResponder != null)) break
            if (records.none { it.last() and 1 != 0 }) {
                complete = allPagesComplete
                break
            }
        }
        return ObdMode08Inventory(supported, complete, pages, physicalResponder,
            supportedBySource.mapValues { it.value.toSet() })
    }
}
