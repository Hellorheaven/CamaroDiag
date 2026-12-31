package com.camarodiag.gen5.data.obd

import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext

/** A single-command OBD transport. Implement with Bluetooth/USB/Wi-Fi ELM or a documented provider. */
fun interface ObdCommandChannel {
    suspend fun command(command: String, timeoutMs: Long): String
}

data class ObdValue(
    val pid: Int,
    val name: String,
    val value: String,
    val unit: String = "",
    val raw: List<Int>,
    val responder: String? = null
) {
    /** A value at the encoded temperature limit is not automatically a
     * sensor failure or valid physical temperature. Retain the evidence. */
    val temperatureAtEncodingLimit: Boolean get() = when (pid) {
        0x05, 0x0F, 0x46, 0x5C -> raw.singleOrNull() in setOf(0, 255)
        else -> false
    }

    /** Preserve encoded extremes as wire evidence, not proof of actual
     * fuel adaptation or a fault on a vehicle without verified engine scope. */
    val fuelTrimAtEncodingLimit: Boolean get() =
        ObdJ1979OperatingContext.isTrim(pid) && raw.any { it in setOf(0, 255) }
}

data class ObdDtc(val code: String, val status: String)

/** Null means no verified positive read; it never means zero DTCs. */
/** Source-specific DTC evidence. A valid code does not establish that
 * every observed ECU answered or that all vehicle ECUs were queried. */
data class ObdDtcModeRead(
    val mode: Int,
    val rawResponse: String,
    val recordsByResponder: Map<String, List<ObdDtc>>,
    val unresolvedResponders: Set<String>,
    val complete: Boolean,
    /** Null means no verified anonymous response, empty means verified zero in
     * the observed anonymous record(s), not complete vehicle/ECU coverage. */
    val anonymousRecords: List<ObdDtc>? = null
)

data class PhysicalObdDtcSnapshot(
    val confirmed: List<ObdDtc>?,
    val pending: List<ObdDtc>?,
    val permanent: List<ObdDtc>?,
    val reads: List<ObdDtcModeRead> = emptyList()
) {
    /** A positive empty list is evidence; three unavailable modes are not. */
    val hasReadbackEvidence: Boolean get() = confirmed != null || pending != null || permanent != null
    val unavailableModes: Set<Int> get() = buildSet {
        if (confirmed == null) add(3)
        if (pending == null) add(7)
        if (permanent == null) add(10)
        reads.filterNot { it.complete }.forEach { add(it.mode) }
    }
    val records: List<ObdDtc> get() = confirmed.orEmpty() + pending.orEmpty() + permanent.orEmpty()
    val modeCounts: Map<Int, Int?> get() = linkedMapOf(3 to confirmed?.size, 7 to pending?.size, 10 to permanent?.size)
}

/** Standard Mode 09 evidence, not OEM ECU authentication. A functional
 * headerless result never supplies a responder association; a pinned physical
 * transport may explicitly supply it. Incomplete streams remain
 * explicitly unresolved, even if a different ECU answered successfully. */
data class ObdMode09IdentityEvidence(
    val recordsByResponder: Map<String, List<String>> = emptyMap(),
    val unresolvedResponders: Set<String> = emptySet(),
    val headerlessValues: List<String> = emptyList(),
    val physicalResponse: String? = null,
    val headerlessResponse: String? = null,
    val physicalAttributionIncomplete: Boolean = false,
    val nonstandardEcuNamesByResponder: Map<String, List<String>> = emptyMap(),
    val nonstandardHeaderlessEcuNames: List<String> = emptyList(),
    /** Independent responses in wire order, including rejected retries. */
    val rawAttempts: List<String> = listOfNotNull(headerlessResponse, physicalResponse)
) {
    // Exact value overlap is not an ECU association. Keep every distinct
    // anonymous value that has no matching addressed observation.
    val unattributedValues: List<String> get() {
        val observed = recordsByResponder.values.flatten().toSet()
        return headerlessValues.filterNot { it in observed }
    }
}

data class ObdEcuIdentification(
    val vin: String?,
    val calibrationIds: List<String>,
    val calibrationVerificationNumbers: List<String>,
    val ecuNames: List<String>,
    val respondingEcuAddresses: List<String>,
    val mode09IdentityEvidence: Map<Int, ObdMode09IdentityEvidence> = emptyMap()
)

/** Raw observations are evidence, not necessarily a valid or decoded measurement. */
data class ObdMode01Observation(
    val responder: String?,
    val bytes: List<Int>,
    val eligibleForDecode: Boolean,
    val decodedValueCount: Int,
    /** Original count before display-oriented deduplication, for forensic parity. */
    val wireRecordCount: Int = 1
)

data class ObdMode01Read(
    val pid: Int,
    val rawResponse: String,
    val observations: List<ObdMode01Observation>,
    /** Independent responses in acquisition order; rawResponse is the selected attempt. */
    val rawAttempts: List<String> = listOf(rawResponse)
)

data class ObdFreezeFrameRead(val pid: Int, val rawResponse: String, val verifiedBytes: List<Int>?)

/** Frame 00 trigger state is deliberately distinct from an absent measurement.
 * An explicit zero DTC means no stored frame for the observed responder only. */
enum class ObdFreezeTriggerStatus { PRESENT, ABSENT, UNVERIFIED, CONFLICTING }
data class ObdFreezeTriggerEvidence(
    val rawResponse:String,
    val status:ObdFreezeTriggerStatus,
    val observations:List<CamaroUdsProtocol.PidObservation>,
    val selectedResponder:String?
)

data class ObdVehicleInfoRead(val infoType: Int, val rawResponse: String, val positiveRecords: List<List<Int>>,
    val extendedRecords: List<ObdJ1979ExtendedVehicleInfo.Result> = emptyList(),
    val recordsByResponder: Map<String, List<List<Int>>> = emptyMap(),
    val expectedResponders: Set<String> = emptySet(),
    val unresolvedResponders: Set<String> = emptySet(),
    val unexpectedResponders: Set<String> = emptySet(),
    val responseComplete: Boolean? = null,
    val rawAttempts: List<String> = listOf(rawResponse))

/** CAN Mode 06 acquisition evidence. Anonymous observations never obtain
 * an ECU address; unqueried MIDs are distinct from a missing response. */
data class ObdCanMode06Page(
    val baseMid: Int, val rawResponse: String?,
    val supportByResponder: Map<String, ObdCanMonitorRecords.Support>,
    val anonymousSupport: ObdCanMonitorRecords.Support?,
    val complete: Boolean,
    val rawAttempts: List<String> = listOfNotNull(rawResponse)
)
data class ObdCanMode06Read(
    val mid: Int, val rawResponse: String?,
    val expectedResponders: Set<String>,
    val recordsByResponder: Map<String, List<ObdCanMonitorRecords.Result>>,
    val anonymousRecords: List<ObdCanMonitorRecords.Result>,
    val unexpectedResponders: Set<String>,
    val complete: Boolean,
    val rawAttempts: List<String> = listOfNotNull(rawResponse)
) {
    val queried: Boolean get() = rawResponse != null
    val unresolvedResponders: Set<String> get() = expectedResponders - recordsByResponder.keys
}
data class ObdCanMode06Report(
    val supportedMids: Set<Int>,
    val supportedMidsByResponder: Map<String, Set<Int>>,
    val supportComplete: Boolean,
    val pages: List<ObdCanMode06Page>,
    val reads: List<ObdCanMode06Read>,
    val summary: String?,
    val campaignDeadlineExpired: Boolean = false
) {
    val complete: Boolean get() = !campaignDeadlineExpired && supportComplete && reads.all { it.complete }
    val unqueriedMids: Set<Int> get() = reads.filterNot { it.queried }.map { it.mid }.toSet()
}

data class ObdScanReport(
    val supportedPids: Set<Int>,
    val liveData: List<ObdValue>,
    val confirmedDtcs: List<ObdDtc>,
    val pendingDtcs: List<ObdDtc>,
    val permanentDtcs: List<ObdDtc>,
    val vin: String?,
    val calibrationIds: List<String>,
    val calibrationVerificationNumbers: List<String>,
    val ecuNames: List<String>,
    val readiness: String?,
    val freezeFrame: Map<Int, List<Int>>,
    val monitorTestRaw: String?,
    val adapterInfo: Map<String, String>,
    val respondingEcuAddresses: List<String>,
    val rawLog: List<String>,
    val freezeFrameDtc: ObdDtc? = null,
    val physicalCanResponder: String? = null,
    val unavailableDtcModes: Set<Int> = emptySet(),
    val supportedPidsByResponder: Map<String, Set<Int>> = emptyMap(),
    val firstUnresolvedPid: Int? = null,
    val pidAttributionIncomplete: Boolean = false,
    val mode01Reads: List<ObdMode01Read> = emptyList(),
    val freezeFrameSupportedPids: Set<Int> = emptySet(),
    val freezeFrameReads: List<ObdFreezeFrameRead> = emptyList(),
    val freezeFrameSupportComplete: Boolean? = null,
    val freezeFrameResponder: String? = null,
    val vehicleInfoSupportedTypes: Set<Int> = emptySet(),
    val vehicleInfoSupportComplete: Boolean? = null,
    val vehicleInfoReads: List<ObdVehicleInfoRead> = emptyList(),
    val mode05: ObdMode05Report? = null,
    val mode08: ObdMode08Inventory? = null,
    val negotiatedElmProtocol: Int? = null,
    val anonymousLegacyVinCandidate: String? = null,
    // Distinguish verified empty results from absent evidence.
    val pidInventoryComplete: Boolean? = null,
    val verifiedDtcModes: Set<Int> = emptySet(),
    val nativeUsbEvidence: String? = null,
    val mode09IdentityEvidence: Map<Int, ObdMode09IdentityEvidence> = emptyMap(),
    val freezeFrameTriggerEvidence:ObdFreezeTriggerEvidence?=null,
    val freezeFrameSupportReads:List<ObdFreezeFrameRead> = emptyList(),
    val dtcModeReads: List<ObdDtcModeRead> = emptyList(),
    val vehicleInfoSupportedTypesByResponder: Map<String, Set<Int>> = emptyMap(),
    val canMode06: ObdCanMode06Report? = null,
    val legacyMode06: ObdLegacyMode06Report? = null
) {
    /** Missing and explicitly unavailable modes must both remain unknown. */
    val unverifiedDtcModes: Set<Int> get() = setOf(3, 7, 10).filterTo(linkedSetOf()) {
        it !in verifiedDtcModes || it in unavailableDtcModes
    }

    /** Per-ECU SAE J1979 Mode 01 operating context, available to GUI and exports.
     * Derived from the original scan, never by joining anonymous ECU responses. */
    val operatingContextsByResponder: Map<String, ObdJ1979OperatingContext.Projection>
        get() = ObdJ1979OperatingContext.projectByResponder(
            mode01Reads,supportedPidsByResponder,physicalCanResponder
        )

    /** Descriptive Mode 08 DPF evidence, never authority to start a regeneration. */
    val dpfAssessmentByResponder: Map<String,ObdMode08Definition.DpfAssessment>
        get() = ObdMode08Definition.projectDpfByResponder(mode08,mode01Reads,
            supportedPidsByResponder,physicalCanResponder,
            if(physicalCanResponder!=null && pidInventoryComplete==true) supportedPids else emptySet())

    /** TID 03 inventory and correlated NOx/particulate evidence only. */
    val inducementAssessmentByResponder:Map<String,ObdMode08Definition.InducementAssessment>
        get() = ObdMode08Definition.projectInducementByResponder(mode08,mode01Reads,
            supportedPidsByResponder,physicalCanResponder,
            if(physicalCanResponder!=null && pidInventoryComplete==true) supportedPids else emptySet())

    /** Decode selected Mode 02 frame-00 fuel trims without trusting another ECU's
     * layout or interpreting an anonymous functional response as a physical ECU.
     * The Mode 02 PID bitmap is independent of the Mode 01 support inventory.
     * This is a read-only projection of previously captured, correlated bytes.
     */
    val freezeFrameFuelTrims: List<ObdJ1979OperatingContext.Trim> get() {
        val source=freezeFrameResponder ?: return emptyList()
        val support=supportedPidsByResponder[source].orEmpty()
        val layout=if(0x1D in support) {
            mode01Reads.filter { it.pid==0x1D }.flatMap { read ->
                val parsed=CamaroUdsProtocol.parsePidObservations(read.rawResponse,"1D")
                val addressed=parsed.any { it.responder!=null }
                parsed.filter {
                    (it.responder==source ||
                        (it.responder==null && !addressed && physicalCanResponder==source)) &&
                        it.bytes.size==1 &&
                        read.observations.count { row ->
                            row.responder==source && row.eligibleForDecode &&
                                row.bytes==it.bytes
                        }==1
                }
            }.singleOrNull()?.bytes?.singleOrNull()
        } else null
        return freezeFrameReads.mapNotNull { read ->
            if(!ObdJ1979OperatingContext.isTrim(read.pid) ||
                read.pid !in freezeFrameSupportedPids)return@mapNotNull null
            val data=read.verifiedBytes ?: return@mapNotNull null
            val frames=CamaroUdsProtocol.parseFreezeFrameObservations(read.rawResponse,read.pid)
            val correlated=frames.singleOrNull()?.let {
                it.bytes==data && (it.responder==source ||
                    (it.responder==null && physicalCanResponder==source))
            }==true
            if(!correlated)return@mapNotNull null
            ObdJ1979OperatingContext.decodeTrim(listOf(2,read.pid,0),data,layout)
        }
    }
}

/**
 * Read-only SAE J1979 scanner.
 *
 * It only sends standardized OBD-II read services and adapter setup commands.
 * It does not invoke UDS programming, security access, actuator control or ECU writes.
 */
class ObdElmFormattingException : IllegalStateException("ELM response formatting could not be restored.")

