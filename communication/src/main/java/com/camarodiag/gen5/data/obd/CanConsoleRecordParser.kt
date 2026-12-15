package com.camarodiag.gen5.data.obd

/**
 * A single line from a raw ELM/STN monitor stream, classified for the unified
 * console. Only a validated CAN identifier + DLC + payload is ECU RX traffic.
 */
data class ParsedCanConsoleRecord(
    val direction: String,
    val content: String,
    val succeeded: Boolean = true
)

/** Terminal errors and silent replies never establish successful adapter transmission. */
enum class CanConsoleDiagnosticStatus { NONE, POSITIVE, NEGATIVE }

object CanConsoleAdapterReplyPolicy {
    private val failures = Regex(
        "(?i)\\b(CAN ERROR|BUS ERROR|BUFFER FULL|NO DATA|UNABLE TO CONNECT|STOPPED|ERROR)\\b"
    )
    fun isFailure(text: String): Boolean = text.isBlank() || text.contains("?") ||
        failures.containsMatchIn(text)
    /** Only a parsed physical CAN reply or an explicit adapter OK confirms an exchange.
     * SEARCHING, command echo and malformed CAN records are not acknowledgements. */
    fun hasConfirmedTransmission(text: String, request: RawCanFrame? = null): Boolean {
        if (isFailure(text)) return false
        // Explicit OK proves adapter transmission, not a diagnostic response.
        if (text.lineSequence().any {
                it.trim().removeSuffix(">").trim().equals("OK", ignoreCase = true)
            }) return true
        if (request == null) return RawCanFrameParser.parseReceivedFrames(text).isNotEmpty()
        return hasMatchedDiagnosticResponse(text, request)
    }

    /** An ECU refusal is a real diagnostic reply, but never a positive result. */
    fun diagnosticStatus(text: String, request: RawCanFrame): CanConsoleDiagnosticStatus {
        if (isFailure(text)) return CanConsoleDiagnosticStatus.NONE
        val frames = RawCanFrameParser.parseReceivedFrames(text)
        var negativeSeen = false
        fun record(payload: ByteArray?) {
            if (payload == null) return
            if ((payload[0].toInt() and 0xFF) == 0x7F)
                negativeSeen = true
        }
        if (CanConsoleEcuRouting.isFunctional(request)) {
            val responders = mutableMapOf<Long, CanConsoleDiagnosticCorrelation>()
            for (frame in frames) {
                val physical = CanConsoleEcuRouting.physicalRequestForResponse(request, frame) ?: continue
                val matcher = responders[frame.canId] ?: runCatching {
                    CanConsoleDiagnosticCorrelation(physical)
                }.getOrNull()?.also { responders[frame.canId] = it } ?: continue
                val payload = matcher.accept(frame, 0L) ?: continue
                if ((payload[0].toInt() and 0xFF) != 0x7F)
                    return CanConsoleDiagnosticStatus.POSITIVE
                record(payload)
            }
        } else {
            val matcher = runCatching { CanConsoleDiagnosticCorrelation(request) }.getOrNull()
                ?: return CanConsoleDiagnosticStatus.NONE
            for (frame in frames) {
                val payload = matcher.accept(frame, 0L) ?: continue
                if ((payload[0].toInt() and 0xFF) != 0x7F)
                    return CanConsoleDiagnosticStatus.POSITIVE
                record(payload)
            }
        }
        return if (negativeSeen) CanConsoleDiagnosticStatus.NEGATIVE
            else CanConsoleDiagnosticStatus.NONE
    }

    fun hasMatchedDiagnosticResponse(text: String, request: RawCanFrame): Boolean =
        diagnosticStatus(text, request) != CanConsoleDiagnosticStatus.NONE

}

/** Physical OBD CAN requests have one responder. Never attribute another ECU's
 * frames to the selected physical ECU. Passive capture stays unfiltered. */
