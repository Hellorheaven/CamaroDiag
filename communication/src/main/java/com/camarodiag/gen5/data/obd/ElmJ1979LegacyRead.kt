package com.camarodiag.gen5.data.obd

import com.camarodiag.connectors.J1979CampaignSemantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.Locale

/** One documented response source on a functional emissions network.
 * Filtering responses is not physical addressing or OEM ECU identification. */
data class LegacyReadTarget(val protocol: Int, val source: Int, val expectedVin: String? = null) {
    val valid: Boolean get() = protocol in 1..5 && source in 1..254 && source != 0xF1 &&
        (expectedVin == null || expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
    val sourceHex: String get() = "%02X".format(Locale.ROOT, source)
}

data class LegacyReadFrame(val source: String, val rawHex: String, val payloadHex: String)
data class LegacyReadStep(
    val requestHex: String, val rawResponse: String?, val frames: List<LegacyReadFrame>,
    val acceptedRecords: List<String>, val status: String, val detail: String?, val durationMs: Long
)
data class LegacyReadInventory(
    val mode: Int, val sensorMask: Int?, val state: String, val verifiedPages: Int, val advertisedIds: List<Int>
)
data class LegacyReadDtc(val mode: Int, val codes: List<String>?, val status: String?)
data class LegacyReadMeasurement(val mode: Int, val pid: Int, val name: String, val number: Double, val unit: String)
data class LegacyReadReadiness(val milOn: Boolean, val confirmedDtcCount: Int, val compressionIgnition: Boolean,
    val byteB: Int, val byteC: Int, val byteD: Int, val supportedMonitors: Map<String, Boolean>)
data class LegacyReadIdentification(val infoType: Int, val values: List<String>,
    val extended: ObdJ1979ExtendedVehicleInfo.Result? = null)
data class LegacyReadFreeze(val present: Boolean, val dtc: String?)
data class LegacyReadMonitor(val mode: Int, val testId: Int, val sensorMask: Int?,
    val encodedDataHex: String, val componentAndLimitEncoded: Int? = null,
    val valueEncoded: Int? = null, val limitEncoded: Int? = null)
data class LegacyReadReport(
    val target: LegacyReadTarget, val observedProtocol: Int?, val observedVin: String?,
    val protocolResponse: String?, val completed: Boolean, val stopReason: String?,
    val steps: List<LegacyReadStep>, val inventory: List<LegacyReadInventory>,
    val dtcModes: List<LegacyReadDtc>, val measurements: List<LegacyReadMeasurement>,
    val readiness: LegacyReadReadiness?, val identification: List<LegacyReadIdentification>,
    val freezeTrigger: LegacyReadFreeze?, val monitors: List<LegacyReadMonitor>,
    val otherSources: List<String>, val durationMs: Long,
    val multiSignalRecords: List<ObdJ1979MultiSignal.Record> = emptyList()
) {
    val legacyMonitorResults get()=ObdLegacyMonitorValues.project(steps.map {
        ObdLegacyMonitorValues.Observation(it.requestHex,it.status,it.acceptedRecords)
    })
    val statusRecords get()=steps.mapNotNull {
        ObdJ1979Status.tryRecord(it.requestHex,it.acceptedRecords.singleOrNull(),it.status)
    }
    val operatingContext get()=ObdJ1979OperatingContext.project(steps.map {
        ObdJ1979OperatingContext.Observation(it.requestHex,it.acceptedRecords.singleOrNull(),it.status)
    })
    val contextualMeasurements get() = ObdJ1979ScalingContext.project(steps.map {
        ObdJ1979ScalingContext.Observation(it.requestHex,it.acceptedRecords.singleOrNull(),it.status)
    })
    val vinMatch: String get() = when {
        target.expectedVin == null -> "NOT_REQUESTED"
        observedVin == null -> "UNVERIFIED"
        observedVin == target.expectedVin -> "MATCH"
        else -> "MISMATCH"
    }
    // Derived only from the selected legacy response header; this is not
    // physical addressing, and never enables a maintenance command.
    private fun mode08Evidence(): List<ObdMode08Definition.DpfObservation> {
        if(observedProtocol!=target.protocol||!target.valid)return emptyList()
        fun read(command:String,inventory:Boolean=false):List<Int>? {
            val step=steps.filter { it.requestHex==command }.singleOrNull() ?: return null
            if(step.status!="PASSED"&&(inventory||step.status!="RAW"))return null
            val raw=step.rawResponse?.takeIf { it.length<=32768 } ?: return null
            val selected=runCatching { ElmLegacyResponseFrames.decode(target.protocol,command,raw) }
                .getOrNull()?.filter { it.source==target.source }?.singleOrNull()?.payload ?: return null
            if(selected.size !in 1..7 || step.acceptedRecords.singleOrNull()!=
                selected.joinToString("",transform=ElmLegacyResponseFrames::hex))return null
            return selected
        }
        val evidence=mutableListOf<ObdMode08Definition.DpfObservation>()
        val control=read("08000000000000",true)
        evidence+=ObdMode08Definition.DpfObservation(listOf(8,0,0,0,0,0,0),control,control!=null)
        val advertised=linkedSetOf<Int>()
        for(base in 0..0xE0 step 32){
            val page=read("01%02X".format(Locale.ROOT,base),true) ?: break
            if(page.size!=6||page.take(2)!=listOf(0x41,base)||(base==0xE0&&page.last() and 1!=0))break
            for(bit in 0 until 31)if(page[2+bit/8] and (0x80 shr (bit%8))!=0)advertised+=base+bit+1
            if(page.last() and 1==0)break
        }
        val relevant=setOf(0x0C,0x0D,0x51,0x78,0x79,0x7A,0x7B,0x7C,
            0x85,0x86,0x88,0x8B,0x94,0x98,0x99,0xC6,0xC8)
        for(pid in advertised.intersect(relevant)){
            val pdu=read("01%02X".format(Locale.ROOT,pid))
            evidence+=ObdMode08Definition.DpfObservation(listOf(1,pid),pdu,pdu!=null)
        }
        return evidence
    }
    val dpfAssessment get()=ObdMode08Definition.assessDpf(mode08Evidence(),legacy=true)
    val inducementAssessment get()=ObdMode08Definition.assessInducement(mode08Evidence(),legacy=true)
    val mode08Availability: Map<Int,String> get() {
        val observations=mode08Evidence()
        return mapOf(2 to ObdMode08Definition.assessDpf(observations,legacy=true).support,
            3 to ObdMode08Definition.assessInducement(observations,legacy=true).support)
    }
    val wholeVehicleCoverageVerified: Boolean get() = false
    val physicalVehicleVerified: Boolean get() = false
    val notExecuted: List<String> get() = listOf("MODE_04_CLEAR", "MODE_08_CONTROL")
}

/** Shared portable read-only projection for Android UI and CLI exports. */
object LegacyMode08EvidenceJson {
    private fun nullable(v:Any?):Any=v?:org.json.JSONObject.NULL
    private fun measurements(rows:List<ObdJ1979MultiSignal.Signal>)=org.json.JSONArray(rows.map { row ->
        org.json.JSONObject().put("pid",row.pid).put("name",row.name).put("unit",row.unit)
            .put("raw_encoded",row.rawEncoded).put("number",row.number)
    })
    fun append(out:org.json.JSONObject,report:LegacyReadReport):org.json.JSONObject {
        val dpf=report.dpfAssessment
        val induce=report.inducementAssessment
        return out.put("mode08_availability",org.json.JSONObject()
            .put("2",dpf.support).put("3",induce.support))
            .put("dpf_assessment",org.json.JSONObject()
                .put("support",dpf.support).put("fuel_type",nullable(dpf.fuelType))
                .put("regeneration",dpf.regeneration).put("regeneration_type",dpf.regenerationType)
                .put("speed_kmh",nullable(dpf.speedKmh)).put("rpm",nullable(dpf.rpm))
                .put("measurements",measurements(dpf.measurements))
                .put("activation_authorized",false).put("reason",dpf.reason))
            .put("inducement_assessment",org.json.JSONObject()
                .put("support",induce.support).put("states",org.json.JSONArray(induce.states.map { row ->
                    org.json.JSONObject().put("pid",row.pid).put("name",row.name)
                        .put("raw_encoded",row.rawEncoded).put("state",row.code)
                })).put("measurements",measurements(induce.measurements))
                .put("activation_authorized",false).put("reason",induce.reason))
    }
}

internal object ElmJ1979LegacyRead {
    private fun hex(values: List<Int>) = values.joinToString("", transform = ElmLegacyResponseFrames::hex)
    private fun cmd(vararg values: Int) = hex(values.toList())
    private fun word(bytes: List<Int>, offset: Int) = (bytes[offset] shl 8) or bytes[offset+1]