class Obd2FeatureEngine(
    private val channel: ObdCommandChannel,
    private val physicalElmHeaders: Boolean = false
) {

    private val log = mutableListOf<String>()
    private val identityEvidence = linkedMapOf<Int, ObdMode09IdentityEvidence>()
    fun mode09IdentityEvidenceSnapshot(): Map<Int, ObdMode09IdentityEvidence> = identityEvidence.toMap()
    private var freezeFrameSourcePinned = false
    private var freezeFrameSource: String? = null
    private var freezeFrameSupportComplete: Boolean? = null
    private var freezeFrameTriggerEvidence:ObdFreezeTriggerEvidence?=null
    private val freezeFrameSupportReads=mutableListOf<ObdFreezeFrameRead>()
    private val verifiedFreezeFramePids=linkedSetOf<Int>()

    // Keep the historical unaddressed display/replay parser unchanged. The
    // live physical Mode 02 path must derive its observations from the same
    // reassembled application PDUs as its envelope validation.
    private fun freezeAddressedGroups(response: String, pid: Int, physicalResponder: String?):
        Map<String, List<ObdNumberedIdentityFrames.AddressedRecord>?>? {
        if (physicalResponder == null && !physicalElmHeaders) return null
        val command = "02%02X00".format(Locale.ROOT, pid)
        val clean = response.lineSequence().filterNot {
            it.trim().removeSuffix(">").filterNot(Char::isWhitespace).equals(command, ignoreCase = true)
        }.joinToString("\n")
        if (!ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)) return null
        return ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true)
    }

    private fun freezeObservations(response: String, pid: Int, physicalResponder: String?):
        List<CamaroUdsProtocol.PidObservation> {
        val groups = freezeAddressedGroups(response, pid, physicalResponder)
        if (groups == null) return CamaroUdsProtocol.parseFreezeFrameObservations(response, pid)
        return groups.flatMap { (source, rows) ->
            rows.orEmpty().mapNotNull { row ->
                val bytes = row.bytes
                if (bytes.size <= 3 || bytes[0] != 0x42 || bytes[1] != pid || bytes[2] != 0)
                    return@mapNotNull null
                val width = bytes.size - 3
                if (pid in setOf(0x02, 0x03)) {
                    if (width != 2) return@mapNotNull null
                } else if (!SafeObdRequestPolicy.validMode01DataWidth(pid, width)) return@mapNotNull null
                CamaroUdsProtocol.PidObservation(source, bytes.drop(3))
            }
        }
    }

    /** Validate the physical response before the tolerant PID decoder discards
     * unrelated records. A selected transport may return an assembled PDU.
     * A functional ELM channel with headers enabled must prove attribution. */
    private fun freezeFrameEnvelopeValid(response: String, pid: Int,
        physicalResponder: String?): Boolean {
        val bitmap = pid % 0x20 == 0
        if (physicalResponder == null && !physicalElmHeaders && !bitmap) return true
        val command = "02%02X00".format(Locale.ROOT, pid)
        val clean = response.lineSequence().filterNot {
            it.trim().removeSuffix(">").filterNot(Char::isWhitespace)
                .equals(command, ignoreCase = true)
        }.joinToString("\n")
        fun valid(bytes: List<Int>): Boolean {
            // Records are already application PDUs. Do not let the tolerant
            // ELM parser interpret an extra PCI/length byte a second time.
            if (bytes.size <= 3 || bytes[0] != 0x42 || bytes[1] != pid || bytes[2] != 0)
                return false
            val dataSize = bytes.size - 3
            return if (pid == 0x02 || pid == 0x03) dataSize == 2
                else SafeObdRequestPolicy.validMode01DataWidth(pid, dataSize)
        }
        if (ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)) {
            val groups = ObdNumberedIdentityFrames.parsePhysicalByResponder(clean,
                strictConsole = physicalResponder != null || physicalElmHeaders) ?: return false
            if (physicalResponder != null) {
                if (groups.keys != setOf(physicalResponder)) return false
                val rows = groups[physicalResponder] ?: return false
                return rows.isNotEmpty() && (!bitmap || rows.size == 1) && rows.all { valid(it.bytes) }
            }
            // After pinning a freeze frame, every record from that source must
            // match the requested PID/frame. Other ECUs cannot replace it.
            if (freezeFrameSourcePinned) {
                val rows = groups[freezeFrameSource] ?: return false
                return rows.isNotEmpty() && (!bitmap || rows.size == 1) && rows.all { valid(it.bytes) }
            }
            // Initial trigger: allow an independent ECU to answer negatively,
            // but reject malformed or mixed positive/negative groups.
            return groups.values.all { rows ->
                !rows.isNullOrEmpty() && (rows.all { valid(it.bytes) } ||
                    rows.all { it.bytes.size == 3 && it.bytes[0] == 0x7F && it.bytes[1] == 0x02 })
            }
        }
        if (physicalResponder == null && physicalElmHeaders) return false
        val records = ObdNumberedIdentityFrames.parseAll(clean) ?: return false
        return records.isNotEmpty() && (!bitmap || records.size == 1) && records.all(::valid)
    }

    /** An entire freeze-frame record belongs to one responding ECU.
     * Do not switch to another responder when a later PID is unavailable. */
    private fun freezeFrameValue(response: String, pid: Int, nonzeroDtc: Boolean = false,
        physicalResponder: String? = null): List<Int>? {
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response) ||
            !freezeFrameEnvelopeValid(response, pid, physicalResponder)) return null
        val observations = freezeObservations(response, pid, physicalResponder)
        // A physical channel already identifies its ECU. Explicit foreign headers
        // contradict that context; anonymous PDUs are attributed only to that channel.
        if (physicalResponder != null && observations.any {
                it.responder != null && it.responder != physicalResponder
            }) return null
        val grouped = observations.groupBy { it.responder ?: physicalResponder }
        val scoped=if(grouped.keys.any { it!=null })grouped.filterKeys { it!=null }else grouped
        val valid = scoped.mapNotNull { (source, rows) ->
            if (pid % 0x20 == 0 && rows.size != 1) return@mapNotNull null
            val unique = rows.map { it.bytes }.distinct().singleOrNull() ?: return@mapNotNull null
            if (nonzeroDtc && unique.all { it == 0 }) return@mapNotNull null
            source to unique
        }.toMap()
        if (freezeFrameSourcePinned) return valid[freezeFrameSource]
        val physical = valid.keys.filterNotNull().sorted()
        val selected = physical.firstOrNull { it == "7E8" || it == "18DAF110" }
            ?: physical.firstOrNull()
        if (selected == null && !valid.containsKey(null)) return null
        freezeFrameSource = selected
        freezeFrameSourcePinned = true
        return valid[selected]
    }

    /** Actual command/response evidence; callers decide whether to export it. */
    fun rawExchangeLog(): List<String> = log.toList()

    private suspend fun ask(command: String, timeoutMs: Long = 1800L): String {
        val response = try {
            channel.command(command, timeoutMs).trim()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Retain the failed exchange in the diagnostic journal, without
            // disclosing exception messages that may contain transport details.
            log += "> $command -> [EXCHANGE_FAILED:${error.javaClass.simpleName}]"
            throw error
        }
        log += "> $command -> $response"
        return response
    }

    private fun isExplicitNoData(command: String, response: String): Boolean =
        response.lineSequence().map { it.trim().removeSuffix(">").trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && it != command && it != "SEARCHING..." }
            .toList() == listOf("NO DATA")

    private suspend fun formattingCommand(command: String) {
        val lines = ask(command).lineSequence().map { it.trim().removeSuffix(">").trim() }
            .filter { it.isNotEmpty() }.toList()
        if (lines.lastOrNull()?.equals("OK", ignoreCase = true) != true ||
            lines.any { it.uppercase(Locale.ROOT) in setOf("?", "ERROR", "NO DATA", "UNABLE TO CONNECT") }) {
            throw ObdElmFormattingException()
        }
    }

    private suspend fun restorePhysicalHeaders() = withContext(NonCancellable) {
        var failed = false
        for (command in listOf("ATH1", "ATS0")) {
            if (runCatching { formattingCommand(command) }.isFailure) failed = true
        }
        if (failed) throw ObdElmFormattingException()
    }

    /** The ELM itself assembles multi-frame Mode 09/DTC replies in headerless
     * automatic formatting. Restore the normal header-bearing PID channel
     * before releasing the transport's exclusive command session. */
    private suspend fun <T> withHeaderlessRecords(block: suspend () -> T): T {
        if (!physicalElmHeaders) return block()
        return try {
            formattingCommand("ATH0")
            formattingCommand("ATS0")
            block()
        } finally {
            restorePhysicalHeaders()
        }
    }

    /** One operator-selected read. Keep the original response, including
     * line boundaries. Let ELM assemble Mode 09 and DTC records, then
     * restore its header-bearing telemetry format before releasing the lock. */
    suspend fun readConsoleRequest(request: SafeObdRequest): String {
        require(SafeObdRequestPolicy.parse(request.elmCommand) == request)
        return if (request.service == 0x01) ask(request.elmCommand, 4_000L)
        else withHeaderlessRecords { ask(request.elmCommand, 4_000L) }
    }

    suspend fun initialize(): Map<String, String> {
        val result = linkedMapOf<String, String>()
        listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP6").forEach {
            result[it] = ask(it, 2500L)
        }
        result.putAll(inspectAdapter())
        return result
    }

    /** Read adapter metadata without resetting its negotiated vehicle protocol. */
    private suspend fun inspectAdapter(): Map<String, String> = linkedMapOf(
        "IDENTIFICATION" to ask("ATI"),
        "DESCRIPTION" to ask("AT@1"),
        "PROTOCOL" to ask("ATDP"),
        "VOLTAGE" to ask("ATRV")
    )

    /**
     * Detects 11-bit CAN response identifiers returned to the standard OBD
     * functional request 0100. These are observed response IDs only; they are
     * deliberately not mapped to GM module names without a verified vehicle profile.
     */
    suspend fun discoverFunctionalObdResponders(): List<String> {
        return try {
            if (physicalElmHeaders) {
                formattingCommand("ATS1")
                formattingCommand("ATH1")
            } else {
                ask("ATS1")
                ask("ATH1")
            }
            val response = ask("0100", 2500L)
            if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response)) return emptyList()
            // The functional discovery must not promote a source from one
            // good line when another line from that source contradicts it.
            // Ignore request IDs and anonymous lines, never infer addresses.
            val header = Regex("^(7E[8-F]|18DAF1[0-9A-F]{2})(?=\\s|[0-9A-F]{4,}|$)")
            val groups = response.lineSequence().map(ObdNumberedIdentityFrames::normalizePhysicalHeader).flatMap { line ->
                line.split(Regex("(?i)\\s+(?=(?:7E[0-9A-F]|7DF|18DAF1[0-9A-F]{2})(?:\\s|[0-9A-F]{4,}|$))")).asSequence()
            }.mapNotNull { raw ->
                val line = raw.trim().removeSuffix(">").trim().uppercase(Locale.ROOT)
                val id = header.find(line)?.groupValues?.get(1) ?: return@mapNotNull null
                id to line
            }.groupBy({ it.first }, { it.second })
            groups.mapNotNull { (id, lines) ->
                val envelope = mode01Envelope(lines.joinToString("\n"), 0, id)
                val observation = envelope.observations.singleOrNull()
                id.takeIf { !envelope.incomplete && observation != null &&
                    observation.responder == id && observation.bytes.size == 4 }
            }.sorted()
        } finally {
            // Restore normal ELM output framing regardless of the scan result.
            if (physicalElmHeaders) restorePhysicalHeaders()
            else {
                runCatching { ask("ATH0") }
                runCatching { ask("ATS0") }
            }
        }
    }

    /** Strict application records for a physical or addressed Mode 01 read.
     * Keep malformed responders separate instead of allowing the tolerant
     * display parser to discard a contradictory frame before validation. */
    private data class Mode01Envelope(
        val observations: List<CamaroUdsProtocol.PidObservation>,
        val incomplete: Boolean
    )

    private fun mode01Envelope(raw: String, pid: Int, physicalResponder: String?,
        primaryOnly: Boolean = false): Mode01Envelope {
        val command = "01%02X".format(Locale.ROOT, pid)
        val clean = raw.lineSequence().filterNot {
            it.trim().removeSuffix(">").filterNot(Char::isWhitespace).equals(command, ignoreCase = true)
        }.joinToString("\n")
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw)) return Mode01Envelope(emptyList(), true)
        fun valid(pdu: List<Int>): Boolean =
            pdu.size > 2 && pdu[0] == 0x41 && pdu[1] == pid &&
                SafeObdRequestPolicy.acceptsMode01DataWidth(pid, pdu.size - 2)
        if (ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)) {
            // The live scan must accept the same complete addressed PDU
            // formats and enforce the same short-frame padding as the console.
            // Keep historical identity parsing unchanged.
            val groups = ObdNumberedIdentityFrames.parsePhysicalByResponder(clean,strictConsole=true)
                ?: return Mode01Envelope(emptyList(), true)
            if (physicalResponder != null && groups.keys != setOf(physicalResponder))
                return Mode01Envelope(emptyList(), true)
            val scoped = if (primaryOnly) groups.filterKeys { it in setOf("7E8","18DAF110") } else groups
            val admitted = scoped.mapNotNull { (source, rows) ->
                val pdus = rows?.map { it.bytes } ?: return@mapNotNull null
                if (pdus.isEmpty() || pdus.any { !valid(it) }) return@mapNotNull null
                source to pdus
            }.toMap()
            return Mode01Envelope(admitted.flatMap { (source, pdus) ->
                pdus.map { CamaroUdsProtocol.PidObservation(source, it.drop(2)) }
            }, admitted.isEmpty() || admitted.size != scoped.size)
        }
        if (physicalResponder != null) {
            val records = ObdNumberedIdentityFrames.parseAll(clean)
                ?: return Mode01Envelope(emptyList(), true)
            if (records.isEmpty() || records.any { !valid(it) })
                return Mode01Envelope(emptyList(), true)
            return Mode01Envelope(records.map {
                CamaroUdsProtocol.PidObservation(physicalResponder, it.drop(2))
            }, false)
        }
        val observations = CamaroUdsProtocol.parsePidObservations(raw, "%02X".format(Locale.ROOT,pid), primaryOnly)
        return Mode01Envelope(observations, observations.isEmpty())
    }

    /** Reads Mode 01 supported-PID bitmaps (PID 00, 20, ... E0). */
    data class PidDiscovery(val supported: Set<Int>, val firstUnresolvedPid: Int?,
        val byResponder: Map<String, Set<Int>> = emptyMap(),
        val attributionIncomplete: Boolean = false)

    suspend fun discoverSupportedPids(requireCurrent: () -> Unit = {}): Set<Int> =
        discoverPidAvailability(requireCurrent = requireCurrent).supported

    suspend fun discoverPidAvailability(primaryPowertrainResponderOnly: Boolean = false,
        requireCurrent: () -> Unit = {}): PidDiscovery =
        discoverPidAvailabilityScoped(primaryPowertrainResponderOnly, null, requireCurrent,
            retryContinuationNoData = physicalElmHeaders)

    /** Fuel and companion context only need pages 00, 20 and 40. */
    suspend fun discoverFuelPidAvailability(requireCurrent:()->Unit={}):PidDiscovery =
        discoverPidAvailabilityScoped(primaryPowertrainResponderOnly=true,
            requireCurrent=requireCurrent,retryContinuationNoData=physicalElmHeaders,lastPage=0x40)

    private suspend fun discoverPidAvailabilityScoped(primaryPowertrainResponderOnly: Boolean = false,
        physicalResponder: String? = null, requireCurrent: () -> Unit = {},
        retryContinuationNoData: Boolean = false,lastPage:Int=0xE0): PidDiscovery {
        require(lastPage in 0..0xE0 && lastPage%32==0)
        val supported = linkedSetOf<Int>()
        val byResponder = linkedMapOf<String, MutableSet<Int>>()
        var attributionIncomplete = false
        fun result(unresolved: Int?) = PidDiscovery(supported.toSet(), unresolved,
            byResponder.mapValues { it.value.toSet() }, attributionIncomplete)
        var expectedResponders: Set<String?>? = null
        var firstUnresolved: Int? = null
        var basePid = 0x00
        var continuationRetries = 4
        repeat(8) {
            requireCurrent()
            val pidHex = "%02X".format(Locale.US, basePid)
            val command = "01$pidHex"
            var response = ask(command)
            requireCurrent()
            // The previous verified bitmap advertised this page. A single
            // explicit NO DATA can be transient (observed on physical ELM).
            // Preserve both exchanges in the raw log; never retry a refusal.
            if (retryContinuationNoData && physicalElmHeaders && physicalResponder == null &&
                expectedResponders?.let { it.isNotEmpty() && null !in it } == true &&
                continuationRetries > 0 && isExplicitNoData(command, response)) {
                continuationRetries--
                response = ask(command, 1800L)
                requireCurrent()
            }
            val envelope = mode01Envelope(response, basePid, physicalResponder, primaryPowertrainResponderOnly)
            val observations = envelope.observations
            if (envelope.incomplete) {
                attributionIncomplete = true
                if (firstUnresolved == null) firstUnresolved = basePid + 1
            }
            val grouped = observations.groupBy { it.responder ?: physicalResponder }
            val candidates = if (grouped.keys.any { it != null }) grouped.filterKeys { it != null } else grouped
            val valid = candidates.mapNotNull { (address, rows) ->
                val validRows = rows.filter {
                    it.bytes.size == 4 && (basePid != 0xE0 || it.bytes.last() and 1 == 0)
                }
                // A selected/addressed ECU must supply exactly one bitmap.
                // Do not discard invalid rows or deduplicate identical replies
                // before establishing the source's inventory.
                if (address != null && (rows.size != 1 || validRows.size != 1))
                    return@mapNotNull null
                if (validRows.size != rows.size) {
                    attributionIncomplete = true
                    if (firstUnresolved == null) firstUnresolved = basePid + 1
                }
                val distinct = validRows.map { it.bytes }.distinct()
                if (address == null && distinct.size > 1 && !primaryPowertrainResponderOnly) {
                    // Without headers, multiple functional replies cannot be
                    // tied to ECUs. Their OR is only a union of advertised PIDs,
                    // never the support bitmap of a single ECU.
                    attributionIncomplete = true
                    address to List(4) { index -> distinct.fold(0) { mask, bytes -> mask or bytes[index] } }
                } else distinct.singleOrNull()?.let { address to it }
            }.toMap()
            if (candidates.keys.any { it == null } || valid.size != candidates.size)
                attributionIncomplete = true
            val expected = expectedResponders
            val accepted = if (expected == null) valid else valid.filterKeys { it in expected }
            if (expected != null && valid.keys.any { it !in expected }) attributionIncomplete = true
            if (accepted.isEmpty() || (expected != null && !accepted.keys.containsAll(expected)) ||
                (expected == null && accepted.size != candidates.size) ||
                (expected != null && valid.keys.any { it !in expected })) {
                if (firstUnresolved == null) firstUnresolved = basePid + 1
            }
            if (accepted.isEmpty()) return result(firstUnresolved)
            val next = linkedSetOf<String?>()
            for ((address, bytes) in accepted) {
                if (address != null) byResponder.getOrPut(address) { linkedSetOf() }
                for (bit in 0 until 31) {
                    val mask = 1 shl (7 - (bit % 8))
                    if ((bytes[bit / 8] and mask) != 0) {
                        val pid = basePid + bit + 1
                        supported += pid
                        if (address != null) byResponder.getOrPut(address) { linkedSetOf() } += pid
                    }
                }
                if ((bytes[3] and 0x01) != 0) next += address
            }
            if (next.isEmpty()) return result(firstUnresolved)
            if(basePid==lastPage)return result(firstUnresolved ?: (basePid+0x21))
            expectedResponders = next
            basePid += 0x20
        }
        // E0 continuation cannot lead to another one-byte bitmap PID.
        return result(firstUnresolved ?: 0xE1)
    }

    /**
     * Reads one Mode 01 PID only when the ECU has advertised it in its support bitmap.
     * Returns the raw ELM response so vehicle-specific presentation code can retain
     * the original response alongside any decoded value.
     */
    suspend fun readMode01PidIfSupported(pid: Int, supportedPids: Set<Int>): String? {
        require(pid in 0x01..0xFF) { "Mode 01 PID must be a single byte." }
        if (pid !in supportedPids) return null
        return ask("01%02X".format(Locale.US, pid), 1800L)
    }

    suspend fun readLiveData(supportedPids: Set<Int>,
        byResponder: Map<String, Set<Int>> = emptyMap()): List<ObdValue> =
        collectMode01Reads(supportedPids, byResponder).first

    /** Read every advertised data PID, including those without a local
     * definition. Bitmap page markers are discovery commands, not sensor data.
     * Keep conflicting and anonymous replies as raw evidence, never measurements. */
    private suspend fun collectMode01Reads(
        supportedPids: Set<Int>,
        byResponder: Map<String, Set<Int>>,
        physicalCanResponder: String? = null,
        inventoryVerified: Boolean = false,
        retryNoData: Boolean = false
    ): Pair<List<ObdValue>, List<ObdMode01Read>> {
        val values = mutableListOf<ObdValue>()
        val reads = mutableListOf<ObdMode01Read>()
        val configByAddress = mutableMapOf<String,MutableMap<Int,MutableList<List<Int>?>>>()
        val layoutByAddress=mutableMapOf<String,Int>()
        val readinessByAddress=mutableMapOf<String,List<Int>>()
        // Read equipment configuration before dependent values. Never query
        // an unadvertised identifier and never share scales between ECUs.
        val ordered = supportedPids.filter { it in 1..255 && it % 32 != 0 }
            .sortedWith(compareBy<Int>({ if(ObdJ1979ScalingContext.isConfiguration(it)||it in setOf(1,0x1D))0 else 1 },{it}))
        // Bound additional traffic even if the adapter loses every response.
        // Never repeat negative responses, conflicting PDUs or bus errors.
        var retriesRemaining = 6
        for (pid in ordered) {
            currentCoroutineContext().ensureActive()
            val command = "01%02X".format(Locale.US, pid)
            var response = ask(command, 1200L)
            val attempts = mutableListOf(response)
            val noData = isExplicitNoData(command,response)
            if (retryNoData && physicalElmHeaders && physicalCanResponder == null &&
                inventoryVerified && byResponder.values.any { pid in it } && noData && retriesRemaining > 0) {
                currentCoroutineContext().ensureActive()
                retriesRemaining--
                response = ask(command, 1800L)
                attempts += response
            }
            val envelope = mode01Envelope(response, pid, physicalCanResponder)
            val observations = envelope.observations
            val groups = observations.groupBy { it.responder }
            val adapterFailed = SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response)
            // Independently valid functional sources remain usable. A
            // malformed physical envelope supplies no eligible observations.
            if (envelope.incomplete) log += "Mode 01 %02X: incomplete response envelope".format(Locale.ROOT,pid)
            val hasAddress = groups.keys.any { it != null }
            val evidence = mutableListOf<ObdMode01Observation>()
            for ((responder, rows) in groups) {
                val dataRows = rows.map { it.bytes }.distinct()
                val address = responder ?: physicalCanResponder
                // Ambiguous repeated context responses cannot authorize a
                // second bank or a drive-cycle support baseline. For ordinary
                // scalar/categorical telemetry, identical duplicate records
                // remain eligible as before (a distinct value remains required).
                val contextual = pid in setOf(0x01,0x1D,0x41) ||
                    ObdJ1979OperatingContext.isTrim(pid) ||
                    ObdJ1979ScalingContext.isConfiguration(pid)
                val eligibleSource = !adapterFailed && (!contextual || rows.size == 1) && dataRows.size == 1 &&
                    !(hasAddress && responder == null) &&
                    !(responder == null && byResponder.isNotEmpty() && physicalCanResponder == null) &&
                    !(responder != null && byResponder.isNotEmpty() && pid !in byResponder[responder].orEmpty()) &&
                    !(physicalCanResponder != null && responder != null && responder != physicalCanResponder)
                for (data in dataRows) {
                    // Preserve the original bytes and source, but never mark
                    // a malformed known record eligible for decoding.
                    val eligible=eligibleSource && SafeObdRequestPolicy.acceptsMode01Data(pid,data)
                    if (ObdJ1979ScalingContext.isConfiguration(pid) && address != null) {
                        val cfg = configByAddress.getOrPut(address){mutableMapOf()}
                        cfg.getOrPut(pid){mutableListOf()}.add(
                            if(eligible && ObdJ1979ScalingContext.validConfiguration(pid,data))listOf(0x41,pid)+data else null)
                    }
                    if(eligible&&address!=null){
                        // PID 1D is layout evidence only when advertised by
                        // this ECU; a union bitmap cannot authorize upper banks.
                        val layoutAdvertised = when {
                            byResponder.isNotEmpty() -> pid in byResponder[address].orEmpty()
                            physicalCanResponder == address && inventoryVerified ->
                                pid in supportedPids
                            else -> false
                        }
                        if(pid==0x1D&&data.size==1&&layoutAdvertised)
                            layoutByAddress[address]=data[0]
                        if(pid==1&&data.size==4)readinessByAddress[address]=data.toList()
                    }
                    val decoded = if (!eligible || ObdJ1979ScalingContext.isConfiguration(pid))emptyList()
                        else if(ObdJ1979OperatingContext.isTrim(pid)){
                            ObdJ1979OperatingContext.decodeTrim(listOf(1,pid),data,address?.let(layoutByAddress::get))?.signals.orEmpty().mapNotNull { signal ->
                                signal.number?.let { ObdValue(pid,signal.name,it.toString(),signal.unit,data,address) }
                            }
                        } else if(pid==0x41){
                            ObdJ1979OperatingContext.decodeCycle(data,address?.let(readinessByAddress::get))?.monitors.orEmpty()
                                .filter { it.supported==true }.map { monitor ->
                                    val state=when(monitor.enabled){
                                        true -> if(monitor.complete==true)"COMPLETE" else "INCOMPLETE"
                                        false -> "NOT_ENABLED"
                                        null -> "UNVERIFIED"
                                    }
                                    ObdValue(pid,monitor.name,state,"",data,address)
                                }
                        }
                        else if (ObdJ1979ScalingContext.dependency(pid)!=null && address!=null) {
                            val supported = byResponder[address] ?: if(physicalCanResponder==address)supportedPids else emptySet()
                            val verified = inventoryVerified && (byResponder.containsKey(address)||physicalCanResponder==address)
                            val context = ObdJ1979ScalingContext.fromSupport(supported,verified,configByAddress[address].orEmpty())
                            val record = context.decode(listOf(1,pid),listOf(0x41,pid)+data)
                            if(record==null)emptyList() else record.signals.map { signal ->
                                ObdValue(pid,signal.name,signal.number?.let {
                                    String.format(Locale.US,"%.6f",it).trimEnd('0').trimEnd('.')
                                } ?: data.joinToString(" ") { "%02X".format(Locale.US,it) },
                                    if(signal.number==null)"raw" else signal.unit,data,address)
                            }
                        } else decode(pid,data).map { it.copy(responder=address) }
                    values += decoded
                    // Preserve original wire multiplicity, even when identical
                    // positive replies are not eligible as ECU context.
                    evidence += ObdMode01Observation(address, data, eligible, decoded.size,
                        rows.count { it.bytes == data })
                }
            }
            reads += ObdMode01Read(pid, response, evidence, attempts.toList())
        }
        return values to reads
    }

    suspend fun readDtcs(): Triple<List<ObdDtc>, List<ObdDtc>, List<ObdDtc>> = Triple(
        decodeDtcResponse(ask("03"), 0x43, "confirmed"),
        decodeDtcResponse(ask("07"), 0x47, "pending"),
        decodeDtcResponse(ask("0A"), 0x4A, "permanent")
    )

    /**
     * Verifies that at least one physical Mode 03/07/0A read actually returned
     * a positive SAE J1979 response. Zero codes alone is not evidence of a
     * successful ECU request (ELM "NO DATA" also decodes to an empty list).
     */
    suspend fun readDtcsWithPositiveResponseProof():
        Pair<Triple<List<ObdDtc>, List<ObdDtc>, List<ObdDtc>>, Boolean> {
        val confirmed = ask("03")
        val pending = ask("07")
        val permanent = ask("0A")
        val proved = listOf(
            Triple(confirmed, 0x43, "confirmed"),
            Triple(pending, 0x47, "pending"),
            Triple(permanent, 0x4A, "permanent")
        ).any { (raw, service, status) ->
            decodeDtcResponseOrNull(raw, service, status) != null
        }
        return Triple(
            decodeDtcResponse(confirmed, 0x43, "confirmed"),
            decodeDtcResponse(pending, 0x47, "pending"),
            decodeDtcResponse(permanent, 0x4A, "permanent")
        ) to proved
    }

    /** Fail closed when either speed or RPM is unavailable or nonzero.
     * Called immediately before the separately consented Mode 04 operation
     * within the manager's exclusive command session. No mutation here. */
    suspend fun hasFreshStationaryEvidence(): Boolean = withHeaderlessRecords {
        ObdStationaryEvidence.provesZero(0x0D, ask("010D", 1800L)) &&
            ObdStationaryEvidence.provesZero(0x0C, ask("010C", 1800L))
    }

    /** Per-service observations distinguish a positive zero count from no response. */
    suspend fun readDtcModeEvidence(): Map<Int, List<ObdDtc>?> =
        withHeaderlessRecords { readDtcModes(false).first }

    /** Standalone functional campaign: the observed PID 00 sources define
     * the minimum expected coverage, not an OEM module inventory. */
    suspend fun readFunctionalDtcSnapshot(expectedResponders: Set<String>): PhysicalObdDtcSnapshot {
        val protocol = ObdLegacyOxygenTests.protocolNumber(ask("ATDPN"))
        val can = protocol != null && protocol in 6..9
        val (modes, reads) = if (can && physicalElmHeaders)
            readDtcModes(true,true,expectedResponders)
        else withHeaderlessRecords {
            if (protocol != null && protocol in 1..5) {
                val rows = mutableListOf<ObdDtcModeRead>()
                val modes = linkedMapOf<Int,List<ObdDtc>?>()
                for ((mode,status) in listOf(3 to "confirmed",7 to "pending",10 to "permanent")) {
                    val command = "%02X".format(Locale.ROOT,mode)
                    val raw = ask(command,2500L)
                    val codes = ObdLegacyRecords.dtcs(command,raw,status)
                    modes[mode] = codes
                    rows += ObdDtcModeRead(mode,raw,emptyMap(),emptySet(),codes!=null,codes)
                }
                modes to rows.toList()
            } else readDtcModes(false,can,expectedResponders)
        }
        // On an anonymous channel, a valid count cannot cover a known
        // physical source. Retain the codes but mark coverage incomplete.
        val scoped = reads.map { row ->
            if (expectedResponders.isNotEmpty() && row.recordsByResponder.isEmpty())
                row.copy(unresolvedResponders=row.unresolvedResponders+expectedResponders,complete=false)
            else row
        }
        return PhysicalObdDtcSnapshot(modes[3],modes[7],modes[10],scoped)
    }

    private suspend fun readDtcModes(requireAddressed: Boolean, negotiatedCan: Boolean = false,
        expectedResponders: Set<String> = emptySet()):
        Pair<Map<Int, List<ObdDtc>?>, List<ObdDtcModeRead>> {
        val reads = mutableListOf<ObdDtcModeRead>()
        suspend fun read(command: String, service: Int, status: String): List<ObdDtc>? {
            val raw = ask(command, 2500L)
            val addressed = ObdNumberedDtcRecords.hasPhysicalHeaders(raw)
            val mode = service - 0x40
            val groups = if (addressed && !SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw))
                ObdNumberedDtcRecords.parsePhysicalByResponder(raw, service) else null
            val valid = groups.orEmpty().mapNotNull { (source, pdu) ->
                if (pdu == null || !ObdNumberedDtcRecords.validPositive(pdu, service)) return@mapNotNull null
                val codes = decodeSingleDtcPayload(pdu.drop(1), status) ?: return@mapNotNull null
                source to codes
            }.toMap()
            val unresolved = (groups.orEmpty().keys + expectedResponders) - valid.keys
            // Some ELM clones return assembled anonymous PDUs despite ATH1.
            // Preserve strictly counted CAN codes without granting source coverage.
            val anonymousCan = if (!addressed && negotiatedCan &&
                !SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw)) {
                if (':' in raw) ObdNumberedDtcRecords.parse(raw)
                else {
                    val lines = raw.lineSequence().map {
                        it.trim().removeSuffix(">").trim().uppercase(Locale.ROOT)
                    }.filter { it.isNotEmpty() && it != command && it != "SEARCHING..." }.toList()
                    val rows = lines.map { line ->
                        line.filterNot(Char::isWhitespace)
                            .takeIf { it.matches(Regex("(?:[0-9A-F]{2}){2,512}")) }
                            ?.chunked(2)?.map { it.toInt(16) }
                    }
                    rows.filterNotNull().takeIf { rows.isNotEmpty() && it.size == rows.size }
                }
            } else null
            val result = when {
                negotiatedCan && !addressed -> anonymousCan?.takeIf { rows ->
                    rows.isNotEmpty() && rows.all { ObdNumberedDtcRecords.validPositive(it,service) }
                }?.flatMap { decodeSingleDtcPayload(it.drop(1),status).orEmpty() }
                    ?.distinctBy(ObdDtc::code)
                requireAddressed && !addressed -> null
                else -> decodeDtcResponseOrNull(raw, service, status)
            }
            val complete = result != null && if (addressed || requireAddressed) groups != null && unresolved.isEmpty()
                else if (negotiatedCan) anonymousCan != null
                else if (':' in raw) ObdNumberedDtcRecords.parse(raw)?.all {
                    ObdNumberedDtcRecords.validPositive(it, service)
                } == true else true
            reads += ObdDtcModeRead(mode, raw, valid, unresolved, complete,
                result.takeIf { !addressed && (complete || negotiatedCan) })
            return result
        }
        return linkedMapOf(
            3 to read("03", 0x43, "confirmed"),
            7 to read("07", 0x47, "pending"),
            10 to read("0A", 0x4A, "permanent")
        ) to reads.toList()
    }

    /** Reads the DTC that caused freeze-frame storage (Mode 02, PID 02, frame 00). */
    suspend fun readFreezeFrameDtc(physicalResponder: String? = null): ObdDtc? {
        freezeFrameSourcePinned = false
        freezeFrameSource = null
        freezeFrameSupportComplete = null
        freezeFrameTriggerEvidence=null
        freezeFrameSupportReads.clear()
        verifiedFreezeFramePids.clear()
        val response=ask("020200")
        val observations=freezeObservations(response,0x02,physicalResponder)
        val groups=observations.groupBy { it.responder ?: physicalResponder }
        val foreignResponder = physicalResponder != null && observations.any {
            it.responder != null && it.responder != physicalResponder
        }
        val addressed=groups.keys.any { it!=null }
        val scoped=if(addressed)groups.filterKeys { it!=null }else groups
        val conflicting=scoped.values.any { rows->rows.map { it.bytes }.distinct().size!=1 }
        val hasAdapterFailure=SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response)
        val invalidEnvelope = !freezeFrameEnvelopeValid(response, 0x02, physicalResponder)
        val data=if(hasAdapterFailure || foreignResponder || invalidEnvelope)null else
            freezeFrameValue(response,0x02,nonzeroDtc=true,physicalResponder=physicalResponder)
        val status=when {
            hasAdapterFailure || foreignResponder || invalidEnvelope->ObdFreezeTriggerStatus.UNVERIFIED
            conflicting->ObdFreezeTriggerStatus.CONFLICTING
            data!=null->ObdFreezeTriggerStatus.PRESENT
            scoped.isNotEmpty() &&
                (!physicalElmHeaders || physicalResponder != null ||
                    ObdNumberedIdentityFrames.parsePhysicalByResponder(response.lineSequence().filterNot {
                        it.trim().removeSuffix(">").filterNot(Char::isWhitespace).equals("020200", ignoreCase = true)
                    }.joinToString("\n"),strictConsole = true)?.keys == scoped.keys) &&
                scoped.values.all { rows -> rows.all { row -> row.bytes == listOf(0,0) } } ->
                ObdFreezeTriggerStatus.ABSENT
            else->ObdFreezeTriggerStatus.UNVERIFIED
        }
        freezeFrameTriggerEvidence=ObdFreezeTriggerEvidence(response,status,observations.toList(),
            freezeFrameSource.takeIf { status==ObdFreezeTriggerStatus.PRESENT })
        if(status!=ObdFreezeTriggerStatus.PRESENT){
            freezeFrameSourcePinned=false
            freezeFrameSource=null
            return null
        }
        val verified=requireNotNull(data)
        val raw = (verified[0] shl 8) or verified[1]
        if (raw == 0) return null
        val prefix = "PCBU"[(raw shr 14) and 0x03]
        val digit = (raw shr 12) and 0x03
        val code = "$prefix$digit%X%02X".format(
            Locale.US, (raw shr 8) and 0x0F, raw and 0xFF
        )
        return ObdDtc(code, "freeze-frame")
    }

    /** Discovers Mode 02 PIDs using the independent freeze-frame support bitmap (PID 00). */
    suspend fun discoverFreezeFrameSupportedPids(physicalResponder: String? = null): Set<Int> {
        val supported = linkedSetOf<Int>()
        var basePid = 0x00
        freezeFrameSupportComplete = false
        freezeFrameSupportReads.clear()
        verifiedFreezeFramePids.clear()
        repeat(8) {
            currentCoroutineContext().ensureActive()
            val response = ask("02%02X00".format(Locale.US, basePid))
            val bitmap = freezeFrameValue(response, basePid, physicalResponder=physicalResponder)
                ?.takeIf { it.size == 4 && (basePid != 0xE0 || it.last() and 1 == 0) }
            freezeFrameSupportReads+=ObdFreezeFrameRead(basePid,response,bitmap)
            if(bitmap==null)return supported
            for (bit in 0 until 32) {
                val mask = 1 shl (7 - (bit % 8))
                if ((bitmap[bit / 8] and mask) != 0 && bit != 31) {
                    supported += basePid + bit + 1
                    verifiedFreezeFramePids += basePid + bit + 1
                }
            }
            val hasNextPage = (bitmap[3] and 0x01) != 0
            if (!hasNextPage) {
                freezeFrameSupportComplete = true
                return supported
            }
            basePid += 0x20
        }
        return supported
    }

    /**
     * Reads freeze-frame values only for PIDs advertised by the Mode 02 support bitmap.
     * Each Mode 02 response contains the frame number before the actual PID data.
     */
    suspend fun readFreezeFrame(supportedPids: Set<Int>? = null): Map<Int, List<Int>> {
        // A caller's requested selection is not evidence of ECU support.
        // Establish the trigger first; this resets any previous inventory.
        if(freezeFrameTriggerEvidence?.status!=ObdFreezeTriggerStatus.PRESENT){
            if(readFreezeFrameDtc()==null)return emptyMap()
        }
        if(freezeFrameSupportReads.isEmpty())discoverFreezeFrameSupportedPids()
        val selected = supportedPids?.intersect(verifiedFreezeFramePids)
            ?: verifiedFreezeFramePids.toSet()
        return collectFreezeFrameReads(selected).first
    }

    private suspend fun collectFreezeFrameReads(supportedPids: Set<Int>, physicalResponder: String? = null):
        Pair<Map<Int, List<Int>>, List<ObdFreezeFrameRead>> {
        val result = linkedMapOf<Int, List<Int>>()
        val reads = mutableListOf<ObdFreezeFrameRead>()
        // PID 02 has already been read to identify the triggering DTC.
        for (pid in supportedPids.filter { it in 1..255 && it % 32 != 0 && it != 2 }.sorted()) {
            currentCoroutineContext().ensureActive()
            val response = ask("02%02X00".format(Locale.US, pid))
            val data = freezeFrameValue(response, pid, physicalResponder=physicalResponder)
            reads += ObdFreezeFrameRead(pid, response, data)
            if (data != null) result[pid] = data
        }
        return result to reads
    }

    private data class VinRead(val value: String? = null, val rejected: Boolean = false,
        val physical: Boolean = false)

    private fun classifyVinRead(response: String, requireCount: Boolean = false): VinRead {
        val raw = mode09WithoutEcho(response, 2)
        val physical = ObdNumberedIdentityFrames.hasPhysicalHeaders(raw)
        if (hasMode09NonRetryableResponse(raw, 2))
            return VinRead(rejected = true, physical = physical)
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw))
            return VinRead(physical = physical)
        val messages = (if (physical)
            ObdNumberedIdentityFrames.parseAddressedPhysical(raw, strictConsole = true)?.map { it.bytes }
        else ObdNumberedIdentityFrames.parseAll(raw))
            ?: return VinRead(physical = physical)
        // Never ignore an unexpected positive service, a negative response
        // from another responder, or a malformed VIN beside a valid VIN.
        val vins = mutableListOf<String>()
        for (message in messages) {
            if (message.size == 3 && message[0] == 0x7F && message[1] == 0x09)
                continue
            if (message.getOrNull(0) != 0x49 || message.getOrNull(1) != 0x02)
                return VinRead(rejected = true, physical = physical)
            val records = recordData(message.drop(2), 17, requireCount || physical || ':' in raw)
            val record = records?.singleOrNull()
                ?: return VinRead(rejected = true, physical = physical)
            val vin = record.map(Int::toChar).joinToString("")
            if (!vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
                return VinRead(rejected = true, physical = physical)
            vins += vin
        }
        // A negative reply alone is not identity. When mixed with a VIN it
        // leaves the overall multi-responder observation unresolved.
        if (vins.isEmpty()) return VinRead(physical = physical)
        if (vins.distinct().size != 1 || vins.size != messages.size)
            return VinRead(rejected = true, physical = physical)
        return VinRead(vins.first(), physical = physical)
    }

    /** Retry only a single incomplete physical responder. A complete
     * contradiction, NRC, adapter error or mixed-source partial response
     * remains unresolved; never join frames from separate exchanges. */
    private fun retryableIncompleteVinSource(raw: String, classified: VinRead): String? {
        if (!classified.physical || classified.rejected || classified.value != null ||
            SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw)) return null
        return ObdNumberedIdentityFrames.incompletePositiveSource(mode09WithoutEcho(raw, 2), 0x49, 2)
    }

    private suspend fun readVinRecord(timeoutMs: Long): VinRead {
        val raw = ask("0902", timeoutMs)
        val classified = classifyVinRead(raw)
        val previous = identityEvidence[2] ?: ObdMode09IdentityEvidence()
        if (classified.physical) {
            val groups = ObdNumberedIdentityFrames.parsePhysicalByResponder(mode09WithoutEcho(raw, 2), strictConsole = true)
            val addressed = groups.orEmpty().mapNotNull { (source, rows) ->
                if (rows.isNullOrEmpty() || SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw))
                    return@mapNotNull null
                val vin = classifyVinRead(groupsResponse(rows), requireCount = true).value ?: return@mapNotNull null
                source to listOf(vin)
            }.toMap()
            identityEvidence[2] = previous.copy(
                recordsByResponder = addressed,
                unresolvedResponders = groups.orEmpty().keys - addressed.keys,
                physicalResponse = raw,
                rawAttempts = previous.rawAttempts + raw,
                physicalAttributionIncomplete = classified.value == null ||
                    previous.headerlessValues.any { it != classified.value })
        } else {
            // A failed anonymous confirmation must not erase a complete
            // anonymous observation already captured in this same scan.
            // The failed exchange still remains in rawAttempts and cannot
            // confirm any physical ECU or change the verification result.
            val keepPrevious = classified.value == null && previous.headerlessValues.isNotEmpty()
            identityEvidence[2] = previous.copy(
                headerlessValues = if (keepPrevious) previous.headerlessValues else listOfNotNull(classified.value),
                headerlessResponse = if (keepPrevious) previous.headerlessResponse else raw,
                rawAttempts = previous.rawAttempts + raw,
                physicalAttributionIncomplete = physicalElmHeaders || classified.value == null)
        }
        return classified
    }

    private suspend fun readVinInternal(requirePhysicalConfirmation: Boolean): String? {
        identityEvidence.remove(2)
        val first = withHeaderlessRecords {
            val observation = readVinRecord(3500L)
            if (observation.value != null || observation.rejected || observation.physical ||
                !physicalElmHeaders) observation
            else readVinRecord(5000L)
        }
        if (first.rejected) return null
        if (!physicalElmHeaders) return first.value
        if (first.value != null && (!requirePhysicalConfirmation || first.physical))
            return first.value
        suspend fun recoverPhysicalPrefix(source: String): VinRead? {
            currentCoroutineContext().ensureActive()
            val incomplete = identityEvidence.getValue(2)
            val confirmed = readVinRecord(5000L)
            val retried = identityEvidence.getValue(2)
            if (!confirmed.physical || confirmed.rejected || confirmed.value == null ||
                source !in retried.recordsByResponder) {
                // A failed/foreign retry must not erase the original addressed
                // gap or promote the second source as verified evidence.
                identityEvidence[2] = incomplete.copy(
                    unresolvedResponders = incomplete.unresolvedResponders +
                        retried.unresolvedResponders + retried.recordsByResponder.keys,
                    rawAttempts = retried.rawAttempts,
                    physicalAttributionIncomplete = true)
                return null
            }
            return confirmed
        }
        // Some adapters ignore ATH0. An incomplete addressed first reply
        // already establishes a source, even in the nominally anonymous
        // phase. Do not retry it as anonymous or substitute another ECU.
        if (first.physical) {
            val source = identityEvidence[2]?.physicalResponse?.let {
                retryableIncompleteVinSource(it, first)
            } ?: return null
            return recoverPhysicalPrefix(source)?.value
        }
        // Header-bearing confirmation cannot be replaced by an anonymous
        // repeat. Both complete observations must agree when available.
        var confirmed = readVinRecord(5000L)
        val incompleteSource = identityEvidence[2]?.physicalResponse?.let {
            retryableIncompleteVinSource(it, confirmed)
        }
        if (incompleteSource != null) {
            confirmed = recoverPhysicalPrefix(incompleteSource) ?: return null
        }
        if (!confirmed.physical || confirmed.rejected || confirmed.value == null) return null
        if (first.value != null && first.value != confirmed.value) {
            log += "Mode 09 VIN: anonymous and physical observations disagree"
            return null
        }
        return confirmed.value
    }

    suspend fun readVin(): String? = readVinInternal(requirePhysicalConfirmation = false)

    /** Fresh verification never retries away a complete contradictory VIN.
     * With physical ELM headers available, corroborate an anonymous identity
     * before it is used for a vehicle-scoped operation. */
    suspend fun readVinForVerification(): String? {
        if (physicalElmHeaders) return readVinInternal(requirePhysicalConfirmation = true)
        identityEvidence.remove(2)
        return withHeaderlessRecords {
            ask("ATH0")
            ask("ATS0")
            val first = readVinRecord(3500L)
            if (first.rejected || first.value != null) first.value
            else readVinRecord(5000L).value
        }
    }

    /** A Mode 01 response is an odometer observation only for a responder
     * that advertised A6 and returned the same VIN on both sides of the read.
     * Raw functional replies are retained even when attribution is incomplete. */
    enum class OdometerEvidenceStatus {
        VERIFIED, NOT_ADVERTISED, INVENTORY_INCOMPLETE, VIN_UNVERIFIED,
        OTHER_RESPONDER, INCOMPLETE_RESPONSE, CONFLICTING_VALUES, NO_VALID_RESPONSE
    }

    data class StandardOdometerObservation(
        val a6: String?, val d3: String?, val verifiedVin: String?,
        val a6Km: Double?, val a6Responders: Set<String>,
        val supportedPids: Set<Int> = emptySet(),
        val inventoryComplete: Boolean = false,
        val rawPidAttempts: Map<Int, List<String>> = emptyMap(),
        val a6Status: OdometerEvidenceStatus = OdometerEvidenceStatus.NO_VALID_RESPONSE,
        val advertisedA6Responders: Set<String> = emptySet(),
        val firstUnresolvedPid: Int? = null
    ) {
        fun notAdvertised(pid: Int): Boolean = inventoryComplete && pid !in supportedPids
    }

    private data class MileageVin(val value: String?, val responders: Set<String>)

    private suspend fun readMileageVin(requireCurrent: () -> Unit): MileageVin {
        requireCurrent()
        var raw = ask("0902", 5000L)
        requireCurrent()
        var classified = classifyVinRead(raw)
        val incompleteSource = retryableIncompleteVinSource(raw, classified)
        if (incompleteSource != null ||
            (physicalElmHeaders && isExplicitNoData("0902", raw))) {
            // No source was established by explicit silence. A partial reply,
            // in contrast, must be recovered from its original responder.
            raw = ask("0902", 5000L)
            requireCurrent()
            classified = classifyVinRead(raw)
        }
        val vin = classified.value
        if (!classified.physical || classified.rejected || vin == null)
            return MileageVin(null, emptySet())
        val records = ObdNumberedIdentityFrames.parseAddressedPhysical(mode09WithoutEcho(raw,2), strictConsole = true).orEmpty()
        val responders = records.filter { row ->
            row.bytes.size == 20 && row.bytes.take(3) == listOf(0x49, 2, 1) &&
                row.bytes.drop(3).map(Int::toChar).joinToString("") == vin
        }.map { it.responder }.toSet()
        if (incompleteSource != null && incompleteSource !in responders)
            return MileageVin(null, emptySet())
        return MileageVin(vin.takeIf { responders.isNotEmpty() }, responders)
    }

    /** A fuel survey must tie the VIN and every measurement to the same
     * primary SAE powertrain responder, not merely the functional CAN bus. */
    data class PrimaryFuelIdentity(val vin: String, val responder: String)

    suspend fun readPrimaryFuelIdentity(requireCurrent: () -> Unit = {}): PrimaryFuelIdentity? {
        val observation = readMileageVin(requireCurrent)
        val vin = observation.value ?: return null
        val primary = observation.responders.intersect(setOf("7E8", "18DAF110")).singleOrNull()
            ?: return null
        return PrimaryFuelIdentity(vin, primary)
    }

    /** Strict live envelope validation, including a refusal or malformed row
     * from the same ECU. The tolerant historical PID parser is not enough. */
    fun verifiedFuelPidByte(raw: String, pid: Int, identity: PrimaryFuelIdentity): Int? {
        if (pid !in 0x51..0x52 && pid !in 0x06..0x09) return null
        if (identity.responder !in setOf("7E8", "18DAF110")) return null
        if (!physicalElmHeaders || !ObdNumberedIdentityFrames.hasPhysicalHeaders(raw)) return null
        val envelope = mode01Envelope(raw, pid, null, primaryOnly = true)
        if (envelope.incomplete || envelope.observations.any { it.responder != identity.responder }) return null
        return envelope.observations.map { it.bytes }.distinct().singleOrNull()?.singleOrNull()
    }

    /** Companion context uses exactly the same addressed live-envelope
     * boundary as the fuel data. No anonymous or foreign responder values. */
    fun verifiedFuelContextBytes(raw:String,pid:Int,identity:PrimaryFuelIdentity):List<Int>? {
        if (LfxFuelOperatingContext.width(pid)==null ||
            identity.responder !in setOf("7E8","18DAF110") ||
            !physicalElmHeaders || !ObdNumberedIdentityFrames.hasPhysicalHeaders(raw)) return null
        val envelope=mode01Envelope(raw,pid,identity.responder,primaryOnly=true)
        if(envelope.incomplete||envelope.observations.any{it.responder!=identity.responder})return null
        return envelope.observations.map{it.bytes}.distinct().singleOrNull()
            ?.takeIf{LfxFuelOperatingContext.valid(pid,it)}
    }

    suspend fun readStandardOdometerObservation(requireCurrent: () -> Unit = {}): StandardOdometerObservation {
        val before = readMileageVin(requireCurrent)
        val support = discoverPidAvailabilityScoped(requireCurrent = requireCurrent,
            retryContinuationNoData = physicalElmHeaders)
        requireCurrent()
        val rawPidAttempts = linkedMapOf<Int, List<String>>()
        suspend fun readOdometerPid(pid: Int): String? {
            requireCurrent()
            val first = readMode01PidIfSupported(pid, support.supported) ?: return null
            requireCurrent()
            rawPidAttempts[pid] = listOf(first)
            val command = "01%02X".format(Locale.US, pid)
            // A retry is permitted only for an explicitly advertised PID
            // and an actual NO DATA on a header-bearing ELM connection.
            // Raw exchanges remain independent; do not retry an NRC or bus error.
            if (physicalElmHeaders && support.byResponder.any { (source, pids) ->
                    source in before.responders && pid in pids
                } && isExplicitNoData(command, first)) {
                val retry = ask(command, 2500L)
                requireCurrent()
                rawPidAttempts[pid] = listOf(first, retry)
                return retry
            }
            return first
        }
        val a6 = readOdometerPid(0xA6)
        requireCurrent()
        val d3 = readOdometerPid(0xD3)
        requireCurrent()
        val after = readMileageVin(requireCurrent)
        check(before.value == null || after.value == null || before.value == after.value) {
            "Vehicle VIN changed during odometer read."
        }
        val common = before.responders.intersect(after.responders)
        val vin = before.value?.takeIf { it == after.value && common.isNotEmpty() }
        // Reuse strict addressed envelope admission. A valid-looking A6
        // cannot hide a contradictory NRC, another PID or malformed
        // transport frame from the same VIN-corroborated ECU.
        val envelope = a6?.let { mode01Envelope(it,0xA6,null) }
        val observations = envelope?.observations.orEmpty()
        val expected = common.filterTo(linkedSetOf()) {
            0xA6 in support.byResponder[it].orEmpty()
        }
        // Retain every raw reply, but a mixed adapter failure or a missing
        // corroborated source cannot certify a numerical odometer result.
        val eligible = if (vin == null || a6 == null || envelope?.incomplete != false ||
            SafeObdRequestPolicy.hasDiagnosticAdapterFailure(a6)) emptyMap()
        else observations.groupBy { it.responder }
            .filter { (responder, _) -> responder != null && responder in expected }
        val values = eligible.mapValues { (_, rows) ->
            val bytes = rows.map { it.bytes }.distinct().singleOrNull()
            bytes?.takeIf { it.size == 4 }?.fold(0L) { acc, byte -> (acc shl 8) or byte.toLong() }
        }
        // Never select an arbitrary agreeing ECU when a corroborated source
        // returned a different or conflicting value.
        val count = if (expected.isEmpty() || values.keys != expected ||
            values.values.any { it == null }) null else values.values.distinct().singleOrNull()
        val inventoryComplete=support.firstUnresolvedPid == null && !support.attributionIncomplete
        val advertised=support.byResponder.filterValues { 0xA6 in it }.keys
        val status=when {
            count!=null -> OdometerEvidenceStatus.VERIFIED
            0xA6 !in support.supported -> if(inventoryComplete) OdometerEvidenceStatus.NOT_ADVERTISED
                else OdometerEvidenceStatus.INVENTORY_INCOMPLETE
            vin==null -> OdometerEvidenceStatus.VIN_UNVERIFIED
            expected.isEmpty() -> if(advertised.isEmpty()) OdometerEvidenceStatus.INVENTORY_INCOMPLETE
                else OdometerEvidenceStatus.OTHER_RESPONDER
            a6==null || observations.isEmpty() -> OdometerEvidenceStatus.NO_VALID_RESPONSE
            envelope?.incomplete != false || values.keys!=expected -> OdometerEvidenceStatus.INCOMPLETE_RESPONSE
            values.values.any { it==null } || values.values.distinct().size!=1 -> OdometerEvidenceStatus.CONFLICTING_VALUES
            else -> OdometerEvidenceStatus.NO_VALID_RESPONSE
        }
        requireCurrent()
        return StandardOdometerObservation(a6, d3, vin, count?.div(10.0),
            if (count != null) values.keys.filterNotNull().toSet() else emptySet(),
            support.supported, inventoryComplete, rawPidAttempts.toMap(),status,advertised,support.firstUnresolvedPid)
    }

    // Prefer physically addressed evidence for ECU attribution. A successful
    // anonymous reply is kept separately; it never becomes a guessed address.
    // A complete, printable nonstandard name is useful field evidence,
    // but does not qualify as a decoded SAE ECU name.
    private fun nonstandardEcuNames(raw: String): List<String> {
        if(SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw))return emptyList()
        val messages=ObdNumberedIdentityFrames.parseAll(raw) ?: return emptyList()
        val candidates=messages.map { message ->
            if(message.size!=23||message.take(3)!=listOf(0x49,0x0A,1)||message[7]==0x2D)
                return emptyList()
            val name=message.drop(3).map(Int::toChar).joinToString("").trimEnd('\u0000')
            if(name.isBlank()||name.any { it !in ' '..'~' })return emptyList()
            name.trim()
        }
        return candidates.distinct()
    }

    private suspend fun readIdentityField(command: String, physicalResponder: String? = null,
        expectedResponders: Set<String> = emptySet(), retryIncomplete: Boolean = false,
        decode: (String, Boolean) -> List<String>): List<String> {
        val type = command.substring(2).toInt(16)
        // A failed fresh read must never leave a previous field in the snapshot.
        identityEvidence.remove(type)
        if (physicalResponder != null) {
            val raw = ask(command, 3500L)
            // A counted CALID/CVN vector or ECU name is one complete
            // application record per source. Repeated identical responses
            // are duplicates, not additional calibration identifiers.
            val records = scopedMode09Records(raw, type, physicalResponder).distinct()
            val normalized=records.singleOrNull()?.let { bytes ->
                bytes.joinToString("") { "%02X".format(Locale.ROOT, it) }
            }.orEmpty()
            val values = decode(normalized, true)
            val candidates=if(type==10&&values.isEmpty())nonstandardEcuNames(normalized) else emptyList()
            // A headerless PDU delivered by the pinned physical channel
            // has transport-confirmed provenance; a foreign header does not.
            identityEvidence[type] = ObdMode09IdentityEvidence(
                recordsByResponder = if (values.isNotEmpty()) mapOf(physicalResponder to values) else emptyMap(),
                unresolvedResponders = if (values.isEmpty()) setOf(physicalResponder) else emptySet(),
                physicalResponse = raw, physicalAttributionIncomplete = values.isEmpty(),
                rawAttempts = listOf(raw),
                nonstandardEcuNamesByResponder=if(candidates.isNotEmpty())mapOf(physicalResponder to candidates) else emptyMap())
            return values
        }
        val firstRaw = withHeaderlessRecords { ask(command, 3500L) }
        val firstPhysical = ObdNumberedIdentityFrames.hasPhysicalHeaders(firstRaw)
        val firstClean = mode09WithoutEcho(firstRaw, type)
        val firstRefused = hasMode09NonRetryableResponse(firstRaw, type)
        val anonymous = if (firstPhysical || firstRefused) emptyList() else decode(firstClean, ':' in firstClean)
        val anonymousCandidates=if(type==10&&!firstPhysical&&!firstRefused&&anonymous.isEmpty())nonstandardEcuNames(firstClean) else emptyList()
        // Preserve the first observation even if the physical retry throws.
        identityEvidence[type] = ObdMode09IdentityEvidence(headerlessValues = anonymous,
            headerlessResponse = firstRaw.takeUnless { firstPhysical },
            physicalResponse = firstRaw.takeIf { firstPhysical },
            unresolvedResponders = expectedResponders,
            physicalAttributionIncomplete = firstPhysical || physicalElmHeaders || expectedResponders.isNotEmpty(),
            nonstandardHeaderlessEcuNames=anonymousCandidates, rawAttempts = listOf(firstRaw))
        val attempts = mutableListOf(firstRaw)
        var physical = when {
            firstPhysical -> firstRaw
            physicalElmHeaders && !firstRefused -> ask(command, 3500L).also { attempts += it }
            else -> null
        }
        // Keep completed observations even if a subsequent request throws.
        identityEvidence[type] = identityEvidence.getValue(type).copy(rawAttempts = attempts.toList())
        data class Attempt(val addressed: Map<String,List<String>>,val unresolved: Set<String>,
            val candidates: Map<String,List<String>>, val observed: Set<String>,val parsed: Boolean,
            val conflictingSources: Set<String>)
        fun inspect(raw: String?): Attempt {
            val groups = raw?.takeUnless(SafeObdRequestPolicy::hasDiagnosticAdapterFailure)
                ?.takeIf(ObdNumberedIdentityFrames::hasPhysicalHeaders)
                ?.let { ObdNumberedIdentityFrames.parsePhysicalByResponder(mode09WithoutEcho(it,type), strictConsole = true) }
            val addressed = linkedMapOf<String,List<String>>()
            val unresolved = linkedSetOf<String>()
            val candidates = linkedMapOf<String,List<String>>()
            val conflictingSources = linkedSetOf<String>()
            for ((address, records) in groups.orEmpty()) {
                if (records == null || records.any {
                        it.bytes.getOrNull(0) != 0x49 || it.bytes.getOrNull(1) != type
                    }) {
                    unresolved += address
                    continue
                }
                val unique = records.distinctBy { it.bytes }
                if (unique.size != 1) {
                    unresolved += address
                    // An independently valid but different counted record
                    // is a contradiction, not a second part of the vector.
                    val valid = unique.count { decode(groupsResponse(listOf(it)),true).isNotEmpty() ||
                        type==10 && nonstandardEcuNames(groupsResponse(listOf(it))).isNotEmpty() }
                    if (valid > 1) conflictingSources += address
                    continue
                }
                val normalized = groupsResponse(unique)
                val values = decode(normalized,true)
                if (values.isEmpty()) {
                    unresolved += address
                    if(type==10) {
                        val names = nonstandardEcuNames(normalized)
                        if(names.isNotEmpty()) candidates[address]=names
                    }
                } else addressed[address]=values
            }
            return Attempt(addressed,unresolved,candidates,groups.orEmpty().keys,groups!=null,conflictingSources)
        }
        var attempt = inspect(physical)
        val knownSources = (expectedResponders + attempt.observed).toMutableSet()
        val conflicts = attempt.conflictingSources.toMutableSet()
        // Publish the first independently parsed exchange before trying recovery.
        // A timeout/disconnect/cancellation during the optional retry must not
        // erase complete records from other responders in this same scan.
        val firstAddressed = attempt.addressed.filterKeys { it !in conflicts }
        val firstUnresolved = knownSources - firstAddressed.keys
        identityEvidence[type] = ObdMode09IdentityEvidence(firstAddressed, firstUnresolved,
            anonymous, physical, firstRaw.takeUnless { firstPhysical },
            (physicalElmHeaders || physical != null || expectedResponders.isNotEmpty()) &&
                (!attempt.parsed || firstUnresolved.isNotEmpty()),
            attempt.candidates.filterKeys { it !in conflicts }, anonymousCandidates, attempts.toList())
        // Retry only once during a complete scan. Do not retry merely to
        // turn a documented nonstandard name into a standard one.
        if (retryIncomplete && physicalElmHeaders && !firstRefused &&
            physical?.let { hasMode09NonRetryableResponse(it,type) } != true &&
            (knownSources - attempt.addressed.keys - attempt.candidates.keys - conflicts).isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            // Long CALID/CVN responses may need more time than the initial read.
            val retry = ask(command,5000L)
            attempts += retry
            val next = inspect(retry)
            knownSources += next.observed
            conflicts += next.conflictingSources
            conflicts += attempt.addressed.keys.intersect(next.addressed.keys).filter {
                attempt.addressed[it] != next.addressed[it]
            }
            // Adopt only a strict improvement from one complete exchange.
            // Never concatenate frames or silently replace disagreeing values.
            if (conflicts.isEmpty() && next.addressed.keys.containsAll(attempt.addressed.keys) &&
                next.candidates.keys.containsAll(attempt.candidates.keys - next.addressed.keys) &&
                next.addressed.size > attempt.addressed.size) {
                physical = retry
                attempt = next
            }
        }
        val addressed = attempt.addressed.filterKeys { it !in conflicts }
        val unresolved = knownSources - addressed.keys
        val attributionIncomplete = (physicalElmHeaders || physical != null || expectedResponders.isNotEmpty()) &&
            (!attempt.parsed || unresolved.isNotEmpty())
        if (physical != null && !attempt.parsed)
            log += "Mode 09 $command: physical response could not be separated safely"
        if (unresolved.isNotEmpty()) {
            val label = if (type == 4) "partial physical calibration response" else "partial physical identity response"
            log += "Mode 09 $command: $label; unresolved ECU(s): " + unresolved.joinToString(", ")
        }
        identityEvidence[type] = ObdMode09IdentityEvidence(addressed, unresolved,
            anonymous, physical, firstRaw.takeUnless { firstPhysical }, attributionIncomplete,
            attempt.candidates.filterKeys { it !in conflicts },anonymousCandidates,attempts.toList())
        // A successful addressed read must not discard other anonymous values.
        return addressed.values.flatten() + identityEvidence.getValue(type).unattributedValues
    }

    // Encode independently reassembled messages for the existing strict
    // count/width/ASCII decoder; this does not modify the original raw log.
    private fun groupsResponse(records: List<ObdNumberedIdentityFrames.AddressedRecord>): String =
        records.joinToString("\n") { record ->
            record.bytes.joinToString("") { "%02X".format(Locale.ROOT, it) }
        }

    suspend fun readCalibrationIds(): List<String> = readCalibrationIdsScoped(null)

    private suspend fun readCalibrationIdsScoped(responder: String?, expected: Set<String> = emptySet(),
        retry: Boolean = false): List<String> =
        readIdentityField("0904", responder, expected, retry) { raw, counted -> decodeAsciiRecords(raw, 0x49, 0x04, 16, counted) }

    suspend fun readCalibrationVerificationNumbers(): List<String> = readCalibrationVerificationNumbersScoped(null)

    private suspend fun readCalibrationVerificationNumbersScoped(responder: String?, expected: Set<String> = emptySet(),
        retry: Boolean = false): List<String> =
        readIdentityField("0906", responder, expected, retry) { raw, counted -> decodeHexRecords(raw, 0x49, 0x06, 4, counted) }

    suspend fun readEcuName(): List<String> = readEcuNameScoped(null)

    private suspend fun readEcuNameScoped(responder: String?, expected: Set<String> = emptySet(),
        retry: Boolean = false): List<String> =
        readIdentityField("090A", responder, expected, retry) { raw, counted -> decodeAsciiRecords(raw, 0x49, 0x0A, 20, counted) }
    /** Reads standardized OBD identity fields independently; unsupported optional records do not abort the read. */
    suspend fun readEcuIdentification(): ObdEcuIdentification {
        identityEvidence.clear()
        val responders = readOrDefault(emptyList()) { discoverFunctionalObdResponders() }
        // Standalone ECU identification must use the same advertised-source
        // recovery as the complete scan. Do not treat every PID 00 responder
        // as a source of every optional Mode 09 record.
        val inventory = if (physicalElmHeaders) readOrDefault<VehicleInfoInventory?>(null) {
            discoverVehicleInfo()
        } else null
        fun expected(type: Int): Set<String> =
            inventory?.supportedByResponder.orEmpty().filterValues { type in it }.keys
        val vin = readOrDefault<String?>(null) { readVinScoped(null, expected(2)) }
        // Standalone identification permits partial results when an optional
        // read fails. Project only evidence from this invocation, not the
        // previous scan, and keep unresolved responders in the report.
        suspend fun identityValues(type: Int, read: suspend () -> List<String>): List<String> {
            return readOrDefault<List<String>?>(null) { read() }
                ?: identityEvidence[type]?.let {
                    it.recordsByResponder.values.flatten() + it.unattributedValues
                }.orEmpty()
        }
        val calibrationIds = identityValues(4) {
            readCalibrationIdsScoped(null, expected(4), retry = physicalElmHeaders)
        }
        val cvns = identityValues(6) {
            readCalibrationVerificationNumbersScoped(null, expected(6), retry = physicalElmHeaders)
        }
        val ecuNames = identityValues(10) {
            readEcuNameScoped(null, expected(10), retry = physicalElmHeaders)
        }
        return ObdEcuIdentification(vin, calibrationIds, cvns, ecuNames, responders, mode09IdentityEvidenceSnapshot())
    }

    private suspend fun <T> readOrDefault(default: T, read: suspend () -> T): T =
        try {
            read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (formatting: ObdElmFormattingException) {
            throw formatting
        } catch (_: Exception) {
            default
        }

    suspend fun readReadiness(): String? = readReadinessScoped(null)

    private suspend fun readReadinessScoped(physicalResponder: String?): String? {
        val raw = ask("0101")
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw)) return null
        val envelope = mode01Envelope(raw, 1, physicalResponder)
        if (envelope.incomplete) log += "Mode 01 01: incomplete readiness response envelope"
        return formatReadiness(envelope.observations, physicalResponder)
    }

    private fun formatReadiness(observations: List<CamaroUdsProtocol.PidObservation>,
        physicalResponder: String?): String? {
        val grouped = observations.groupBy { it.responder ?: physicalResponder }
        val sources = if (grouped.keys.any { it != null }) grouped.filterKeys { it != null } else grouped
        return sources.flatMap { (responder, rows) ->
            val distinct = rows.map { it.bytes }.distinct()
            // An addressed ECU must not be presented as simultaneously MIL
            // ON and OFF. Keep the contradictory records in rawExchangeLog.
            // Anonymous functional records can belong to distinct ECUs.
            if (distinct.any { !ObdJ1979OperatingContext.validReadiness(it) } ||
                (responder != null && distinct.size != 1)) return@flatMap emptyList()
            distinct.map { data ->
                val mil = (data[0] and 0x80) != 0
                val dtcCount = data[0] and 0x7F
                val prefix = responder?.let { "CAN $it: " }.orEmpty()
                "${prefix}MIL=${if (mil) "ON" else "OFF"}; DTC_COUNT=$dtcCount; RAW=${data.joinToString(" ") { "%02X".format(Locale.US, it) }}"
            }
        }.joinToString("\n").ifBlank { null }
    }

    /** CAN Mode 06 is a separate namespace from Mode 01 PIDs.
     * Query only MIDs actually advertised by a valid support bitmap.
     * Report encoded words and UASID; do not invent engineering units or pass/fail. */
    suspend fun readMonitorTests(): String? = readCanMonitorEvidence()?.summary

    /** Structured native API. The text projection remains compatible with
     * historical scan consumers and never certifies an onboard verdict. */
    suspend fun readCanMonitorEvidence(): ObdCanMode06Report? =
        readCanMonitorEvidence(20_000L, null) { System.nanoTime() / 1_000_000L }

    internal suspend fun readMonitorTests(budgetMs: Long, monotonicMs: () -> Long): String? =
        readCanMonitorEvidence(budgetMs, null, monotonicMs)?.summary

    internal suspend fun readCanMonitorEvidence(
        budgetMs: Long,
        physicalResponder: String?,
        monotonicMs: () -> Long
    ): ObdCanMode06Report? = readCanMonitorEvidenceWithRetry(budgetMs,physicalResponder,false,monotonicMs)

    private suspend fun readCanMonitorEvidenceWithRetry(
        budgetMs: Long,
        physicalResponder: String?,
        retryNoData: Boolean,
        monotonicMs: () -> Long
    ): ObdCanMode06Report? = run {
        require(budgetMs > 0)
        val deadline = J1979ScanDeadline(budgetMs,monotonicMs)
        var retriesRemaining = 4
        // Separate budgets: repeatedly truncated long replies must not use
        // every opportunity to recover a missing short reply. The common
        // deadline still limits the whole acquisition.
        var incompleteRetriesRemaining = 12
        suspend fun finalizeReport(report: ObdCanMode06Report): ObdCanMode06Report {
            currentCoroutineContext().ensureActive()
            if (deadline.checkComplete()) return report
            // Preserve correctly admitted observations and individual page
            // completeness. The aggregate campaign is not complete.
            val summary = report.summary?.let {
                if (it.endsWith("PARTIAL")) it else "$it\nPARTIAL"
            }
            return report.copy(summary = summary, campaignDeadlineExpired = true)
        }
        suspend fun request(mid: Int): TimedMonitorReply? {
            val command = "06%02X".format(Locale.ROOT, mid)
            suspend fun exchange(): TimedMonitorReply? {
                currentCoroutineContext().ensureActive()
                val ticket = deadline.begin(2500L) ?: return null
                val response = ask(command,ticket.timeoutMs)
                currentCoroutineContext().ensureActive()
                return TimedMonitorReply(response,deadline.finish(ticket))
            }
            val first = exchange() ?: return null
            if (retryNoData && physicalElmHeaders && physicalResponder == null &&
                first.admitted && retriesRemaining > 0 && isExplicitNoData(command,first.raw)) {
                retriesRemaining--
                val retry = exchange()
                if (retry != null) return retry.copy(rawAttempts=listOf(first.raw,retry.raw))
            }
            if (retryNoData && physicalElmHeaders && physicalResponder == null &&
                first.admitted && mid % 0x20 != 0 && incompleteRetriesRemaining > 0) {
                val source = ObdNumberedIdentityFrames.incompletePositiveSource(
                    first.raw, 0x46, mid)
                if (source != null) {
                    incompleteRetriesRemaining--
                    val retry = exchange()
                    if (retry != null) {
                        val decoded = retry.raw.takeIf { retry.admitted }?.let {
                            ObdCanMonitorRecords.addressedResults(it, mid)
                        }
                        // A retry can recover a complete independent response
                        // from the original ECU, never a different ECU or a
                        // combination of fragments from the two exchanges.
                        val selected = if (decoded != null && decoded.keys == setOf(source) &&
                            !decoded[source].isNullOrEmpty()) retry else first
                        return selected.copy(rawAttempts=listOf(first.raw,retry.raw))
                    }
                }
            }
            return first
        }

        val first = request(0) ?: return@run null
        if (physicalResponder == null &&
            (physicalElmHeaders || ObdNumberedIdentityFrames.hasPhysicalHeaders(first.raw))) {
            return@run finalizeReport(readAddressedMonitorEvidence(first, ::request))
        }
        val supported = linkedSetOf<Int>()
        val pages = mutableListOf<ObdCanMode06Page>()
        val reads = mutableListOf<ObdCanMode06Read>()
        var baseMid = 0
        var discovered = false
        var supportComplete = false
        for (pageIndex in 0 until 8) {
            val reply = if (pageIndex == 0) first else request(baseMid)
            val response = reply?.raw
            val evidence = reply?.takeIf { it.admitted }?.raw?.takeUnless {
                physicalResponder == null && ObdNumberedIdentityFrames.hasPhysicalHeaders(it)
            }?.let {
                if (physicalResponder == null) ObdCanMonitorRecords.anonymousSupport(it,baseMid)
                else ObdCanMonitorRecords.support(it,baseMid,physicalResponder)?.let { page -> page to true }
            }
            val page = evidence?.first
            val pageComplete = evidence?.second == true
            pages += ObdCanMode06Page(baseMid,response,
                if (physicalResponder != null && page != null) mapOf(physicalResponder to page) else emptyMap(),
                page.takeIf { physicalResponder == null },pageComplete,reply?.rawAttempts.orEmpty())
            if (page == null) break
            discovered = true
            supported += page.mids
            if (!pageComplete) break
            if (!page.more) {
                supportComplete = true
                break
            }
            if (baseMid == 0xE0) break
            baseMid += 0x20
        }
        val scope = physicalResponder?.let { setOf(it) }.orEmpty()
        val byResponder = if (physicalResponder != null && discovered)
            mapOf(physicalResponder to supported.toSet()) else emptyMap()
        if (!discovered) return@run finalizeReport(ObdCanMode06Report(emptySet(),emptyMap(),false,pages,emptyList(),null))
        val result = mutableListOf<String>()
        val mids = supported.toList()
        var budgetExhausted = false
        for ((index, mid) in mids.withIndex()) {
            val reply = if (budgetExhausted) null else request(mid)
            val response = reply?.raw
            if (response == null) {
                if (!budgetExhausted) result += "UNQUERIED_MIDS=" + mids.drop(index).joinToString(",") {
                    "%02X".format(Locale.ROOT, it)
                }
                budgetExhausted = true
                reads += ObdCanMode06Read(mid,null,scope,emptyMap(),emptyList(),emptySet(),false)
                continue
            }
            val records = if (reply?.admitted != true || physicalResponder == null &&
                ObdNumberedIdentityFrames.hasPhysicalHeaders(response)) null
                else ObdCanMonitorRecords.results(response, mid, physicalResponder)
            val admitted = records.orEmpty()
            reads += ObdCanMode06Read(mid,response,scope,
                if (physicalResponder != null && admitted.isNotEmpty()) mapOf(physicalResponder to admitted)
                else emptyMap(),if (physicalResponder == null) admitted else emptyList(),
                emptySet(),admitted.isNotEmpty(),reply?.rawAttempts.orEmpty())
            if (records.isNullOrEmpty()) result += "MID=%02X: N/A".format(Locale.ROOT, mid)
            else result += records.map { it.rawText() }
        }
        if (result.isEmpty()) result += "DISCOVERED_MIDS=0"
        if (!supportComplete || reads.any { !it.complete }) result += "PARTIAL"
        currentCoroutineContext().ensureActive()
        finalizeReport(ObdCanMode06Report(supported.toSet(),byResponder,supportComplete,pages.toList(),
            reads.toList(),result.joinToString("\n")))
    }

    private data class TimedMonitorReply(val raw: String,val admitted: Boolean,
        val rawAttempts: List<String> = listOf(raw))

    /** Follow each admitted ECU's continuation bits independently. */
    private suspend fun readAddressedMonitorEvidence(
        first: TimedMonitorReply,
        request: suspend (Int) -> TimedMonitorReply?
    ): ObdCanMode06Report {
        val supported = linkedMapOf<Int, MutableSet<String>>()
        val supportedBySource = linkedMapOf<String, MutableSet<Int>>()
        val pages = mutableListOf<ObdCanMode06Page>()
        val reads = mutableListOf<ObdCanMode06Read>()
        var expected: Set<String>? = null
        var discovered = false
        var supportComplete = true
        for (base in 0..0xE0 step 32) {
            val reply = if (base == 0) first else request(base)
            val response = reply?.raw
            val decoded = reply?.takeIf { it.admitted }?.raw?.let { ObdCanMonitorRecords.addressedSupport(it, base) }
            val admitted = decoded.orEmpty().mapNotNull { (source, page) ->
                if (page == null || (expected != null && source !in expected.orEmpty())) null
                else source to page
            }.toMap()
            val pageComplete = decoded != null && admitted.isNotEmpty() &&
                admitted.keys == decoded.keys && (expected == null || admitted.keys == expected)
            pages += ObdCanMode06Page(base,response,admitted,null,pageComplete,reply?.rawAttempts.orEmpty())
            if (!pageComplete) supportComplete = false
            if (admitted.isEmpty()) break
            discovered = true
            for ((source, page) in admitted) {
                supportedBySource.getOrPut(source) { linkedSetOf() }.addAll(page.mids)
                for (mid in page.mids) supported.getOrPut(mid) { linkedSetOf() }.add(source)
            }
            expected = admitted.filterValues { it.more }.keys
            if (expected.isEmpty()) break
        }
        if (!discovered) return ObdCanMode06Report(emptySet(),emptyMap(),false,pages,emptyList(),null)
        val result = mutableListOf<String>()
        val mids = supported.keys.sorted()
        var budgetExhausted = false
        for ((index, mid) in mids.withIndex()) {
            val expectedSources = supported.getValue(mid).toSet()
            val reply = if (budgetExhausted) null else request(mid)
            val response = reply?.raw
            if (response == null) {
                if (!budgetExhausted) result += "UNQUERIED_MIDS=" + mids.drop(index).joinToString(",") {
                    "%02X".format(Locale.ROOT, it)
                }
                budgetExhausted = true
                reads += ObdCanMode06Read(mid,null,expectedSources,emptyMap(),emptyList(),emptySet(),false)
                continue
            }
            val records = reply?.takeIf { it.admitted }?.raw?.let {
                ObdCanMonitorRecords.addressedResults(it,mid)
            }.orEmpty()
            val admitted = records.mapNotNull { (source, rows) ->
                if (source in expectedSources && !rows.isNullOrEmpty()) source to rows else null
            }.toMap()
            val unexpected = records.keys - expectedSources
            reads += ObdCanMode06Read(mid,response,expectedSources,admitted,emptyList(),unexpected,
                admitted.keys == expectedSources && unexpected.isEmpty(),reply?.rawAttempts.orEmpty())
            for (source in expectedSources.sorted()) {
                val rows = admitted[source]
                if (rows.isNullOrEmpty()) result += "MID=%02X: N/A ECU=%s".format(Locale.ROOT, mid, source)
                else result += rows.map { it.rawText() + " ECU=" + source }
            }
        }
        if (result.isEmpty()) result += "DISCOVERED_MIDS=0"
        if (!supportComplete || reads.any { !it.complete }) result += "PARTIAL"
        currentCoroutineContext().ensureActive()
        return ObdCanMode06Report(supported.keys.toSet(),supportedBySource.mapValues { it.value.toSet() },
            supportComplete,pages.toList(),reads.toList(),result.joinToString("\n"))
    }

    suspend fun fullReadOnlyScan(expectedLegacyProtocol: Int? = null): ObdScanReport {
        require(expectedLegacyProtocol == null || expectedLegacyProtocol in 1..5)
        log.clear()
        // The live adapter is already configured by its transport. Resetting it
        // here would silently switch 29-bit/250 kbit/s/legacy OBD to CAN 11-bit.
        val adapter = inspectAdapter()
        val respondingEcus = discoverFunctionalObdResponders()
        val negotiated = ObdLegacyOxygenTests.protocolNumber(ask("ATDPN"))
        if (expectedLegacyProtocol != null) check(negotiated == expectedLegacyProtocol) {
            "The negotiated ELM protocol does not match the selected legacy recipe."
        }
        if (negotiated != null && negotiated in 1..5) {
            // Legacy headers are not CAN ISO-TP framing. Let ELM validate
            // link-layer checksums and expose anonymous application records.
            val legacyEngine = Obd2FeatureEngine(channel)
            var merged = false
            val report = try {
                withHeaderlessRecords {
                    try {
                        val result = legacyEngine.collectReadOnlyScan(adapter, emptyList(),
                            negotiatedProtocol = negotiated, readDtcRecords = {
                                val reads = mutableListOf<ObdDtcModeRead>()
                                suspend fun read(mode: Int, status: String): List<ObdDtc>? {
                                    val command = "%02X".format(Locale.ROOT,mode)
                                    val raw = legacyEngine.ask(command,2500L)
                                    val codes = ObdLegacyRecords.dtcs(command,raw,status)
                                    reads += ObdDtcModeRead(mode,raw,emptyMap(),emptySet(),codes != null,codes)
                                    return codes
                                }
                                PhysicalObdDtcSnapshot(read(3,"confirmed"),read(7,"pending"),
                                    read(10,"permanent"),reads.toList())
                            })
                        if (expectedLegacyProtocol != null) check(result.firstUnresolvedPid != 1) {
                            "No verified initial legacy PID support response."
                        }
                        result
                    } finally {
                        // Preserve the nested engine's actual evidence even on failure,
                        // before withHeaderlessRecords restores the physical headers.
                        log.addAll(legacyEngine.rawExchangeLog())
                        merged = true
                    }
                }
            } finally {
                if (!merged) log.addAll(legacyEngine.rawExchangeLog())
            }
            // Include successful restoration commands, not only the scan prefix.
            return report.copy(rawLog = log.toList())
        }
        return collectReadOnlyScan(adapter, respondingEcus, negotiatedProtocol = negotiated, readDtcRecords = { observed ->
            val (modes, reads) = if (physicalElmHeaders && negotiated != null && negotiated in 6..9)
                readDtcModes(true,negotiatedCan = true,expectedResponders = observed) else withHeaderlessRecords {
                    readDtcModes(false,negotiatedCan = negotiated != null && negotiated in 6..9)
                }
            PhysicalObdDtcSnapshot(modes[3], modes[7], modes[10], reads)
        })
    }

    /**
     * Direct ISO 15765-4 physical scan of a single selected responder.
     * No AT commands, ELM initialization or functional discovery is performed.
     * The transport validates CAN framing and supplies its counted DTC decoder.
     */
    suspend fun fullPhysicalCanScan(
        responderCanId: String,
        adapterInfo: Map<String, String>,
        decodeDtcPayload: (Int, String) -> List<ObdDtc>?
    ): ObdScanReport {
        require(responderCanId.matches(Regex("[0-9A-F]{3}|[0-9A-F]{8}")))
        log.clear()
        return collectReadOnlyScan(adapterInfo, listOf(responderCanId),
            physicalCanResponder = responderCanId, readDtcRecords = {
                val reads = mutableListOf<ObdDtcModeRead>()
                suspend fun read(mode: Int): List<ObdDtc>? {
                    val command = "%02X".format(Locale.ROOT,mode)
                    val raw = ask(command)
                    val service = mode + 0x40
                    val pdu = when {
                        SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw) -> null
                        ObdNumberedDtcRecords.hasPhysicalHeaders(raw) -> {
                            val groups = ObdNumberedDtcRecords.parsePhysicalByResponder(raw,service)
                            groups?.takeIf { it.keys == setOf(responderCanId) }?.get(responderCanId)
                        }
                        else -> ObdNumberedDtcRecords.parse(raw)?.distinct()?.singleOrNull()
                    }
                    val result = pdu?.takeIf { ObdNumberedDtcRecords.validPositive(it,service) }
                        ?.let { bytes ->
                            // The transport remains responsible for its decoder;
                            // only hand it a complete counted CAN application PDU.
                            decodeDtcPayload(mode,bytes.joinToString("") {
                                "%02X".format(Locale.ROOT,it)
                            })
                        }
                    reads += ObdDtcModeRead(mode,raw,
                        result?.let { mapOf(responderCanId to it) }.orEmpty(),
                        if (result == null) setOf(responderCanId) else emptySet(),
                        result != null)
                    return result
                }
                PhysicalObdDtcSnapshot(read(3),read(7),read(10),reads.toList())
            })
    }

    private data class VehicleInfoInventory(val supported: Set<Int>, val complete: Boolean,
        val reads: List<ObdVehicleInfoRead>, val anonymousVin: String? = null,
        val supportedByResponder: Map<String, Set<Int>> = emptyMap())

    /** Strip only the exact command echo; never discard an unrelated diagnostic record.
     * ELM echo settings are not guaranteed on every supported connector. */
    private fun mode09WithoutEcho(response: String, type: Int): String {
        val command = "09%02X".format(Locale.ROOT, type)
        return response.lineSequence()
            .filterNot { it.trim().removeSuffix(">").filterNot(Char::isWhitespace).equals(command, ignoreCase = true) }
            .joinToString("\n")
    }

    private fun hasMode09NonRetryableResponse(response: String, type: Int): Boolean {
        val clean = mode09WithoutEcho(response, type)
        // Explicit NO DATA can be retried under the existing bounded
        // policy. Adapter/bus failures and mixed NO DATA are not silence.
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(clean) &&
            !isExplicitNoData("09%02X".format(Locale.ROOT,type),clean)) return true
        if (ObdNumberedIdentityFrames.hasPhysicalHeaders(clean) &&
            ObdNumberedIdentityFrames.hasPhysicalNegative(clean, 9, includePending=true)) return true
        // Mixed anonymous/addressed envelopes cannot attribute the refusal,
        // but must not retry the exchange as though no refusal was received.
        return clean.lineSequence().any { line ->
            val pdu = line.trim().removeSuffix(">").filterNot(Char::isWhitespace).uppercase(Locale.ROOT)
            pdu.matches(Regex("7F09[0-9A-F]{2}")) && pdu.takeLast(2) != "00"
        }
    }

    private fun mode09Records(response: String, type: Int): List<List<Int>> =
        ObdNumberedIdentityFrames.parseAll(mode09WithoutEcho(response, type)).orEmpty()

    /** A physical transport supplies the selected ECU for an assembled PDU.
     * If headers are present, require every record to come from that ECU.
     * Never salvage a valid value from a mixed, negative or malformed reply. */
    private fun scopedMode09Records(response: String, type: Int, responder: String): List<List<Int>> {
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response)) return emptyList()
        val clean = mode09WithoutEcho(response, type)
        val records = if (ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)) {
            val groups = ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true) ?: return emptyList()
            if (groups.keys != setOf(responder)) return emptyList()
            groups[responder]?.map { it.bytes } ?: return emptyList()
        } else ObdNumberedIdentityFrames.parseAll(clean) ?: return emptyList()
        if (records.isEmpty() || records.any {
                it.size <= 2 || it[0] != 0x49 || it[1] != type
            }) return emptyList()
        return records
    }

    private suspend fun readVinScoped(responder: String?, expectedResponders: Set<String> = emptySet()): String? {
        if (responder == null) {
            // In a scan with addressed Mode 09 support, an anonymous VIN
            // cannot establish coverage of all ECUs advertising InfoType 02.
            val vin = try {
                readVinInternal(requirePhysicalConfirmation =
                    physicalElmHeaders && expectedResponders.isNotEmpty())
            } finally {
                // A failed exchange must not erase the fact that an ECU had
                // advertised VIN support. Retain the expected source coverage
                // even if the standalone caller handles the read exception.
                if (expectedResponders.isNotEmpty()) {
                    val evidence = identityEvidence[2] ?: ObdMode09IdentityEvidence()
                    val missing = expectedResponders - evidence.recordsByResponder.keys
                    val unresolved = evidence.unresolvedResponders + missing
                    identityEvidence[2] = evidence.copy(
                        unresolvedResponders = unresolved,
                        physicalAttributionIncomplete = evidence.physicalAttributionIncomplete || unresolved.isNotEmpty())
                }
            }
            if (expectedResponders.isEmpty()) return vin
            // Independently complete source records remain in the report;
            // do not treat them as a complete vehicle-wide VIN observation.
            return vin.takeIf { identityEvidence[2]?.unresolvedResponders.orEmpty().isEmpty() }
        }
        identityEvidence.remove(2)
        val raw = ask("0902", 3500L)
        val records = scopedMode09Records(raw, 2, responder)
        val vin = records.takeIf { it.isNotEmpty() }?.let {
            classifyVinRead(it.joinToString("\n") { bytes ->
                bytes.joinToString("") { "%02X".format(Locale.ROOT, it) }
            }, requireCount = true).value
        }
        identityEvidence[2] = ObdMode09IdentityEvidence(
            recordsByResponder = vin?.let { mapOf(responder to listOf(it)) }.orEmpty(),
            unresolvedResponders = if (vin == null) setOf(responder) else emptySet(),
            physicalResponse = raw, physicalAttributionIncomplete = vin == null,
            rawAttempts = listOf(raw))
        return vin
    }

    /** Only the responder that advertised continuation may extend its inventory.
     * Preserve anonymous legacy/ELM observations without inventing addresses. */
    private data class AddressedInfoPage(
        val records: Map<String, List<Int>>, val complete: Boolean,
        val observedResponders: Set<String> = emptySet()
    )

    private fun addressedInfoPage(response: String, base: Int, expected: Set<String>?,
        physicalResponder: String?): AddressedInfoPage? {
        val clean = mode09WithoutEcho(response, base)
        if (!ObdNumberedIdentityFrames.hasPhysicalHeaders(clean) && physicalResponder == null)
            return null
        val groups = if (ObdNumberedIdentityFrames.hasPhysicalHeaders(clean))
            ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true)?.mapValues { (_, rows) ->
                rows?.map { it.bytes }
            } else mapOf(requireNotNull(physicalResponder) to
                ObdNumberedIdentityFrames.parseAll(clean))
        if (groups == null) return AddressedInfoPage(emptyMap(), false)
        val admitted = groups.mapNotNull { (source, rows) ->
            if ((physicalResponder != null && source != physicalResponder) ||
                (expected != null && source !in expected)) return@mapNotNull null
            val record = rows?.singleOrNull() ?: return@mapNotNull null
            if (record.size != 6 || record[0] != 0x49 || record[1] != base ||
                (base == 0xE0 && record.last() and 1 != 0)) return@mapNotNull null
            source to record
        }.toMap()
        return AddressedInfoPage(admitted, admitted.isNotEmpty() &&
            admitted.keys == groups.keys && (expected == null || admitted.keys == expected),
            groups.keys)
    }

    /** The union is only an inventory, not proof that every ECU supports each type.
     * Preserve complete records separately; no invented units or counter labels. */
    private suspend fun discoverVehicleInfo(legacy: Boolean = false,
        physicalResponder: String? = null): VehicleInfoInventory {
        val supported = linkedSetOf<Int>()
        val supportedBySource = linkedMapOf<String, MutableSet<Int>>()
        val reads = mutableListOf<ObdVehicleInfoRead>()
        var complete = false
        var expectedResponders: Set<String>? = null
        var addressedInventory: Boolean? = null
        var allPagesComplete = true
        var continuationRetries = 2
        for (base in 0..0xE0 step 0x20) {
            currentCoroutineContext().ensureActive()
            val command = "09%02X".format(Locale.ROOT, base)
            var response = ask(command, 2500L)
            val attempts = mutableListOf(response)
            // Retry only an advertised continuation with explicit silence.
            // The original exchange remains in evidence, and the next page
            // is still admitted only for the ECU that advertised it.
            if (!legacy && physicalElmHeaders && physicalResponder == null &&
                base != 0 && !expectedResponders.isNullOrEmpty() && continuationRetries > 0 &&
                isExplicitNoData(command, response)) {
                continuationRetries--
                currentCoroutineContext().ensureActive()
                response = ask(command, 3500L)
                attempts += response
            }
            val messages = mode09Records(response, base)
            val offset = if (legacy) 3 else 2
            val addressed = if (legacy) null else addressedInfoPage(response, base,
                expectedResponders, physicalResponder)
            val scopeChanged = addressedInventory?.let { it != (addressed != null) } == true
            val candidateRecords = when {
                scopeChanged || SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response) ||
                    (!legacy && physicalElmHeaders && addressed == null) -> emptyList()
                legacy -> ObdLegacyRecords.infoPage(base, response).orEmpty()
                addressed != null -> addressed.records.values.toList()
                else -> messages.filter { it.size == 6 && it[0] == 0x49 && it[1] == base &&
                    (base != 0xE0 || it.last() and 1 == 0) }
            }
            // Anonymous pages cannot correlate multiple responders across a
            // continuation. Preserve the first page as partial observations;
            // later ambiguous pages retain raw evidence only.
            val anonymousAmbiguous = addressed == null && messages.size > 1 &&
                (base != 0 || candidateRecords.any { it.last() and 1 != 0 })
            val records = if (base != 0 && anonymousAmbiguous) emptyList() else candidateRecords
            val admittedBySource = if (records.isEmpty()) emptyMap()
                else addressed?.records.orEmpty()
            val requiredSources = expectedResponders ?: physicalResponder?.let { setOf(it) }
                ?: addressed?.observedResponders.orEmpty()
            val observedSources = addressed?.observedResponders.orEmpty()
            reads += ObdVehicleInfoRead(base, response, records,
                recordsByResponder = admittedBySource.mapValues { listOf(it.value) },
                expectedResponders = requiredSources,
                unresolvedResponders = requiredSources - admittedBySource.keys,
                unexpectedResponders = observedSources - requiredSources,
                responseComplete = if (scopeChanged || records.isEmpty()) false
                    else if (addressed != null) addressed.complete
                    else if (!legacy && physicalElmHeaders) false
                    else messages.size == records.size && !anonymousAmbiguous,
                rawAttempts = attempts.toList())
            if (records.isEmpty()) break
            for ((source, record) in admittedBySource) {
                val types = supportedBySource.getOrPut(source) { linkedSetOf() }
                for (bit in 0 until 31) {
                    if ((record[offset + bit / 8] and (1 shl (7 - bit % 8))) != 0)
                        types += base + bit + 1
                }
            }
            addressedInventory = addressed != null
            // Keep independently verified observations, but do not certify a
            // complete inventory when a responder is missing or malformed.
            val pageComplete = addressed?.complete ?: (messages.size == records.size && !anonymousAmbiguous)
            expectedResponders = addressed?.records?.filterValues { it.last() and 1 != 0 }?.keys
            for (record in records) {
                for (bit in 0 until 31) {
                    if ((record[offset + bit / 8] and (1 shl (7 - bit % 8))) != 0)
                        supported += base + bit + 1
                }
            }
            allPagesComplete = allPagesComplete && pageComplete
            // A valid addressed responder can still advertise further pages
            // when a different ECU failed. Preserve that responder's coverage
            // without ever re-certifying the aggregate inventory as complete.
            // Anonymous and legacy records cannot safely use this recovery.
            if (!pageComplete && (addressed == null || physicalResponder != null)) break
            if (records.none { (it.last() and 1) != 0 }) {
                complete = allPagesComplete
                break
            }
        }
        // These four identity records are acquired by the existing verified
        // VIN/CAL ID/CVN/ECU-name readers, including their fallback formatting.
        for (type in supported.filterNot { !legacy && it in setOf(2,4,6,10) }.sorted()) {
            currentCoroutineContext().ensureActive()
            val command = "09%02X".format(Locale.ROOT, type)
            fun classify(response: String): ObdVehicleInfoRead {
                val clean = mode09WithoutEcho(response, type)
                val expectedSources = supportedBySource.filterValues { type in it }.keys.toSet()
                val groups = if (!legacy && !SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response) &&
                    ObdNumberedIdentityFrames.hasPhysicalHeaders(clean))
                    ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true) else null
                val addressedRecords: Map<String, List<List<Int>>> = when {
                    legacy || SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response) -> emptyMap()
                    physicalResponder != null -> scopedMode09Records(response, type, physicalResponder)
                        .takeIf { it.isNotEmpty() }?.let { mapOf(physicalResponder to it) }.orEmpty()
                    addressedInventory == true -> {
                        groups.orEmpty().mapNotNull { (source, rows) ->
                            if (type !in supportedBySource[source].orEmpty()) return@mapNotNull null
                            val pdus = rows?.map { it.bytes }?.distinct() ?: return@mapNotNull null
                            if (pdus.isEmpty() || pdus.any { it.size <= 2 || it[0] != 0x49 || it[1] != type })
                                return@mapNotNull null
                            source to pdus
                        }.toMap()
                    }
                    else -> emptyMap()
                }
                val anonymousMessages = if (!legacy && physicalResponder == null &&
                    addressedInventory != true && !ObdNumberedIdentityFrames.hasPhysicalHeaders(clean))
                    mode09Records(response,type) else emptyList()
                val records = when {
                    SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response) -> emptyList()
                    legacy -> ObdLegacyRecords.infoRecords(type, response).orEmpty()
                    physicalResponder != null || addressedInventory == true -> addressedRecords.values.flatten()
                    ObdNumberedIdentityFrames.hasPhysicalHeaders(clean) -> emptyList()
                    else -> anonymousMessages.filter { it.size > 2 && it[0] == 0x49 && it[1] == type }
                }
                val extended = if (!legacy && type in ObdJ1979ExtendedVehicleInfo.canExtendedTypes) {
                    if (physicalResponder != null || addressedInventory == true)
                        addressedRecords.values.mapNotNull { ObdJ1979ExtendedVehicleInfo.canFromSource(type,it) }
                    else records.mapNotNull { ObdJ1979ExtendedVehicleInfo.can(type,it) }
                } else emptyList() // Anonymous legacy fragments must never be merged.
                val missing = expectedSources - addressedRecords.keys
                val unexpected = groups.orEmpty().keys - expectedSources
                // A correctly shaped but unknown InfoType is retained as RAW.
                // A known extended type with an invalid body does not establish a
                // complete response even if its service/type envelope is valid.
                val invalidKnownSources = addressedRecords.filterValues { pdus ->
                    type in ObdJ1979ExtendedVehicleInfo.canExtendedTypes &&
                        ObdJ1979ExtendedVehicleInfo.canFromSource(type,pdus) == null
                }.keys
                val addressedRead = physicalResponder != null || addressedInventory == true
                val responseComplete = if (addressedRead)
                    records.isNotEmpty() && missing.isEmpty() && unexpected.isEmpty() && invalidKnownSources.isEmpty()
                    else if (legacy) null
                    else records.isNotEmpty() && anonymousMessages.size == records.size &&
                        !hasMode09NonRetryableResponse(response,type) &&
                        (type !in ObdJ1979ExtendedVehicleInfo.canExtendedTypes ||
                        records.size == extended.size)
                return ObdVehicleInfoRead(type, response, records, extended, addressedRecords,
                    expectedSources, missing + invalidKnownSources, unexpected, responseComplete)
            }
            var observation = classify(ask(command,2500L))
            // Long, standardized InfoType records may be truncated by an
            // ELM adapter. Repeat a read once only; each attempt is decoded
            // independently and both remain in the raw exchange log.
            if (!legacy && physicalElmHeaders && physicalResponder == null &&
                type in ObdJ1979ExtendedVehicleInfo.canExtendedTypes &&
                observation.expectedResponders.isNotEmpty() && observation.responseComplete != true &&
                observation.unexpectedResponders.isEmpty() &&
                !hasMode09NonRetryableResponse(observation.rawResponse,type) &&
                observation.recordsByResponder.values.none { pdus ->
                    // A second acquisition can repair a truncated exchange,
                    // but must not erase a complete contradictory observation.
                    pdus.mapNotNull { ObdJ1979ExtendedVehicleInfo.can(type,it) }.distinct().size > 1
                }) {
                currentCoroutineContext().ensureActive()
                val retry = classify(ask(command,2500L))
                val attempts = observation.rawAttempts + retry.rawResponse
                // InfoTypes 08/0B contain running counters and may change
                // between independent reads. 0D/0F are identifiers, not
                // counters: a different complete value is contradictory.
                val conflicts = if(type in setOf(13,15,0x10,0x11))
                    observation.recordsByResponder.keys.intersect(retry.recordsByResponder.keys).filterTo(linkedSetOf()) { source ->
                        val before = ObdJ1979ExtendedVehicleInfo.canFromSource(type,observation.recordsByResponder.getValue(source))
                        val after = ObdJ1979ExtendedVehicleInfo.canFromSource(type,retry.recordsByResponder.getValue(source))
                        before != null && after != null && before != after
                    }
                else emptySet()
                if (conflicts.isEmpty() && retry.responseComplete == true &&
                    retry.recordsByResponder.keys.containsAll(observation.recordsByResponder.keys))
                    observation = retry
                if(conflicts.isNotEmpty()){
                    val unresolved = observation.unresolvedResponders + conflicts
                    observation = observation.copy(
                        unresolvedResponders = unresolved,
                        extendedRecords = observation.recordsByResponder.filterKeys { it !in unresolved }.values
                            .mapNotNull { ObdJ1979ExtendedVehicleInfo.canFromSource(type,it) },
                        responseComplete = false)
                }
                observation = observation.copy(rawAttempts = attempts)
            }
            reads += observation
        }
        val candidate = if (legacy) ObdLegacyRecords.anonymousVin(
            reads.firstOrNull { it.infoType == 1 }?.positiveRecords.orEmpty(),
            reads.firstOrNull { it.infoType == 2 }?.positiveRecords.orEmpty()) else null
        return VehicleInfoInventory(supported, complete, reads, candidate,
            supportedBySource.mapValues { it.value.toSet() })
    }

    private suspend fun collectReadOnlyScan(
        adapter: Map<String, String>,
        respondingEcus: List<String>,
        physicalCanResponder: String? = null,
        negotiatedProtocol: Int? = null,
        readDtcRecords: suspend (Set<String>) -> PhysicalObdDtcSnapshot
    ): ObdScanReport {
        identityEvidence.clear()
        val discovery = discoverPidAvailabilityScoped(physicalResponder = physicalCanResponder,
            retryContinuationNoData = negotiatedProtocol != null && negotiatedProtocol in 6..9)
        val supported = discovery.supported
        val (live, mode01Reads) = collectMode01Reads(supported, discovery.byResponder, physicalCanResponder,
            discovery.firstUnresolvedPid==null && !discovery.attributionIncomplete,
            retryNoData = negotiatedProtocol != null && negotiatedProtocol in 6..9)
        // The preliminary probe and the actual PID inventory are separate
        // exchanges. A source admitted by either must not disappear merely
        // because the other exchange timed out; neither proves OEM identity.
        val observedResponders = (respondingEcus + discovery.byResponder.keys).distinct().sorted()
        val dtcSnapshot = readDtcRecords(observedResponders.toSet())
        val freezeFrameDtc = readFreezeFrameDtc(physicalCanResponder)
        val freezeFrameSupported = if (freezeFrameDtc != null)
            discoverFreezeFrameSupportedPids(physicalCanResponder) else emptySet()
        val (freeze, freezeReads) = if (freezeFrameDtc != null)
            collectFreezeFrameReads(freezeFrameSupported, physicalCanResponder)
            else emptyMap<Int, List<Int>>() to emptyList<ObdFreezeFrameRead>()
        val protocolNumber = negotiatedProtocol
        val legacy = protocolNumber != null && protocolNumber in 1..5
        val canEvidence = physicalCanResponder != null || observedResponders.isNotEmpty() ||
            protocolNumber != null && protocolNumber in 6..9
        val vehicleInfo = discoverVehicleInfo(legacy, physicalCanResponder)
        // A legacy anonymous segmented response must never be decoded by
        // the CAN identity parser or used as a verified physical VIN.
        fun expectedInfo(type: Int) = vehicleInfo.supportedByResponder.filterValues { type in it }.keys
        val vin = if (legacy) null else readVinScoped(physicalCanResponder, expectedInfo(2))
        val calIds = if (legacy) emptyList() else readCalibrationIdsScoped(physicalCanResponder, expectedInfo(4), true)
        val cvns = if (legacy) emptyList() else readCalibrationVerificationNumbersScoped(physicalCanResponder, expectedInfo(6), true)
        val ecuNames = if (legacy) emptyList() else readEcuNameScoped(physicalCanResponder, expectedInfo(10), true)
        // Reuse the eligible PID 01 observations in this scan rather than
        // losing a valid baseline when a redundant later request times out.
        // Never borrow observations from another scan or an ineligible ECU.
        val baseline = mode01Reads.singleOrNull { it.pid == 1 }
        val readiness = formatReadiness(baseline?.observations.orEmpty()
            .filter { it.eligibleForDecode }
            .map { CamaroUdsProtocol.PidObservation(it.responder,it.bytes) }, physicalCanResponder)
            ?: readReadinessScoped(physicalCanResponder)
        val mode05 = if (protocolNumber != null && legacy) withHeaderlessRecords {
            ObdLegacyOxygenTests.scan(protocolNumber, { command, timeout -> ask(command, timeout) })
        } else null
        // Distinct legacy TID/CID records and CAN MID/TID/UASID records.
        // Functional ELM acquisition may need a full inventory and several
        // independently retried multi-frame records. Keep one bounded campaign
        // but do not starve late MIDs with the former 20-second budget.
        val monitorBudget = if (physicalElmHeaders && physicalCanResponder == null &&
            protocolNumber != null && protocolNumber in 6..9) 60_000L else 20_000L
        val canMode06 = if (!legacy && canEvidence) readCanMonitorEvidenceWithRetry(monitorBudget, physicalCanResponder,
            protocolNumber != null && protocolNumber in 6..9) {
            System.nanoTime() / 1_000_000L
        } else null
        val legacyMode06 = if (legacy) withHeaderlessRecords {
            ObdLegacyOxygenTests.scanMode06Evidence({ command, timeout -> ask(command, timeout) })
        } else null
        val mode06 = if (legacy) legacyMode06?.summary else canMode06?.summary
        // CAN Mode 08 support pages fit in a single ISO-TP frame. Keep the
        // responder headers: disabling them loses the per-ECU continuation proof.
        // Legacy framing is different and still requires adapter assembly.
        val mode08 = when {
            legacy -> withHeaderlessRecords {
                ObdMode08Discovery.discover(true) { command, timeout -> ask(command, timeout) }
            }
            canEvidence -> ObdMode08Discovery.discover(false, physicalCanResponder,
                requireAddressed = physicalElmHeaders && physicalCanResponder == null,
                retryNoData = physicalElmHeaders && protocolNumber != null && protocolNumber in 6..9
            ) { command, timeout -> ask(command, timeout) }
            else -> null
        }
        // A DPF comparison must not borrow a VIN from an anonymous ELM
        // reply. With the headers restored, request one addressed confirmation
        // only when TID 02 was actually advertised by a known responder.
        val dpfSources = mode08?.supportedTestsByResponder.orEmpty()
            .filterValues { 2 in it }.keys
        val initialIdentity = identityEvidence[2]
        var reportedVin = vin
        if (vin != null && physicalCanResponder == null && physicalElmHeaders &&
            !legacy && mode08?.complete == true && dpfSources.isNotEmpty() &&
            dpfSources.none { initialIdentity?.recordsByResponder?.get(it)?.singleOrNull() == vin &&
                initialIdentity?.physicalAttributionIncomplete == false }) {
            currentCoroutineContext().ensureActive()
            try {
                val confirmation = readVinRecord(3500L)
                if (confirmation.rejected || (confirmation.value != null && confirmation.value != vin)) {
                    reportedVin = null
                    log += "Mode 09 VIN: DPF comparison confirmation disagrees"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                log += "Mode 09 VIN: DPF comparison confirmation unavailable (${error.javaClass.simpleName})"
            }
        }
        return ObdScanReport(
            supportedPids = supported,
            liveData = live,
            confirmedDtcs = dtcSnapshot.confirmed.orEmpty(),
            pendingDtcs = dtcSnapshot.pending.orEmpty(),
            permanentDtcs = dtcSnapshot.permanent.orEmpty(),
            vin = reportedVin,
            calibrationIds = calIds,
            calibrationVerificationNumbers = cvns,
            ecuNames = ecuNames,
            readiness = readiness,
            freezeFrame = freeze,
            monitorTestRaw = mode06,
            canMode06 = canMode06,
            legacyMode06 = legacyMode06,
            adapterInfo = adapter,
            respondingEcuAddresses = observedResponders,
            rawLog = log.toList(),
            freezeFrameDtc = freezeFrameDtc,
            physicalCanResponder = physicalCanResponder,
            unavailableDtcModes = dtcSnapshot.unavailableModes,
            supportedPidsByResponder = if (physicalCanResponder != null)
                mapOf(physicalCanResponder to supported) else discovery.byResponder,
            firstUnresolvedPid = discovery.firstUnresolvedPid,
            pidAttributionIncomplete = physicalCanResponder == null && discovery.attributionIncomplete,
            mode01Reads = mode01Reads,
            freezeFrameSupportedPids = freezeFrameSupported,
            freezeFrameReads = freezeReads,
            freezeFrameSupportComplete = freezeFrameSupportComplete,
            freezeFrameResponder = if (freezeFrameSourcePinned) freezeFrameSource ?: physicalCanResponder else null,
            vehicleInfoSupportedTypes = vehicleInfo.supported,
            vehicleInfoSupportComplete = vehicleInfo.complete,
            vehicleInfoReads = vehicleInfo.reads,
            vehicleInfoSupportedTypesByResponder = vehicleInfo.supportedByResponder,
            mode05 = mode05,
            mode08 = mode08,
            negotiatedElmProtocol = protocolNumber.takeIf { discovery.firstUnresolvedPid != 1 },
            anonymousLegacyVinCandidate = vehicleInfo.anonymousVin,
            pidInventoryComplete = discovery.firstUnresolvedPid == null,
            verifiedDtcModes = dtcSnapshot.modeCounts.filterValues { it != null }.keys.toSet() -
                dtcSnapshot.unavailableModes,
            dtcModeReads = dtcSnapshot.reads,
            mode09IdentityEvidence = mode09IdentityEvidenceSnapshot(),
            freezeFrameTriggerEvidence=freezeFrameTriggerEvidence?.let { trigger ->
                // The J2534 channel already corroborated the configured
                // physical CAN responder; the PDU itself has no CAN header.
                if(physicalCanResponder!=null && trigger.observations.isNotEmpty() &&
                    trigger.observations.all { it.responder==null }) trigger.copy(
                        observations=trigger.observations.map { it.copy(responder=physicalCanResponder) },
                        selectedResponder=physicalCanResponder.takeIf { trigger.status==ObdFreezeTriggerStatus.PRESENT }
                    ) else trigger
            },
            freezeFrameSupportReads=freezeFrameSupportReads.toList()
        )
    }

    private fun payload(response: String, service: Int, pid: Int): List<Int>? {
        if (service == 0x49 && ':' in response) {
            val bytes = ObdNumberedIdentityFrames.parse(response) ?: return null
            if (bytes.getOrNull(0) != service || bytes.getOrNull(1) != pid) return null
            return bytes.drop(2)
        }
        val bytes = parseResponseBytes(response) ?: return null
        val index = bytes.indices.firstOrNull {
            it + 1 < bytes.size && bytes[it] == service && bytes[it + 1] == pid
        } ?: return null
        return bytes.drop(index + 2)
    }

    /**
     * Handles ELM output with or without spaces and with optional 11-bit CAN IDs.
     * Three-nibble tokens such as 7E8 are treated as CAN headers, not payload bytes.
     */
    private fun parseResponseBytes(response: String): List<Int>? {
        val cleaned = response.uppercase(Locale.ROOT)
            .replace(
                Regex("SEARCHING(?:\\.\\.\\.)?|BUS INIT[^\\r\\n]*|CAN ERROR|BUS ERROR|DATA ERROR|BUFFER FULL|FB ERROR|LP ALERT|NO DATA|STOPPED|UNABLE TO CONNECT|\\bOK\\b|\\bERROR\\b|>"),
                " "
            )
        val tokens = cleaned.split(Regex("[^0-9A-F]+")).filter(String::isNotBlank)
        val bytes = mutableListOf<Int>()
        for (token in tokens) {
            if (token.length == 3) continue
            if (token.length % 2 != 0) continue
            for (pair in token.chunked(2)) {
                val value = pair.toIntOrNull(16) ?: return null
                bytes += value
            }
        }
        return bytes.takeIf { it.isNotEmpty() }
    }

    private fun identityRecords(response: String, service: Int, pid: Int, width: Int,
        requireCount: Boolean): List<List<Int>>? {
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response)) return null
        val messages = ObdNumberedIdentityFrames.parseAll(response) ?: return null
        // Unattributed records cannot be separated safely from unrelated or
        // negative replies. Addressed callers already isolate each responder.
        if (messages.isEmpty() || messages.any { it.getOrNull(0) != service || it.getOrNull(1) != pid })
            return null
        val result = mutableListOf<List<Int>>()
        for (message in messages) {
            val data = message.drop(2)
            val records = recordData(data, width, requireCount) ?: return null
            if (records.isEmpty()) return null
            // VIN and ECU name are single records per responding ECU.
            if (pid in setOf(0x02, 0x0A) && records.size != 1) return null
            result += records
        }
        return result
    }

    private fun decodeAsciiRecords(
        response: String,
        service: Int,
        pid: Int,
        recordWidth: Int,
        requireCount: Boolean
    ): List<String> {
        val records = identityRecords(response, service, pid, recordWidth, requireCount) ?: return emptyList()
        val decoded = records.map { record ->
            fun field(bytes: List<Int>): String? {
                val text = bytes.map(Int::toChar).joinToString("").trimEnd('\u0000')
                if (text.isBlank() || text.any { it !in ' '..'~' }) return null
                // Keep the existing display convention for space padding.
                return text.trim()
            }
            if(pid==0x0A){
                // CAN ECU name is a four-byte acronym, separator, and
                // fifteen-byte description. NUL padding is local to each field.
                if(record.size!=20||record[4]!=0x2D)return emptyList()
                val acronym=field(record.take(4)) ?: return emptyList()
                val description=field(record.drop(5)) ?: return emptyList()
                "$acronym-$description"
            }else field(record) ?: return emptyList()
        }
        return decoded
    }

    private fun decodeHexRecords(
        response: String,
        service: Int,
        pid: Int,
        recordWidth: Int,
        requireCount: Boolean
    ): List<String> {
        val records = identityRecords(response, service, pid, recordWidth, requireCount) ?: return emptyList()
        return records.map { record -> record.joinToString("") { "%02X".format(Locale.US, it) } }
    }

    /**
     * Mode 09 records begin with the record count followed by fixed-width records.
     * A count-less payload is accepted only when its length is an exact multiple
     * of the known record width (some legacy adapters strip count bytes).
     */
    private fun recordData(data: List<Int>, recordWidth: Int, requireCount: Boolean): List<List<Int>>? {
        if (data.isEmpty() || recordWidth <= 0 || data.size > 4093) return null
        val count = data.first()
        // The count byte is unsigned, not limited to 32. The complete CAN
        // PDU must still fit within the classic ISO-TP length limit.
        if (data.size == 1 + count * recordWidth)
            return data.drop(1).chunked(recordWidth)
        // Retain legacy anonymous adapter compatibility only. Addressed
        // and numbered CAN records must never fall back to count-less data.
        if (!requireCount && count !in 0..32 && data.size % recordWidth == 0)
            return data.chunked(recordWidth)
        return null
    }

    private fun decodeDtcResponse(response: String, positiveService: Int, status: String): List<ObdDtc> =
        decodeDtcResponseOrNull(response, positiveService, status).orEmpty()

    /**
     * Distinguish counted physical CAN frames from legacy ELM DTC pairs,
     * rejecting ambiguous truncated packets rather than returning fake codes.
     * Non-null also proves that the read was physically acknowledged, even
     * when the ECU returned a valid zero-DTC response.
     */
    private fun decodeDtcResponseOrNull(
        response: String, positiveService: Int, status: String
    ): List<ObdDtc>? {
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response)) return null
        val lines = response.lineSequence().map { it.trim().removeSuffix(">").trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }.toList()
        // All addressed CAN replies, including single frames, use the exact
        // counted DTC format. Do not fall back to legacy padded pairs.
        if (ObdNumberedDtcRecords.hasPhysicalHeaders(response)) {
            val groups = ObdNumberedDtcRecords.parsePhysicalByResponder(response, positiveService) ?: return null
            val valid = groups.filterValues { it != null && ObdNumberedDtcRecords.validPositive(it, positiveService) }
            if (valid.isEmpty()) return null
            val codes = valid.values.filterNotNull().flatMap {
                decodeSingleDtcPayload(it.drop(1), status).orEmpty()
            }.distinctBy(ObdDtc::code)
            if (valid.size != groups.size) {
                val unresolved = groups.keys - valid.keys
                log += "DTC %02X: unresolved ECU(s): %s".format(Locale.ROOT,
                    positiveService - 0x40, unresolved.joinToString(", "))
                // A zero count from one ECU cannot establish a clean result
                // for a response set containing an unresolved ECU.
                if (codes.isEmpty()) return null
            }
            return codes
        }
        // Numbered ELM blocks must be complete, separately framed and
        // internally consistent. They contain CAN DTC counts, not legacy pairs.
        if (':' in response) {
            val records = ObdNumberedDtcRecords.parse(response) ?: return null
            val positive = records.filter { it.firstOrNull() == positiveService }
            if (positive.isEmpty() || positive.any { !ObdNumberedDtcRecords.validPositive(it, positiveService) })
                return null
            val codes = positive.flatMap { decodeSingleDtcPayload(it.drop(1), status).orEmpty() }
                .distinctBy(ObdDtc::code)
            return codes.takeUnless { it.isEmpty() && positive.size != records.size }
        }
        val decoded = lines.mapNotNull { line ->
            if (line.isEmpty()) return@mapNotNull null
            // Decode each physical responder independently. Concatenating
            // several CAN frames can create synthetic fault codes.
            val tagged = Regex("""^(?:7E[8-F]|18DAF1[0-9A-F]{2})(?:\s+|(?=[0-9A-F]{4}))""")
            val compactHeader = when {
                line.matches(Regex("^7E[8-F][0-9A-F]{6,}$")) -> line.substring(3)
                line.matches(Regex("^18DAF1[0-9A-F]{2}[0-9A-F]{6,}$")) -> line.substring(8)
                else -> null
            }
            val dataText = when {
                compactHeader != null -> compactHeader
                tagged.containsMatchIn(line) -> {
                    val body = line.replaceFirst(tagged, "").trim()
                    val tokens = body.split(Regex("""\s+"""))
                    // ELM/STN may emit the CAN DLC as either 4 or 04.
                    // Normalize one-nibble DLC without touching payload bytes.
                    if (tokens.size > 1 && tokens.first().length == 1)
                        "0" + tokens.joinToString("")
                    else tokens.joinToString("")
                }
                else -> line.replace(Regex("""\s+"""), "")
            }
            if (dataText.length % 2 != 0 ||
                dataText.isEmpty() ||
                dataText.any { it !in '0'..'9' && it !in 'A'..'F' }
            ) return@mapNotNull null
            val raw = dataText.chunked(2).map { it.toInt(16) }
            // With a physical CAN header, accept ISO-TP single-frame padding
            // only after the declared PCI length and service have been checked.
            val physical = compactHeader != null || tagged.containsMatchIn(line)
            val frame = if (physical && raw.size >= 3 && raw.first() == raw.size - 1 &&
                raw[1] in 1..7 && raw[2] == positiveService) raw.drop(1) else raw
            val bytes = when {
                physical && frame.size <= 8 && frame.first() in 1..7 &&
                    frame.first() <= frame.size - 1 && frame.getOrNull(1) == positiveService ->
                    frame.drop(1).take(frame.first())
                raw.first() in 1..8 && raw.first() == raw.size - 1 -> raw.drop(1)
                else -> raw
            }
            if (bytes.firstOrNull() != positiveService) return@mapNotNull null
            decodeSingleDtcPayload(bytes.drop(1), status)
        }.toList()
        val complete = decoded
        if (complete.isEmpty()) return null
        return complete.flatten().distinctBy(ObdDtc::code)
    }

    private fun decodeSingleDtcPayload(payload: List<Int>, status: String): List<ObdDtc>? {
        if (payload.isEmpty()) return null
        val count = payload.first()
        val data = when {
            count == 0 && payload.size == 1 -> emptyList()
            count > 0 && payload.size == 1 + 2 * count -> {
                val pairs = payload.drop(1)
                if (pairs.chunked(2).any { it.all { byte -> byte == 0 } }) return null
                pairs
            }
            payload.size == 2 && payload.all { it == 0 } -> payload
            // Legacy ELM pairs often include a trailing 0000 DTC slot.
            // A single ambiguous 2-byte pair could be a truncated count.
            payload.size >= 4 && payload.size % 2 == 0 -> payload
            else -> return null
        }
        val records = data.chunked(2)
        if (records.any { it.size != 2 }) return null
        return records.mapNotNull { pair ->
            val raw = (pair[0] shl 8) or pair[1]
            if (raw == 0) null else {
                val prefix = "PCBU"[(raw shr 14) and 0x03]
                val digit = (raw shr 12) and 0x03
                val code = "$prefix$digit%X%02X".format(Locale.US, (raw shr 8) and 0x0F, raw and 0xFF)
                ObdDtc(code, status)
            }
        }
    }

    private fun decode(pid: Int, data: List<Int>): List<ObdValue> {
        val a = data.getOrNull(0) ?: return emptyList()
        val b = data.getOrNull(1) ?: 0
        fun word(): Int? = if (data.size >= 2) (a shl 8) or b else null
        fun percent(value: Int) = value * 100.0 / 255.0
        fun value(name: String, number: Double, unit: String) = listOf(
            ObdValue(
                pid = pid,
                name = name,
                value = String.format(Locale.US, "%.2f", number),
                unit = unit,
                raw = data
            )
        )
        fun raw(name: String = pidName(pid)) = listOf(
            ObdValue(
                pid = pid,
                name = name,
                value = data.joinToString(" ") { "%02X".format(Locale.US, it) },
                unit = "raw",
                raw = data
            )
        )

        val categorical = if (ObdJ1979Status.width(pid) != null) {
            val states = ObdJ1979Status.decodeData(pid, data) ?: return emptyList()
            states.map { state -> ObdValue(pid, state.name, state.code, "", data) }
        } else emptyList()

        if (ObdJ1979MultiSignal.width(pid) != null) {
            val decoded = ObdJ1979MultiSignal.decodeData(pid, data) ?: return emptyList()
            return categorical + decoded.map { signal ->
                ObdValue(pid,signal.name,String.format(Locale.US,"%.6f",signal.number)
                    .trimEnd('0').trimEnd('.'),signal.unit,data)
            }
        }

        if (ObdJ1979Status.width(pid) != null) return categorical

        val decoded: Pair<String, Pair<Double, String>> = when (pid) {
            0x01 -> {
                if (data.size != 4) return emptyList()
                // Keep the dedicated readiness card, but expose the two
                // unambiguous fields in live evidence as well.
                return listOf(
                    ObdValue(pid, "MIL", if (a and 0x80 != 0) "ON" else "OFF", "", data),
                    ObdValue(pid, "DTC count", (a and 0x7F).toString(), "count", data)
                )
            }
            0x03 -> return raw("Fuel system status")
            0x04 -> "Calculated engine load" to (percent(a) to "%")
            0x05 -> "Coolant temperature" to ((a - 40).toDouble() to "°C")
            0x06 -> "Short-term fuel trim bank 1" to ((a * 100.0 / 128.0 - 100.0) to "%")
            0x07 -> "Long-term fuel trim bank 1" to ((a * 100.0 / 128.0 - 100.0) to "%")
            0x08 -> "Short-term fuel trim bank 2" to ((a * 100.0 / 128.0 - 100.0) to "%")
            0x09 -> "Long-term fuel trim bank 2" to ((a * 100.0 / 128.0 - 100.0) to "%")
            0x0A -> "Fuel pressure" to ((a * 3.0) to "kPa")
            0x0B -> "Intake manifold pressure" to (a.toDouble() to "kPa")
            0x0C -> "Engine speed" to ((word() ?: return emptyList()) / 4.0 to "rpm")
            0x0D -> "Vehicle speed" to (a.toDouble() to "km/h")
            0x0E -> "Timing advance" to ((a / 2.0 - 64.0) to "°")
            0x0F -> "Intake air temperature" to ((a - 40).toDouble() to "°C")
            0x10 -> "Mass air flow" to ((word() ?: return emptyList()) / 100.0 to "g/s")
            0x11 -> "Throttle position" to (percent(a) to "%")
            0x12, 0x13, 0x1C, 0x51 -> return raw()
            0x1F -> "Run time since engine start" to ((word() ?: return emptyList()).toDouble() to "s")
            0x21 -> "Distance with MIL on" to ((word() ?: return emptyList()).toDouble() to "km")
            0x22 -> "Fuel rail pressure relative to manifold vacuum" to ((word() ?: return emptyList()) * 0.079 to "kPa")
            0x23 -> "Fuel rail pressure" to ((word() ?: return emptyList()) * 10.0 to "kPa")
            0x2C -> "Commanded EGR" to (percent(a) to "%")
            0x2D -> "EGR error" to ((a * 100.0 / 128.0 - 100.0) to "%")
            0x2E -> "Commanded evaporative purge" to (percent(a) to "%")
            0x2F -> "Fuel tank level" to (percent(a) to "%")
            0x30 -> "Warm-ups since DTC clear" to (a.toDouble() to "count")
            0x31 -> "Distance since DTC clear" to ((word() ?: return emptyList()).toDouble() to "km")
            0x32 -> {
                // SAE J1979 table B23: signed 16-bit, 0.25 Pa per bit.
                // 0000 = zero; 8000 = -8192 Pa, not a biased unsigned zero.
                if (data.size != 2) return emptyList()
                "Evaporative system vapour pressure" to ((word() ?: return emptyList()).toShort().toDouble() / 4.0 to "Pa")
            }
            0x33 -> "Barometric pressure" to (a.toDouble() to "kPa")
            0x3C, 0x3D, 0x3E, 0x3F -> {
                val sensor = when (pid) {
                    0x3C -> "Bank 1 sensor 1"
                    0x3D -> "Bank 2 sensor 1"
                    0x3E -> "Bank 1 sensor 2"
                    else -> "Bank 2 sensor 2"
                }
                "$sensor catalyst temperature" to (((word() ?: return emptyList()) / 10.0 - 40.0) to "°C")
            }
            0x42 -> "Control module voltage" to ((word() ?: return emptyList()) / 1000.0 to "V")
            0x43 -> "Absolute load" to ((word() ?: return emptyList()) * 100.0 / 255.0 to "%")
            0x44 -> "Commanded equivalence ratio" to ((word() ?: return emptyList()) / 32768.0 to "lambda")
            0x45 -> "Relative throttle position" to (percent(a) to "%")
            0x46 -> "Ambient air temperature" to ((a - 40).toDouble() to "°C")
            0x47 -> "Absolute throttle position B" to (percent(a) to "%")
            0x48 -> "Absolute throttle position C" to (percent(a) to "%")
            0x49 -> "Accelerator pedal position D" to (percent(a) to "%")
            0x4A -> "Accelerator pedal position E" to (percent(a) to "%")
            0x4B -> "Accelerator pedal position F" to (percent(a) to "%")
            0x4C -> "Commanded throttle actuator" to (percent(a) to "%")
            0x4D -> "Time with MIL on" to ((word() ?: return emptyList()).toDouble() to "min")
            0x4E -> "Time since DTC clear" to ((word() ?: return emptyList()).toDouble() to "min")
            0x52 -> {
                if (data.size != 1) return emptyList()
                "Ethanol fuel percentage" to (percent(a) to "%")
            }
            // Classic J1979 absolute and offset-encoded EVAP pressure.
            // Match the native Windows/Linux scalar decoders. PID 53 has
            // 0.005 kPa resolution; retain three decimal places.
            0x53 -> {
                if (data.size != 2) return emptyList()
                return listOf(ObdValue(pid, "Absolute EVAP vapour pressure",
                    String.format(Locale.US, "%.3f", (word() ?: return emptyList()) / 200.0),
                    "kPa", data))
            }
            0x54 -> {
                if (data.size != 2) return emptyList()
                "EVAP vapour pressure (offset encoded)" to (((word() ?: return emptyList()) - 32767).toDouble() to "Pa")
            }
            0x59 -> "Fuel rail absolute pressure" to ((word() ?: return emptyList()) * 10.0 to "kPa")
            0x5A -> "Relative accelerator pedal position" to (percent(a) to "%")
            0x5B -> "Reported traction battery remaining" to (percent(a) to "%")
            0x5C -> "Engine oil temperature" to ((a - 40).toDouble() to "°C")
            0x5D -> "Fuel injection timing" to (((word() ?: return emptyList()) / 128.0) - 210.0 to "°")
            0x5E -> "Engine fuel rate" to ((word() ?: return emptyList()) / 20.0 to "L/h")
            0x5F -> return raw("Emission requirements to which vehicle is designed")
            0x61 -> "Driver demand engine torque" to ((a - 125).toDouble() to "%")
            0x62 -> "Actual engine torque" to ((a - 125).toDouble() to "%")
            0x63 -> "Engine reference torque" to ((word() ?: return emptyList()).toDouble() to "Nm")
            0xA6 -> {
                if (data.size != 4) return emptyList()
                "Odometer" to (data.fold(0L) { acc, byte -> (acc shl 8) or byte.toLong() } / 10.0 to "km")
            }
            else -> return emptyList()
        }
        return value(decoded.first, decoded.second.first, decoded.second.second)
    }

    private fun pidName(pid: Int): String = when (pid) {
        0x12 -> "Secondary air status"
        0x13 -> "Oxygen sensors present"
        0x1C -> "OBD standards compliance"
        else -> "PID %02X".format(Locale.US, pid)
    }
}