object CanConsoleEcuRouting {
    fun expectedResponder(request: RawCanFrame): Long? = when {
        !request.isExtended && request.canId in 0x7E0L..0x7E7L ->
            request.canId + 8L
        request.isExtended && request.canId and 0xFFFF00FFL == 0x18DA00F1L ->
            0x18DAF100L or ((request.canId shr 8) and 0xFFL)
        else -> null
    }

    fun isSelectedResponder(request: RawCanFrame, response: RawCanFrame): Boolean {
        val expected = expectedResponder(request) ?: return false
        return response.isExtended == request.isExtended && response.canId == expected
    }

    /** SAE J1979 functional request is a broadcast, not one selected ECU.
     * The console retains each responder's CAN ID and never coalesces payloads. */
    fun isFunctional(request: RawCanFrame): Boolean =
        (!request.isExtended && request.canId == 0x7DFL) ||
            (request.isExtended && request.canId == 0x18DB33F1L)

    /** Correlate functional replies per responder, never by mixing CAN IDs.
     * The derived physical address is used ONLY for RX correlation, not TX. */
    fun physicalRequestForResponse(request: RawCanFrame, response: RawCanFrame): RawCanFrame? {
        if (!isFunctional(request) || request.isExtended != response.isExtended) return null
        val physicalId = when {
            !request.isExtended && response.canId in 0x7E8L..0x7EFL -> response.canId - 8L
            request.isExtended && response.canId in 0x18DAF100L..0x18DAF1FFL ->
                0x18DA00F1L or ((response.canId and 0xFFL) shl 8)
            else -> return null
        }
        return request.copy(canId = physicalId)
    }

    fun isExpectedResponse(request: RawCanFrame, response: RawCanFrame): Boolean =
        if (isFunctional(request)) physicalRequestForResponse(request, response) != null
        else isSelectedResponder(request, response)
}

/** Presentation has no diagnostic ownership: every valid bus frame is RX.
 * Diagnostic correlation is a separate operation and must never relabel traffic. */
/** Transport-level failure: adapter configuration is no longer trusted.
 * The caller must stop the physical session before another diagnostic request. */
class CanAdapterRestorationException(val originalTransportKind: String? = null) :
    IllegalStateException()

object CanConsoleAdapterRestorationPolicy {
    /** Adapter AT configuration changes require an explicit OK, not ECU traffic. */
    fun accepted(reply: String): Boolean =
        !CanConsoleAdapterReplyPolicy.isFailure(reply) &&
            reply.lineSequence().any { it.trim().removeSuffix(">").trim()
                .equals("OK", ignoreCase = true) }
}

object CanConsoleRecordParser {
    /** No DLC confirmation means raw lines are visible but can never count as ECU RX. */
    fun parse(output: String, dlcVerified: Boolean = true): List<ParsedCanConsoleRecord> =
        output.lineSequence().mapNotNull { rawLine ->
            val line = rawLine.trim().removeSuffix(">").trim()
            if (line.isEmpty()) return@mapNotNull null

            val frame = if (dlcVerified) RawCanFrameParser.parseReceivedFrames(line).singleOrNull() else null
            if (frame == null) {
                ParsedCanConsoleRecord(
                    direction = "SYSTEM",
                    content = line.take(4_096),
                    succeeded = !CanConsoleAdapterReplyPolicy.isFailure(line)
                )
            } else {
                val identifier = frame.canId.toString(16).uppercase().padStart(
                    if (frame.isExtended) 8 else 3, '0'
                )
                val payload = if (frame.data.isEmpty()) "(empty)" else frame.data.joinToString(" ") {
                    "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF)
                }
                ParsedCanConsoleRecord(
                    direction = "RX",
                    content = "CAN ID=$identifier DLC=${frame.data.size} DATA=$payload"
                )
            }
        }.toList()
}

/**
 * The OBD read console is independently usable on a physical J2534 bridge.
 * CAN monitor availability is deliberately not a prerequisite for OBD reads.
 */