    /** Independent allowlist checked by both campaign and manager, no raw AT passthrough. */
    fun allowsRead(command: String): Boolean {
        if (!command.matches(Regex("(?:[0-9A-F]{2}){1,7}"))) return false
        val data = command.chunked(2).map { it.toInt(16) }
        return when (data.first()) {
            1, 6, 9 -> data.size == 2
            2 -> data.size == 3 && data[2] == 0
            3, 7, 10 -> data.size == 1
            5 -> data.size == 3 && data[2] in setOf(1,2,4,8,16,32,64,128)
            8 -> data.size == 7 && data[1] % 32 == 0 && data.drop(2).all { it == 0 }
            else -> false
        }
    }

    suspend fun run(
        target: LegacyReadTarget,
        exchange: suspend (String, Long) -> String,
        protocolCheck: suspend (Long) -> String,
        requireCurrent: () -> Unit,
        budgetMs: Long = 180_000,
        clock: () -> Long = { System.nanoTime() / 1_000_000 }
    ): LegacyReadReport {
        require(target.valid && budgetMs in 1..600_000)
        val start = clock()
        val steps = mutableListOf<LegacyReadStep>()
        val inventories = mutableListOf<LegacyReadInventory>()
        val dtcs = mutableMapOf<Int, List<String>>()
        val measurements = mutableListOf<LegacyReadMeasurement>()
        val multiSignals = mutableListOf<ObdJ1979MultiSignal.Record>()
        val identification = mutableListOf<LegacyReadIdentification>()
        val monitors = mutableListOf<LegacyReadMonitor>()
        val otherSources = sortedSetOf<Int>()
        var readiness: LegacyReadReadiness? = null
        var freeze: LegacyReadFreeze? = null
        var stop: String? = null
        var vin: String? = null
        var protocol: Int? = null
        var protocolRaw: String? = null
        suspend fun active() {
            currentCoroutineContext().ensureActive()
            requireCurrent()
        }
        fun remaining() = budgetMs - (clock() - start)
        fun finish() = LegacyReadReport(target, protocol, vin, protocolRaw, stop == null, stop,
            steps.toList(), inventories.toList(), listOf(3,7,10).map { mode ->
                LegacyReadDtc(mode, dtcs[mode], steps.singleOrNull { it.requestHex == cmd(mode) }?.status)
            }, measurements.toList(), readiness, identification.toList(), freeze, monitors.toList(),
            otherSources.map(ElmLegacyResponseFrames::hex), (clock()-start).coerceAtLeast(0),multiSignals.toList())

        suspend fun read(command: String, single: Boolean = false,
            validate: (List<Int>) -> Boolean): List<List<Int>> {
            if (stop != null) return emptyList()
            active()
            check(allowsRead(command))
            val left = remaining()
            if (left <= 0) {
                stop = "BUDGET_EXHAUSTED"
                return emptyList()
            }
            val begun = clock()
            var raw: String? = null
            var frames = emptyList<LegacyReadFrame>()
            var accepted = emptyList<List<Int>>()
            var status = "NOT_TESTED"
            var detail: String? = null
            try {
                raw = exchange(command, minOf(left, 4000))
                active()
                if (remaining() <= 0) {
                    stop = "BUDGET_EXHAUSTED"
                    detail = "LATE_RESPONSE"
                } else {
                    val decoded = ElmLegacyResponseFrames.decode(target.protocol, command, raw)
                    frames = decoded.map { LegacyReadFrame(ElmLegacyResponseFrames.hex(it.source),
                        it.rawHex, hex(it.payload)) }
                    otherSources.addAll(decoded.map { it.source }.filter { it != target.source })
                    val selected = decoded.filter { it.source == target.source }.map { it.payload }
                    val mode = command.take(2).toInt(16)
                    val negative = selected.singleOrNull()?.takeIf {
                        it.size == 3 && it.take(2) == listOf(0x7F,mode) && it[2] !in setOf(0,0x78)
                    }
                    when {
                        selected.isEmpty() -> detail = "NO_SELECTED_RESPONSE"
                        negative != null -> detail = "NRC_" + ElmLegacyResponseFrames.hex(negative[2])
                        (single && selected.size != 1) || selected.any { !validate(it) } -> {
                            status = "FAILED"
                            detail = "MIXED_OR_UNMATCHED_RECORDS"
                        }
                        else -> { accepted = selected; status = "PASSED" }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalArgumentException) {
                status = "FAILED"
                detail = "MALFORMED_LEGACY_FRAME"
            } catch (error: Exception) {
                // A transport/context failure must not produce another request.
                stop = "TRANSPORT_OR_CONTEXT_ERROR"
                status = "FAILED"
                detail = error.javaClass.simpleName
            }
            steps += LegacyReadStep(command, raw, frames, accepted.map(::hex), status, detail,
                (clock()-begun).coerceAtLeast(0))
            return accepted
        }

        fun validPage(row: List<Int>, mode: Int, base: Int, offset: Int, filler: Int?) =
            row.size == offset+4 && row.take(2) == listOf(mode+0x40,base) &&
                (filler == null || row[2] == filler) && (base != 0xE0 || row.last() and 1 == 0)

        suspend fun inventory(mode: Int, offset: Int, filler: Int? = null,
            first: List<Int>? = null, command: (Int) -> String): List<Int> {
            val ids = sortedSetOf<Int>()
            var pages = 0
            var complete = false
            for (base in 0..0xE0 step 32) {
                if (stop != null) break
                val row = if (base == 0 && first != null) first else
                    read(command(base), true) { validPage(it,mode,base,offset,filler) }.singleOrNull()
                if (row == null) break
                pages++
                for (bit in 0..30) if (row[offset+bit/8] and (0x80 shr (bit%8)) != 0)
                    ids += base+bit+1
                if (row.last() and 1 == 0) { complete = true; break }
            }
            val state = if (complete) "COMPLETE" else if (pages > 0) "PARTIAL" else "UNAVAILABLE"
            inventories += LegacyReadInventory(mode, filler.takeIf { mode == 5 }, state,pages,ids.toList())
            return ids.toList()
        }

        val initial = read("0100",true) { validPage(it,1,0,2,null) }.singleOrNull()
        if (initial == null) {
            if (stop == null) stop = "INITIAL_PID00_UNVERIFIED"
            return finish()
        }
        try {
            active()
            if (remaining() <= 0) stop = "BUDGET_EXHAUSTED"
            else {
                protocolRaw = protocolCheck(minOf(remaining(),1500))
                active()
                if (remaining() <= 0) stop = "BUDGET_EXHAUSTED"
                else {
                    protocol = ElmLegacyResponseFrames.fixedProtocol(protocolRaw)
                    if (protocol != target.protocol) stop = "PROTOCOL_UNVERIFIED"
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            stop = "PROTOCOL_UNVERIFIED"
        }
        if (stop != null) return finish()

        // Identity first. Never combine fragments from different source addresses.
        val counts = mutableMapOf<Int,Int>()
        for (kind in inventory(9,3,1) { cmd(9,it) }) {
            if (stop != null) break
            if (kind in ObdJ1979ExtendedVehicleInfo.legacyCountTypes) {
                read(cmd(9,kind),true) { it.size == 3 && it.take(2) == listOf(0x49,kind) && it[2] > 0 }
                    .singleOrNull()?.let { counts[kind] = it[2] }
                continue
            }
            val rows = read(cmd(9,kind)) { it.size == 7 && it.take(2) == listOf(0x49,kind) && it[2] > 0 }
            if (rows.isEmpty()) continue
            val count = counts[ObdJ1979ExtendedVehicleInfo.countType(kind)]
            fun mark(status: String, detail: String) {
                steps[steps.lastIndex] = steps.last().copy(status=status,detail=detail)
            }
            if (count == null || rows.size != count || rows.map { it[2] } != (1..count).toList()) {
                mark("FAILED","INCOMPLETE_OR_AMBIGUOUS_SEQUENCE")
                continue
            }
            val bytes = rows.flatMap { it.drop(3) }
            when (kind) {
                2 -> {
                    val candidate = bytes.drop(3).map(Int::toChar).joinToString("")
                    if (count == 5 && bytes.take(3) == listOf(0,0,0) &&
                        candidate.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) {
                        vin = candidate
                        identification += LegacyReadIdentification(kind,listOf(candidate))
                    } else mark("FAILED","INVALID_VIN_RECORD")
                }
                4 -> {
                    val fields = bytes.chunked(16).map { field ->
                        field.dropLastWhile { it == 0 || it == 32 }
                    }
                    if (count % 4 == 0 && fields.all { it.isNotEmpty() && it.all { b -> b in 32..126 } })
                        identification += LegacyReadIdentification(kind,fields.map { it.map(Int::toChar).joinToString("") })
                    else mark("FAILED","INVALID_CALID_RECORD")
                }
                6 -> identification += LegacyReadIdentification(kind,rows.map { hex(it.drop(3)) })
                8,10,11,13,15 -> {
                    val decoded = ObdJ1979ExtendedVehicleInfo.legacy(kind,count,rows)
                    if (decoded == null) mark("FAILED","INVALID_EXTENDED_INFOTYPE")
                    else identification += LegacyReadIdentification(kind,decoded.values,decoded)
                }
                else -> mark("RAW","UNINTERPRETED_INFOTYPE")
            }
        }
        if (stop == null && target.expectedVin != null && vin != target.expectedVin)
            stop = if (vin == null) "VIN_UNVERIFIED" else "VIN_MISMATCH"
        if (stop != null) return finish()

        for (mode in listOf(3,7,10)) {
            val rows = read(cmd(mode)) { it.size == 7 && it[0] == mode+0x40 }
            ElmLegacyResponseFrames.dtcs(mode,rows)?.let { dtcs[mode] = it }
        }

        fun pidRequest(mode: Int,pid: Int) = if (mode == 2) cmd(2,pid,0) else cmd(1,pid)
        fun pidEvidence(request: String,row: List<Int>) =
            J1979CampaignSemantics.decodePositive(request,hex(row))
                ?:J1979CampaignSemantics.decodeObservation(request,hex(row),"RAW")
        suspend fun readPid(mode: Int,pid: Int): List<Int>? {
            val request = pidRequest(mode,pid)
            val row = read(request,true) {
                if(mode==1&&pid==0x41)it.take(2)==listOf(0x41,pid)&&
                    ObdJ1979OperatingContext.decodeCycle(it.drop(2),null)!=null
                else if(mode==1&&ObdJ1979Status.width(pid)!=null&&
                    ObdJ1979Status.tryRecord(request,hex(it),"RAW")==null)false
                else if(mode==1&&ObdJ1979ScalingContext.isConfiguration(pid))
                    it.take(2)==listOf(0x41,pid)&&ObdJ1979ScalingContext.validConfiguration(pid,it.drop(2))
                else if(mode==1&&ObdJ1979MultiSignal.width(pid)!=null)
                    ObdJ1979MultiSignal.decodeResponse(request,hex(it))!=null
                else pidEvidence(request,it)!=null
            }.singleOrNull() ?: return null
            if(mode==1&&ObdJ1979ScalingContext.isConfiguration(pid)){
                steps[steps.lastIndex]=steps.last().copy(status="RAW",detail="SCALING_CONFIGURATION")
                return row
            }
            if(mode==1&&ObdJ1979MultiSignal.width(pid)!=null){
                val decoded=ObdJ1979MultiSignal.decodeResponse(request,hex(row)) ?: return null
                multiSignals+=ObdJ1979MultiSignal.Record(request,decoded)
                steps[steps.lastIndex]=steps.last().copy(status="RAW",detail="MULTI_SIGNAL_DECODED")
                return row
            }
            val evidence = pidEvidence(request,row) ?: error("Accepted PID shape changed.")
            evidence.measurement()?.let { measurements += LegacyReadMeasurement(it.mode,it.pid,it.name,it.number,it.unit) }
            if (mode == 1 && pid == 1) evidence.readiness()?.let {
                readiness = LegacyReadReadiness(it.milOn,it.confirmedDtcCount,it.compressionIgnition,
                    it.byteB,it.byteC,it.byteD,it.supportedMonitors.toMap())
            }
            if (evidence.status == "RAW")
                steps[steps.lastIndex] = steps.last().copy(status="RAW",detail="UNINTERPRETED_PID")
            return row
        }

        val sensors = sortedSetOf<Int>()
        for (pid in inventory(1,2,first=initial) { cmd(1,it) }) {
            val row = readPid(1,pid)
            if (row != null && pid in setOf(0x13,0x1D)) {
                for (bit in 0..7) if (row[2] and (1 shl bit) != 0) sensors += 1 shl bit
            }
        }
        val trigger = read("020200",true) { it.size == 5 && it.take(3) == listOf(0x42,2,0) }.singleOrNull()
        if (trigger != null) {
            val value = word(trigger,3)
            val dtc = if (value == 0) null else "PCBU"[value ushr 14].toString() +
                ((value ushr 12) and 3) + "%03X".format(Locale.ROOT,value and 0xFFF)
            freeze = LegacyReadFreeze(value != 0,dtc)
        }
        if (freeze?.present == true) {
            for (pid in inventory(2,3,0) { cmd(2,it,0) }.filter { it != 2 }) readPid(2,pid)
        } else inventories += LegacyReadInventory(2,null,
            if (freeze?.present == false) "NOT_APPLICABLE" else "UNAVAILABLE",0,emptyList())
        for (sensor in sensors) {
            for (tid in inventory(5,3,sensor) { cmd(5,it,sensor) }) {
                val rows = read(cmd(5,tid,sensor)) {
                    it.size == (if (tid in 1..4) 4 else 6) && it.take(3) == listOf(0x45,tid,sensor)
                }
                monitors += rows.map { LegacyReadMonitor(5,tid,sensor,hex(it.drop(3))) }
            }
        }
        for (tid in inventory(6,3,0xFF) { cmd(6,it) }) {
            val rows = read(cmd(6,tid)) { it.size == 7 && it.take(2) == listOf(0x46,tid) }
            monitors += rows.map { LegacyReadMonitor(6,tid,null,hex(it.drop(2)),it[2],word(it,3),word(it,5)) }
        }
        inventory(8,3,0) { cmd(8,it,0,0,0,0,0) }
        active()
        if (remaining() <= 0 && stop == null) stop = "BUDGET_EXHAUSTED"
        return finish()
    }

    /** Headerless legacy records from the former Python ELM scan. A record
     * index is not an ECU address, including when only one record is returned. */
    data class AnonymousRecord<T>(val requestHex: String,val responseIndex: Int,val value: T)
    data class AnonymousDtc(val mode: Int,val anonymousRecords: List<List<String>>?)
    data class AnonymousReport(val expectedProtocol: Int,val observedProtocol: Int?,
        val anonymousVinCandidate: String?,val completed: Boolean,val stopReason: String?,
        val steps: List<LegacyReadStep>,val inventory: List<LegacyReadInventory>,
        val dtcModes: List<AnonymousDtc>,
        val measurements: List<AnonymousRecord<LegacyReadMeasurement>>,
        val multiSignalRecords: List<AnonymousRecord<ObdJ1979MultiSignal.Record>>,
        val statusRecords: List<AnonymousRecord<ObdJ1979Status.Record>>,
        val freezeTriggers: List<AnonymousRecord<LegacyReadFreeze>>?,
        val monitorRecords: List<AnonymousRecord<LegacyReadMonitor>>,
        val advertisedControlTests: List<Int>,val durationMs: Long) {
        val responderAttribution = "ANONYMOUS"
        val scope = "FUNCTIONAL_ANONYMOUS"
        val selectedResponseSource: String? = null
        val observedVin: String? = null
        val readiness: LegacyReadReadiness? = null
        val wholeVehicleCoverageVerified = false
        val physicalVehicleVerified = false
        val vinMatch = "NOT_REQUESTED"
        val notExecuted = listOf("MODE_04_CLEAR","MODE_08_CONTROL")
        val legacyMonitorResults get()=ObdLegacyMonitorValues.project(steps.map {
            ObdLegacyMonitorValues.Observation(it.requestHex,it.status,it.acceptedRecords)
        })
    }

    fun anonymousRecords(command: String,raw: String): List<List<Int>> {
        require(allowsRead(command)&&raw.length<=32768)
        val records=raw.replace('>','\n').lineSequence()
            .map { it.uppercase(Locale.ROOT).filterNot(Char::isWhitespace) }
            .filter { it.isNotEmpty()&&it!=command&&it!="SEARCHING..." }
            .toList()
        require(records.isNotEmpty()&&records.size<=128) { "No or excessive legacy responses" }
        return records.map { row ->
            require(row.matches(Regex("(?:[0-9A-F]{2}){1,7}"))) { "Malformed or unavailable legacy response" }
            row.chunked(2).map { it.toInt(16) }
        }
    }

    /** Native translation of j1979_legacy.scan with source=None.
     * Keep the anonymous order and all record indices. Do not reuse the
     * selected-source context or turn a candidate VIN into an observed VIN. */
    suspend fun runAnonymous(expectedProtocol: Int,
        exchange: suspend (String,Long)->String,
        protocolCheck: suspend (Long)->String,
        requireCurrent: ()->Unit,
        budgetMs: Long=180000,
        clock: ()->Long={System.nanoTime()/1000000}): AnonymousReport {
        require(expectedProtocol in 1..5&&budgetMs in 1..600000)
        val start=clock()
        val steps=mutableListOf<LegacyReadStep>()
        val inventories=mutableListOf<LegacyReadInventory>()
        val dtcs=mutableListOf<AnonymousDtc>()
        val measurements=mutableListOf<AnonymousRecord<LegacyReadMeasurement>>()
        val multi=mutableListOf<AnonymousRecord<ObdJ1979MultiSignal.Record>>()
        val states=mutableListOf<AnonymousRecord<ObdJ1979Status.Record>>()
        val monitors=mutableListOf<AnonymousRecord<LegacyReadMonitor>>()
        var freeze: List<AnonymousRecord<LegacyReadFreeze>>?=null
        var vin: String?=null
        var protocol: Int?=null
        var stop: String?=null
        fun remaining()=budgetMs-(clock()-start)
        suspend fun active(){currentCoroutineContext().ensureActive();requireCurrent()}
        suspend fun read(request: String,valid:(List<Int>)->Boolean):List<List<Int>> {
            if(stop!=null)return emptyList()
            check(allowsRead(request))
            if(remaining()<=0){stop="BUDGET_EXHAUSTED";return emptyList()}
            val begun=clock()
            var raw:String?=null
            var accepted=emptyList<List<Int>>()
            var status="NOT_TESTED"
            var detail:String?=null
            try{
                active()
                raw=exchange(request,minOf(remaining().coerceAtLeast(1),4000))
                active()
                if(remaining()<=0){stop="BUDGET_EXHAUSTED";detail="LATE_RESPONSE"}
                else{
                    val parsed=anonymousRecords(request,raw)
                    val matches=parsed.filter(valid)
                    if(matches.size==parsed.size&&matches.isNotEmpty()){
                        accepted=matches;status="PASSED"
                    }else{
                        detail="MIXED_OR_UNMATCHED_RECORDS"
                        if(matches.isNotEmpty())status="FAILED"
                    }
                }
            }catch(e:CancellationException){throw e}
            catch(e:IllegalArgumentException){detail=e.message?:"INVALID_RESPONSE"}
            catch(e:Exception){stop="TRANSPORT_ERROR";status="FAILED";detail=e.javaClass.simpleName}
            steps+=LegacyReadStep(request,raw,emptyList(),accepted.map(::hex),status,detail,
                (clock()-begun).coerceAtLeast(0))
            return accepted
        }
        suspend fun inventory(mode:Int,offset:Int,filler:Int?=null,
            first:List<List<Int>>?=null,request:(Int)->String):List<Int>{
            val ids=sortedSetOf<Int>()
            var pages=0
            var complete=false
            for(base in 0..224 step 32){
                val rows=if(base==0&&first!=null)first else read(request(base)){
                    it.size==offset+4&&it.take(2)==listOf(mode+0x40,base)&&
                        (filler==null||it[2]==filler)&&(base!=224||it.last() and 1==0)
                }
                if(rows.isEmpty())break
                // Preserve first-page observations but never attribute
                // a continuation union to one unidentified control ECU.
                if(mode==8&&base!=0&&rows.size!=1){
                    steps[steps.lastIndex]=steps.last().copy(status="FAILED",
                        detail="AMBIGUOUS_ANONYMOUS_CONTROL_CONTINUATION",acceptedRecords=emptyList())
                    break
                }
                pages++
                for(row in rows)for(bit in 0..30)
                    if(row[offset+bit/8] and (0x80 shr(bit%8))!=0)ids+=base+bit+1
                if(rows.none{it.last() and 1!=0}){complete=true;break}
                if(mode==8&&rows.size!=1)break
            }
            inventories+=LegacyReadInventory(mode,filler.takeIf{mode==5},
                if(complete)"COMPLETE" else if(pages>0)"PARTIAL" else "UNAVAILABLE",pages,ids.toList())
            return ids.toList()
        }
        val first=read("0100"){it.size==6&&it.take(2)==listOf(0x41,0)}
        if(first.isNotEmpty()){
            try{
                active()
                if(remaining()<=0)stop="BUDGET_EXHAUSTED"
                else {
                    val actual=ElmLegacyResponseFrames.fixedProtocol(protocolCheck(minOf(remaining(),2000)))
                    active()
                    if(remaining()<=0)stop="BUDGET_EXHAUSTED"
                    else if(actual!=expectedProtocol)stop="PROTOCOL_MISMATCH"
                    else protocol=actual
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){stop="PROTOCOL_UNVERIFIED"}
        }else if(stop==null)stop="NO_POSITIVE_PID00"
        val pids=if(stop==null)inventory(1,2,first=first){cmd(1,it)} else emptyList()
        for(mode in listOf(3,7,10)){
            val rows=read(cmd(mode)){it.size==7&&it[0]==mode+0x40}
            dtcs+=AnonymousDtc(mode,rows.takeIf{it.isNotEmpty()}?.map{
                ElmLegacyResponseFrames.dtcs(mode,listOf(it))?:emptyList()
            })
        }
        suspend fun readPid(mode:Int,pid:Int):List<List<Int>>{
            val request=if(mode==2)cmd(2,pid,0) else cmd(1,pid)
            fun evidence(row:List<Int>)=J1979CampaignSemantics.decodeObservation(
                request.chunked(2).map{it.toInt(16).toByte()}.toByteArray(),row.map{it.toByte()}.toByteArray())
            val rows=read(request){row->
                val decoded=evidence(row)
                decoded?.status in setOf("PASSED","RAW")&&
                    (mode!=1||ObdJ1979MultiSignal.width(pid)==null||ObdJ1979MultiSignal.decodeResponse(request,hex(row))!=null)&&
                    (mode!=1||pid==0x65||ObdJ1979Status.width(pid)==null||ObdJ1979Status.tryRecord(request,hex(row),"RAW")!=null)&&
                    (mode!=1||!ObdJ1979ScalingContext.isConfiguration(pid)||ObdJ1979ScalingContext.validConfiguration(pid,row.drop(2)))&&
                    (mode!=1||pid!=0x41||ObdJ1979OperatingContext.decodeCycle(row.drop(2),null)!=null)
            }
            for((index,row) in rows.withIndex()){
                evidence(row)?.measurement()?.let{m->measurements+=AnonymousRecord(request,index,
                    LegacyReadMeasurement(m.mode,m.pid,m.name,m.number,m.unit))}
                ObdJ1979MultiSignal.tryRecord(request,hex(row),"PASSED")?.let{multi+=AnonymousRecord(request,index,it)}
                if(pid!=0x65)ObdJ1979Status.tryRecord(request,hex(row),"PASSED")?.let{states+=AnonymousRecord(request,index,it)}
            }
            return rows
        }
        val sensors=sortedSetOf<Int>()
        for(pid in pids){
            val rows=readPid(1,pid)
            if(pid in setOf(0x13,0x1D))for(row in rows)for(bit in 0..7)
                if(row[2] and (1 shl bit)!=0)sensors+=1 shl bit
        }
        val triggers=read("020200"){it.size==5&&it.take(3)==listOf(0x42,2,0)}
        if(triggers.isNotEmpty())freeze=triggers.mapIndexed{index,row->
            val value=word(row,3)
            AnonymousRecord("020200",index,LegacyReadFreeze(value!=0,
                if(value==0)null else "PCBU"[value ushr 14].toString()+((value ushr 12)and 3)+
                    "%03X".format(Locale.ROOT,value and 0xFFF)))
        }
        if(freeze?.any{it.value.present}==true)
            for(pid in inventory(2,3,0){cmd(2,it,0)})if(pid!=2)readPid(2,pid)
        for(sensor in sensors)for(tid in inventory(5,3,sensor){cmd(5,it,sensor)}){
            val request=cmd(5,tid,sensor)
            val rows=read(request){it.size==(if(tid in 1..4)4 else 6)&&it.take(3)==listOf(0x45,tid,sensor)}
            rows.forEachIndexed{index,row->monitors+=AnonymousRecord(request,index,
                LegacyReadMonitor(5,tid,sensor,hex(row.drop(3))))}
        }
        for(tid in inventory(6,3,255){cmd(6,it)}){
            val request=cmd(6,tid)
            val rows=read(request){it.size==7&&it.take(2)==listOf(0x46,tid)}
            rows.forEachIndexed{index,row->monitors+=AnonymousRecord(request,index,
                LegacyReadMonitor(6,tid,null,hex(row.drop(2)),row[2],word(row,3),word(row,5)))}
        }
        val controls=inventory(8,3,0){cmd(8,it,0,0,0,0,0)}
        // Anonymous identity is acquired last, and only a complete sequence
        // of one VIN candidate is projected. No other InfoType is attributed.
        val counts=mutableMapOf<Int,Int>()
        for(kind in inventory(9,3,1){cmd(9,it)}){
            if(kind in ObdJ1979ExtendedVehicleInfo.legacyCountTypes){
                read(cmd(9,kind)){it.size==3&&it.take(2)==listOf(0x49,kind)&&it[2]>0}
                    .singleOrNull()?.let{counts[kind]=it[2]}
                continue
            }
            val rows=read(cmd(9,kind)){it.size==7&&it.take(2)==listOf(0x49,kind)&&it[2]>0}
            if(rows.isEmpty())continue
            val count=counts[ObdJ1979ExtendedVehicleInfo.countType(kind)]
            if(count==null||rows.size!=count||rows.map{it[2]}!=(1..count).toList()){
                steps[steps.lastIndex]=steps.last().copy(status="NOT_TESTED",detail="INCOMPLETE_OR_AMBIGUOUS_SEQUENCE")
                continue
            }
            if(kind==2){
                val data=rows.flatMap{it.drop(3)}
                val candidate=data.drop(3).map(Int::toChar).joinToString("")
                if(count==5&&data.take(3)==listOf(0,0,0)&&candidate.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))vin=candidate
                else steps[steps.lastIndex]=steps.last().copy(status="FAILED",detail="INVALID_VIN_RECORD")
            }
        }
        return AnonymousReport(expectedProtocol,protocol,vin,stop==null,stop,steps.toList(),inventories.toList(),
            dtcs.toList(),measurements.toList(),multi.toList(),states.toList(),freeze,monitors.toList(),controls,
            (clock()-start).coerceAtLeast(0))
    }

    // Historical Python report shape, separate from the existing UI's
    // camelCase export. These helpers never initiate ECU traffic.
    private fun nullable(value:Any?):Any=value?:org.json.JSONObject.NULL
    private fun json(vararg fields:Pair<String,Any?>)=org.json.JSONObject().also { obj ->
        fields.forEach { (key,value)->obj.put(key,nullable(value)) }
    }
    private fun array(values:Collection<*>)=org.json.JSONArray(values)
    private fun attributed(record:org.json.JSONObject,source:String?,index:Int?=null)=record
        .put("source",nullable(source))
        .put("responder_attribution",if(source==null)"ANONYMOUS" else "SELECTED_RESPONSE_HEADER")
        .also{if(index!=null)it.put("response_index",index)}
    private fun frameJson(f:LegacyReadFrame)=json("source" to f.source,"raw_hex" to f.rawHex,"payload_hex" to f.payloadHex)
    private fun discoveryFrame(f:ElmLegacyResponseFrames.Frame)=frameJson(
        LegacyReadFrame(ElmLegacyResponseFrames.hex(f.source),f.rawHex,hex(f.payload)))
    private fun stepJson(step:LegacyReadStep,source:String?)=json(
        "request_hex" to step.requestHex,"raw_response" to step.rawResponse,
        "frames" to array(step.frames.map(::frameJson)),"records_hex" to array(step.acceptedRecords),
        "status" to step.status,"detail" to step.detail,"duration_ms" to step.durationMs,
        "selected_response_source" to source)
    private fun inventoryJson(i:LegacyReadInventory,source:String?)=attributed(json(
        "mode" to i.mode,"sensor_mask" to i.sensorMask,"state" to i.state,
        "verified_pages" to i.verifiedPages,"advertised_ids" to array(i.advertisedIds)),source)
    private fun measurementJson(m:LegacyReadMeasurement)=json(
        "mode" to m.mode,"pid" to m.pid,"name" to m.name,"number" to m.number,"unit" to m.unit)
    private fun signalsJson(m:ObdJ1979MultiSignal.Record)=json("request_hex" to m.requestHex,
        "signals" to array(m.signals.map { s -> json("pid" to s.pid,"name" to s.name,
            "unit" to s.unit,"number" to s.number,"raw_encoded" to s.rawEncoded) }))
    private fun statusJson(s:ObdJ1979Status.Record)=J1979DerivedEvidenceJson.states(listOf(s)).getJSONObject(0)
    private fun freezeJson(f:LegacyReadFreeze)=json("present" to f.present,"dtc" to f.dtc)
    private fun monitorJson(m:LegacyReadMonitor)=json("mode" to m.mode,"test_id" to m.testId).also {
        if(m.mode==5)it.put("sensor_mask",nullable(m.sensorMask)).put("encoded_data_hex",m.encodedDataHex)
        else it.put("component_and_limit_encoded",nullable(m.componentAndLimitEncoded))
            .put("value_encoded",nullable(m.valueEncoded)).put("limit_encoded",nullable(m.limitEncoded))
    }
    private fun monitorProjection(p:ObdLegacyMonitorValues.Projected):org.json.JSONObject {
        val r=p.record
        return json("request_hex" to p.requestHex,"record_index" to p.recordIndex,
            "mode" to r.mode,"test_id" to r.testId,"sensor_mask" to r.sensorMask,
            "encoded_data_hex" to r.encodedDataHex,"value_encoded" to r.valueEncoded,
            "monitor_verdict" to null).also {
            if(r.mode==5)it.put("minimum_encoded",nullable(r.minimumEncoded))
                .put("maximum_encoded",nullable(r.maximumEncoded))
            else it.put("component_and_limit_encoded",nullable(r.componentAndLimitEncoded))
                .put("component_id",nullable(r.componentId)).put("limit_type",nullable(r.limitType))
                .put("limit_encoded",nullable(r.limitEncoded)).put("encoded_relation",nullable(r.encodedRelation))
            it.put("scaled",nullable(r.scaled?.let { s -> json("definition" to s.definition,
                "name" to s.name,"unit" to s.unit,"value" to s.value,"minimum" to s.minimum,
                "maximum" to s.maximum,"numeric_relation" to s.numericRelation) }))
        }
    }
    private fun extendedJson(r:ObdJ1979ExtendedVehicleInfo.Result,source:String)=
        json("info_type" to r.infoType,"source" to source).also {
            if(r.values.isNotEmpty())it.put("values",array(r.values))
            else it.put("general_denominator",nullable(r.generalDenominator))
                .put("ignition_cycles",nullable(r.ignitionCycles)).put("counter_count",nullable(r.counterCount))
                .put("regulatory_verdict",org.json.JSONObject.NULL)
                .put("monitors",array(r.monitors.map { m -> json("monitor" to m.monitor,
                    "numerator" to m.numerator,"denominator" to m.denominator,"ratio" to m.ratio) }))
        }
    private fun commonReport(protocol:Int,actual:Int?,scope:String,complete:Boolean,stop:String?,duration:Long)=json(
        "expected_protocol" to protocol,"observed_protocol" to actual,
        "protocol_name" to listOf("SAE J1850 PWM","SAE J1850 VPW","ISO 9141-2",
            "ISO 14230-4 slow init","ISO 14230-4 fast init")[protocol-1],
        "scope" to scope,"completed" to complete,"stop_reason" to stop,"cancelled" to (stop=="CANCELLED"),
        "duration_ms" to duration,"physical_vehicle_verified" to false,"whole_vehicle_coverage_verified" to false,
        "not_executed" to array(listOf("MODE_04_CLEAR","MODE_08_CONTROL")))

    fun portableDiscovery(d:ElmLegacyResponseFrames.DiscoveryEvidence)=commonReport(d.expectedProtocol,
        d.observedProtocol,d.scope,d.completed,d.stopReason,d.durationMs)
        .put("observed_vin",org.json.JSONObject.NULL)
        .put("responders",array(d.responders.map { r -> json("source" to r.source,"status" to r.status,
            "detail" to r.detail,"supported_pids" to r.supportedPids?.let(::array),
            "has_next_page" to r.hasNextPage,"frames" to array(r.frames.map(::discoveryFrame))) }))
        .put("steps",array(listOf(json("request_hex" to d.requestHex,"raw_response" to d.rawResponse,
            "frames" to array(d.frames.map(::discoveryFrame)),"status" to d.stepStatus,
            "detail" to d.stopReason,"duration_ms" to d.durationMs))))

    fun portableSelected(r:LegacyReadReport):org.json.JSONObject {
        val source=r.target.sourceHex
        val monitorIndices=mutableMapOf<Triple<Int,Int,Int?>,Int>()
        return commonReport(r.target.protocol,r.observedProtocol,"FUNCTIONAL_SELECTED_RESPONSE",
            r.completed,r.stopReason,r.durationMs)
            .put("responder_attribution","SELECTED_RESPONSE_HEADER").put("selected_response_source",source)
            .put("other_response_sources",array(r.otherSources)).put("declared_vin",nullable(r.target.expectedVin))
            .put("observed_vin",nullable(r.observedVin)).put("anonymous_vin_candidate",org.json.JSONObject.NULL)
            .put("vin_match",r.vinMatch).put("steps",array(r.steps.map { stepJson(it,source) }))
            .put("inventory",array(r.inventory.map { inventoryJson(it,source) }))
            .put("dtc_modes",array(r.dtcModes.map { attributed(json("mode" to it.mode,
                "codes" to it.codes?.sorted()?.let(::array),"anonymous_records" to null),source) }))
            .put("measurements",array(r.measurements.map { attributed(measurementJson(it),source,0) }))
            .put("multi_signal_records",array(r.multiSignalRecords.map { attributed(signalsJson(it),source,0) }))
            .put("status_records",array(r.statusRecords.map { attributed(statusJson(it),source,0) }))
            .put("identification",array(r.identification.filter { it.values.isNotEmpty() }.map {
                json("info_type" to it.infoType,"values" to array(it.values),"source" to source) }))
            .put("extended_vehicle_info",array(r.identification.mapNotNull { it.extended?.let { e -> extendedJson(e,source) } }))
            .put("readiness",nullable(r.readiness?.let { json("mil_on" to it.milOn,
                "confirmed_dtc_count" to it.confirmedDtcCount,"compression_ignition" to it.compressionIgnition,
                "byte_b" to it.byteB,"byte_c" to it.byteC,"byte_d" to it.byteD,
                "supported_monitors" to org.json.JSONObject(it.supportedMonitors)) }))
            .put("freeze_triggers",nullable(r.freezeTrigger?.let { array(listOf(attributed(freezeJson(it),source,0))) }))
            .put("monitor_records",array(r.monitors.map {
                val key=Triple(it.mode,it.testId,it.sensorMask)
                val index=monitorIndices.getOrDefault(key,0)
                monitorIndices[key]=index+1
                attributed(monitorJson(it),source,index)
            }))
            .put("legacy_monitor_results",array(r.legacyMonitorResults.map(::monitorProjection)))
            .put("advertised_control_tests",array(r.inventory.firstOrNull { it.mode==8 }?.advertisedIds.orEmpty()))
            .put("contextual_measurements",J1979ScalingJson.encode(r.contextualMeasurements))
            .put("operating_context",J1979OperatingContextJson.encode(r.operatingContext))
            .also { LegacyMode08EvidenceJson.append(it,r) }
    }

    fun portableAnonymous(r:AnonymousReport)=commonReport(r.expectedProtocol,r.observedProtocol,r.scope,
        r.completed,r.stopReason,r.durationMs)
        .put("responder_attribution","ANONYMOUS").put("selected_response_source",org.json.JSONObject.NULL)
        .put("other_response_sources",array(emptyList<String>())).put("declared_vin",org.json.JSONObject.NULL)
        .put("observed_vin",org.json.JSONObject.NULL).put("anonymous_vin_candidate",nullable(r.anonymousVinCandidate))
        .put("vin_match",r.vinMatch).put("steps",array(r.steps.map { stepJson(it,null) }))
        .put("inventory",array(r.inventory.map { inventoryJson(it,null) }))
        .put("dtc_modes",array(r.dtcModes.map { attributed(json("mode" to it.mode,"codes" to null,
            "anonymous_records" to it.anonymousRecords?.let { rows -> array(rows.map(::array)) }),null) }))
        .put("measurements",array(r.measurements.map { attributed(measurementJson(it.value),null,it.responseIndex) }))
        .put("multi_signal_records",array(r.multiSignalRecords.map { attributed(signalsJson(it.value),null,it.responseIndex) }))
        .put("status_records",array(r.statusRecords.map { attributed(statusJson(it.value),null,it.responseIndex) }))
        .put("identification",org.json.JSONArray()).put("extended_vehicle_info",org.json.JSONArray())
        .put("readiness",org.json.JSONObject.NULL)
        .put("freeze_triggers",nullable(r.freezeTriggers?.let { rows -> array(rows.map {
            attributed(freezeJson(it.value),null,it.responseIndex) }) }))
        .put("monitor_records",array(r.monitorRecords.map { attributed(monitorJson(it.value),null,it.responseIndex) }))
        .put("legacy_monitor_results",array(r.legacyMonitorResults.map(::monitorProjection)))
        .put("advertised_control_tests",array(r.advertisedControlTests))
        .put("contextual_measurements",J1979ScalingJson.encode(ObdJ1979ScalingContext.legacyProject(
            r.steps.map { ObdJ1979ScalingContext.LegacyObservation(it.requestHex,null,it.acceptedRecords,it.status) },null)))
        .put("operating_context",J1979OperatingContextJson.encode(ObdJ1979OperatingContext.project(emptyList())))

    /** Native argument contract from j1979_legacy_cli.py. Android callers
     * supply an explicit USB endpoint label rather than a Linux tty path.
     * No hardware is opened by parsing. */
    data class PortableOptions(val port:String,val baud:Int,val protocol:Int,
        val output:java.nio.file.Path,val budgetMs:Long,val source:Int?,val discovery:Boolean,
        val expectedVin:String?) {
        val headered get()=discovery||source!=null
        init{
            require(port.isNotBlank()&&port.length<=512&&port.none { it.isISOControl() })
            require(baud in setOf(9600,19200,38400,57600,115200,230400)&&protocol in 1..5)
            require(budgetMs in 1..600000&&!(discovery&&source!=null))
            require(source==null||ElmLegacyResponseFrames.validSource(source))
            require(expectedVin==null||source!=null&&expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        }
    }
    fun parsePortableOptions(args:List<String>):PortableOptions{
        val values=mutableMapOf<String,String>()
        var confirmed=false
        var index=0
        while(index<args.size){
            val flag=args[index++]
            if(flag in setOf("--confirm-dedicated-adapter","--confirm-physical-channel")){
                require(!confirmed){"Duplicate dedicated confirmation"}
                confirmed=true;continue
            }
            require(flag in setOf("--port","--baud","--protocol","--output","--budget","--budget-ms","--source","--vin")&&
                index<args.size&&!args[index].startsWith("--")&&flag !in values){"Unexpected or duplicate legacy option"}
            values[flag]=args[index++]
        }
        require(confirmed){"Dedicated adapter confirmation required"}
        fun mandatory(key:String)=requireNotNull(values[key]){"Missing $key"}
        require(!("--budget" in values&&"--budget-ms" in values)){"Duplicate campaign budget"}
        val budget=values["--budget"]?.let {
            val seconds=it.toBigDecimalOrNull()?:throw IllegalArgumentException("Invalid budget")
            require(seconds>java.math.BigDecimal.ZERO&&seconds<=java.math.BigDecimal(600))
            seconds.movePointRight(3).setScale(0,java.math.RoundingMode.CEILING).longValueExact()
        }?:values["--budget-ms"]?.toLong()?:180000L
        val selected=values["--source"]
        val discover=selected.equals("discover",ignoreCase=true)
        val source=selected?.takeUnless{discover}?.let {
            require(it.matches(Regex("[0-9A-Fa-f]{2}")))
            it.toInt(16)
        }
        return PortableOptions(mandatory("--port"),values["--baud"]?.toInt()?:38400,
            mandatory("--protocol").toInt(),java.nio.file.Paths.get(mandatory("--output")),
            budget,source,discover,values["--vin"])
    }

    /** Port of the standalone Python execution/receipt lifecycle.
     * Reserve the private file before opening the dedicated wire. No fallback
     * to an existing shared adapter or a nonexclusive document-provider write. */
    suspend fun executePortable(options:PortableOptions,version:String,
        open:suspend (PortableOptions)->ElmLegacyResponseFrames.SerialSession,
        requireCurrent:()->Unit={},clock:()->Long={System.nanoTime()/1000000}):org.json.JSONObject {
        require(version.isNotBlank())
        val file=java.nio.channels.FileChannel.open(options.output,
            setOf(java.nio.file.StandardOpenOption.CREATE_NEW,java.nio.file.StandardOpenOption.WRITE),
            java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")))
        return file.use {
            val started=java.time.Instant.now().toString()
            var result=commonReport(options.protocol,null,
                if(options.discovery)"FUNCTIONAL_DISCOVERY" else if(options.headered)"FUNCTIONAL_SELECTED_RESPONSE"
                    else "FUNCTIONAL_ANONYMOUS",false,null,0)
                .put("observed_vin",org.json.JSONObject.NULL).put("steps",org.json.JSONArray())
            var cancellation:CancellationException?=null
            val start=clock()
            try{
                currentCoroutineContext().ensureActive()
                requireCurrent()
                open(options).use { session ->
                    require(session.protocol==options.protocol&&session.baud==options.baud&&
                        session.headered==options.headered){"Opened adapter differs from approved scope"}
                    session.configure()
                    result=when{
                        options.discovery->portableDiscovery(ElmLegacyResponseFrames.discoverEvidence(
                            options.protocol,session::exchange,{session.observedProtocol()},options.budgetMs,clock,
                            current={requireCurrent();true}))
                        options.source!=null->portableSelected(run(LegacyReadTarget(options.protocol,options.source,
                            options.expectedVin),session::exchange,{ms->session.observedProtocol(ms).toString()},
                            requireCurrent,options.budgetMs,clock))
                        else->portableAnonymous(runAnonymous(options.protocol,session::exchange,
                            {ms->session.observedProtocol(ms).toString()},requireCurrent,options.budgetMs,clock))
                    }
                }
            }catch(e:Exception){
                if(e is CancellationException)cancellation=e
                if(e !is CancellationException&&e !is java.io.IOException&&e !is IllegalArgumentException&&
                    e !is IllegalStateException&&e !is SecurityException&&e !is java.util.concurrent.TimeoutException)throw e
                result.put("completed",false).put("transport_error",e.javaClass.simpleName)
                    .put("cancelled",e is CancellationException||result.optBoolean("cancelled"))
                if(result.isNull("stop_reason"))result.put("stop_reason",
                    if(e is CancellationException)"CANCELLED" else e.javaClass.simpleName)
                if(result.optLong("duration_ms")==0L)result.put("duration_ms",(clock()-start).coerceAtLeast(0))
            }
            result.put("schema",if(options.discovery)"camarodiag-functional-j1979-legacy-discovery-v1"
                else "camarodiag-functional-j1979-legacy-v1")
                .put("protocol","SAE-J1979").put("version",version)
                .put("transport",if(options.headered)"ELM_SERIAL_LEGACY_HEADERED" else "ELM_SERIAL_LEGACY")
                .put("selected_response_source",nullable(options.source?.let(ElmLegacyResponseFrames::hex)))
                .put("declared_vin",nullable(options.expectedVin)).put("port",options.port).put("baud",options.baud)
                .put("started_at_utc",started).put("finished_at_utc",java.time.Instant.now().toString())
            // Synchronous bounded file persistence even when the coroutine was
            // cancelled: retain incomplete evidence, then propagate cancellation.
            try{
                val bytes=java.nio.ByteBuffer.wrap((result.toString(2)+"\n").toByteArray(Charsets.UTF_8))
                while(bytes.hasRemaining())if(file.write(bytes)<=0)throw java.io.IOException("Incomplete report write")
                file.force(true)
            }catch(e:Exception){
                cancellation?.let { cancelled -> cancelled.addSuppressed(e);throw cancelled }
                throw e
            }
            cancellation?.let { throw it }
            result
        }
    }
}