/** Hardware ELM/STN monitoring supports one Classical CAN format per session. */
/**
 * ELM327 ISO-TP Flow Control is required for a multi-frame ECU answer.
 * CAF0 preserves raw PCI bytes; CFC1 independently enables automatic FC.
 * Passive monitor modes must NOT issue any diagnostic flow control themselves.
 */
object CanConsoleIsotpFlowControlPolicy {
    // Mode 0 lets ELM choose both the Flow Control header and bytes.
    // Otherwise a previous user-defined FC mode may target the wrong ECU.
    const val RESTORE_AUTOMATIC_MODE = "ATFCSM0"
    const val ENABLE_AUTOMATIC = "ATCFC1"

    fun setupCommands(): List<String> =
        listOf(RESTORE_AUTOMATIC_MODE, ENABLE_AUTOMATIC)

    fun adapterConfirmed(reply: String): Boolean =
        CanConsoleAdapterRestorationPolicy.accepted(reply)
}

/** A silent passive bus is normal; a textual adapter failure is not. */
object CanMonitorCompletionPolicy {
    fun accepted(adapterOutput: String): Boolean =
        adapterOutput.isBlank() || !CanConsoleAdapterReplyPolicy.isFailure(adapterOutput)
}

/**
 * Checks the entire physical monitor stream, including text beyond the
 * adapter's small command-response buffer and CR/LF split across USB/BLE reads.
 * A late adapter error must never be disguised as a successful capture.
 */
class CanMonitorErrorTracker {
    private val framer = CanConsoleStreamFramer()
    private val terminalStatusLines = setOf("CAN ERROR", "BUS ERROR", "BUFFER FULL",
        "NO DATA", "UNABLE TO CONNECT", "STOPPED", "ERROR")
    private var failed = false
    private val initialReply = StringBuilder()
    private var initialReplyOverflow = false
    var explicitlyRefused: Boolean = false
        private set

    /** A question mark cannot occur in a valid hexadecimal CAN frame.
     * Some ELM clones send it without either a newline or the final prompt.
     * Do not wait for an unbounded monitor to finish before noticing it. */
    fun append(chunk: String) {
        if (!initialReplyOverflow && initialReply.length + chunk.length <= 256)
            initialReply.append(chunk)
        else initialReplyOverflow = true
        if ('?' in chunk) failed = true
        // Re-evaluate on every fragment: a bare '?' can be followed by
        // mixed traffic. Keep the capture failed, but do not permanently
        // revoke capability based on an incomplete or overflowing prefix.
        explicitlyRefused = !initialReplyOverflow && '?' in initialReply &&
            (ElmObdSessionProfile.monitorCommandExplicitlyRejected(
                initialReply.toString(), "ATMA") ||
                ElmObdSessionProfile.monitorCommandExplicitlyRejected(initialReply.toString(), "STM"))
        val batch = framer.append(chunk)
        // Unknown discarded monitor content cannot justify a valid capture.
        if (batch.discardedLines > 0) failed = true
        observe(batch.completeLines)
        // Some clones also omit the final CR/prompt after a terminal error.
        // Match only the entire short pending status; valid CAN payloads
        // cannot contain these non-hexadecimal words.
        if (!failed) {
            val pending = framer.pendingShortLine()?.trim()?.removeSuffix(">")?.trim()
                ?.uppercase(java.util.Locale.ROOT)
            if (pending in terminalStatusLines) failed = true
        }
    }

    fun hasFailure(): Boolean = failed

    fun hasFailureAtEnd(): Boolean {
        val trailing = framer.drainTrailing()
        if (trailing.discardedLines > 0) failed = true
        observe(trailing.completeLines)
        return failed
    }

    private fun observe(lines: String) {
        if (failed || lines.isEmpty()) return
        // Physical CAN records contain only hexadecimal payloads. The same
        // normalized adapter-error policy used by the console is sufficient
        // here: avoid allocating decoded frames, formatted hex and a list
        // for every chunk merely to detect a terminal transport error.
        failed = lines.lineSequence().any { raw ->
            val line = raw.trim().removeSuffix(">").trim()
            line.isNotEmpty() && CanConsoleAdapterReplyPolicy.isFailure(line)
        }
    }
}

/** Explicit DLC display is required for lossless raw CAN RX decoding.
 * Use the same commands for passive monitor and operator-confirmed TX.
 * ATD0 returns the functional OBD channel to its expected presentation. */
object CanConsoleDlcPolicy {
    const val SHOW = "ATD1"
    const val HIDE = "ATD0"

    /** Passive ELM receive-only fallback, never raw CAN transmission or STN qualification. */
    fun mayCaptureUnparsed(command: String, stn: Boolean): Boolean = !stn && command == SHOW
}

object CanMonitorProtocolPolicy {
    /** ATSP acknowledges a command, not the controller's actual selection.
     * ATDPN must independently report the exact requested classical CAN
     * profile before monitoring or raw CAN TX is allowed. SW-CAN uses STN
     * profile reporting and must never be compared to ELM 6..9. */
    fun verifiedElmProtocol(requested: Int, atdpn: String): Boolean =
        requested in 6..9 && ElmObdSessionProfile.parseProtocolNumber(atdpn) == requested

    fun protocolCommand(can29Bit: Boolean, bitrate: Int = 500_000): String =
        if (bitrate == DiagnosticRouteSelector.SW_CAN_BITRATE)
            "STP " + DiagnosticRouteSelector.rawCanProfile(can29Bit, bitrate)
        else "ATSP" + DiagnosticRouteSelector.elmCanProtocol(can29Bit, bitrate)
    fun clearFilter(can29Bit: Boolean): String = if (can29Bit) "00000000" else "000"

    fun setupCommands(can29Bit: Boolean, stn: Boolean, bitrate: Int = 500_000): List<String> = buildList {
        require(bitrate != DiagnosticRouteSelector.SW_CAN_BITRATE || stn)
        add(protocolCommand(can29Bit, bitrate))
        // RAW parser requires an explicit CAN DLC. Many ELM327 adapters
        // default to ATD0 (DLC hidden), even with headers enabled.
        // Fail closed on ATD1 rejection instead of showing an empty RX list.
        addAll(listOf("ATE0", "ATL0", "ATS1", "ATH1", CanConsoleDlcPolicy.SHOW, "ATCAF0"))
        if (stn) {
            if (bitrate == DiagnosticRouteSelector.SW_CAN_BITRATE)
                addAll(listOf("STCMM 0", "STCSEGR 0", "STCSEGT 0"))
            val filter = clearFilter(can29Bit)
            addAll(listOf("ATCF $filter", "ATCM $filter", "STFAC"))
        }
    }

    fun restoreCommands(stn: Boolean, protocol: Int = 6, dlcWasEnabled: Boolean = true): List<String> = buildList {
        if (stn) add("ATAR")
        // Do not require ATD0 from an ELM clone that already rejected ATD1.
        if (dlcWasEnabled) add(CanConsoleDlcPolicy.HIDE)
        addAll(ElmObdSessionProfile(protocol).restoreCommands())
    }
}

object CanConsoleCapabilityPolicy {
    /**
     * A CAN TX confirmation authorizes only the session in which it opened.
     * A newly connected adapter is not authority to replay a stale dialog.
     */
    fun canConfirmPhysicalTx(
        frame: RawCanFrame?,
        pendingContextGeneration: Long,
        currentContextGeneration: Long,
        monitorAvailable: Boolean,
        canTransmit: Boolean,
        busy: Boolean
    ): Boolean = frame != null &&
        pendingContextGeneration == currentContextGeneration &&
        monitorAvailable && canTransmit && !busy &&
        SafeRawCanTransmitPolicy.allows(frame)

    fun canSubmit(
        rawCanFrame: Boolean,
        monitorAvailable: Boolean,
        canTransmit: Boolean,
        readObdAvailable: Boolean,
        inputPresent: Boolean,
        busy: Boolean
    ): Boolean {
        if (!inputPresent || busy) return false
        return if (rawCanFrame) monitorAvailable && canTransmit else readObdAvailable
    }
}
