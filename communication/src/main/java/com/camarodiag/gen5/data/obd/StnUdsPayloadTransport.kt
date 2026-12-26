package com.camarodiag.gen5.data.obd

import com.camarodiag.gen5.domain.model.DiagnosticWireEvidence
import com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * UDS payload transport for documented STN/OBDLink adapters using STPX.
 *
 * STPX and STCSEGR/STCSEGT are implemented by the adapter firmware: it performs ISO-TP
 * segmentation and reassembly internally. This is deliberately not exposed as raw CAN.
 */
class StnUdsPayloadTransport(
    private val requestCanId: Int,
    private val responseCanId: Int,
    private val protocolNumber: Int = 33,
    private val sendCommand: suspend (String, Long) -> String
) : UdsPayloadTransport {
    private val mutex = Mutex()
    private var configured = false

    init {
        val extended = protocolNumber in setOf(34, 36, 64)
        val maxId = if (extended) 0x1FFFFFFF else 0x7FF
        require(requestCanId in 0..maxId && responseCanId in 0..maxId && requestCanId != responseCanId)
        require(protocolNumber in setOf(33, 34, 35, 36, 63, 64)) {
            "STN protocol must be 33/34 (HS-CAN 500 kbit/s), 35/36 (HS-CAN 250 kbit/s), or 63/64 (SW-CAN 33.3 kbit/s)."
        }
        require(extended == (requestCanId > 0x7FF && responseCanId > 0x7FF)) {
            "CAN identifier format does not match the selected STN protocol."
        }
    }

    override suspend fun exchange(payload: ByteArray, timeoutMs: Long): ByteArray {
        require(ReadOnlyUdsPayloadPolicy.allowsUnscopedExchange(payload)) {
            "Generic STN UDS exchange is read-only; state-changing services require the qualified operator route."
        }
        return exchangeInternal(payload, timeoutMs, observation = false)
    }

    /** Internal state-changing route; callers must supply the live operator-consent guard. */
    internal suspend fun exchangeOperator(
        payload: ByteArray,
        timeoutMs: Long,
        approval: EcuWriteConsentFlow.Approval,
        isOperatorContextCurrent: () -> Boolean
    ): ByteArray {
        require(payload.isNotEmpty() && payload.size <= 4095)
        return exchangeInternal(
            payload, timeoutMs, observation = false,
            beforeTransmit = {
                EcuWriteConsentFlow.requireCurrentForTransmit(approval, isOperatorContextCurrent)
            }
        )
    }

    override suspend fun observeRead(payload: ByteArray, timeoutMs: Long): ByteArray {
        require((payload.size == 3 && payload[0] == 0x22.toByte()) || isMileageContextRead(payload))
        return exchangeInternal(payload, timeoutMs, observation = true)
    }

    override val supportsE39CalibrationRead = requestCanId==0x7E0 && responseCanId==0x7E8 && protocolNumber==33
    override suspend fun observeE39CalibrationRead(payload: ByteArray, expectedVin: String, timeoutMs: Long): ByteArray {
        require(supportsE39CalibrationRead && E39CalibrationReadTrace.matchesRequest(payload))
        return exchangeInternal(payload, timeoutMs, observation = true)
    }

    override val supportsE39BootPartRead get() = supportsE39CalibrationRead
    override suspend fun observeE39BootPartRead(expectedVin:String,timeoutMs:Long):ByteArray {
        require(supportsE39BootPartRead && expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        return exchangeInternal(E39BootProgrammingTrace.bootPartRequest(),timeoutMs,observation=true)
    }

    private suspend fun exchangeInternal(
        payload: ByteArray,
        timeoutMs: Long,
        observation: Boolean,
        beforeTransmit: (() -> Unit)? = null
    ): ByteArray = mutex.withLock {
        require(payload.isNotEmpty() && payload.size <= 4095)
        val deadline = if (observation) DiagnosticReadDeadline(timeoutMs) else null
        suspend fun commandWithinBudget(command: String, timeout: Long): String =
            sendCommand(command, deadline?.remainingMs() ?: timeout)
        ensureConfigured(timeoutMs, ::commandWithinBudget)
        val remaining = deadline?.remainingMs() ?: timeoutMs
        val command = "STPX h:${formatId(requestCanId)}, d:${payload.toHex()}, t:${remaining.coerceIn(1L, 65535L)}, r:1"
        beforeTransmit?.invoke()
        val output = sendCommand(command, remaining)
        var response = try {
            parseResponse(output, responseCanId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val cause = if (observation)
                DiagnosticWireRejectedException(DiagnosticWireEvidence.capture("STN", output), e)
            else e
            throw ObdUdsResponseUncorrelatedException(
                "STN response could not be correlated to the selected ECU and ISO-TP exchange.", cause
            )
        }
        // The bounded mileage pass must stop on unresolved pending rather
        // than start an additional unbounded STMA exchange. Preserve the PDU.
        if (observation) return@withLock response
        if (!isMatchingUdsService(response, payload[0])) {
            throw ObdUdsResponseUncorrelatedException(
                "STN received a response to a different UDS service."
            )
        }
        var pendingCount = 0
        while (isResponsePending(response, payload[0])) {
            if (++pendingCount > 5) {
                throw ObdUdsResponsePendingException("STN UDS ResponsePending limit exceeded.")
            }
            val monitor = try {
                sendCommand("STMA 1", maxOf(timeoutMs, 10_000L))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw ObdUdsResponsePendingException(
                    "STN could not resolve the pending UDS response.", error
                )
            }
            response = try {
                parseResponse(monitor, responseCanId)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw ObdUdsResponsePendingException(
                    "STN returned an invalid response while the ECU request was still pending.", error
                )
            }
            if (!isMatchingUdsService(response, payload[0])) {
                throw ObdUdsResponsePendingException(
                    "STN received a response to a different UDS request while the original request was pending."
                )
            }
        }
        response
    }

    override suspend fun sendOnly(payload: ByteArray, timeoutMs: Long) = mutex.withLock {
        require(payload.contentEquals(byteArrayOf(0x3E, 0x80.toByte()))) {
            "STN send-only is reserved for suppressed TesterPresent; ECU mutations require the qualified operator route."
        }
        ensureConfigured(timeoutMs)
        val command = "STPX h:${formatId(requestCanId)}, d:${payload.toHex()}, t:${timeoutMs.coerceIn(1L, 65535L)}, r:0"
        val result = sendCommand(command, timeoutMs)
        check(CanConsoleAdapterRestorationPolicy.accepted(result)) {
            "STN did not acknowledge the UDS no-response transmission: $result"
        }
    }

    private suspend fun ensureConfigured(timeoutMs: Long, command: suspend (String, Long) -> String = sendCommand) {
        if (configured) return
        val firmware = command("STI", timeoutMs)
        val hardware = command("STDI", timeoutMs)
        // STPX/ISO-TP is a family feature, not an MX+-only feature.
        // Detect documented OBDLink models by complete token so e.g. an
        // "OBDLink MX+ clone" cannot be mistaken for an unrelated model.
        // These identifiers are sufficient for the diagnostic transport only;
        // an adapter string can NEVER authorize ECU erasure/programming.
        val model = hardwareModel(hardware)
        require(firmware.contains("STN", true) && model != null) {
            "An identified OBDLink STN adapter is required for STPX diagnostics. Detected: $hardware / $firmware"
        }
        // Only the MX / MX+ families expose GM single-wire CAN in the
        // published manufacturer compatibility matrix. EX has Ford MS-CAN,
        // which is a different bus and must not be confused with GM SW-CAN.
        if (protocolNumber == 63 || protocolNumber == 64) {
            require(model == "MX+" || model == "MX") {
                "GM SW-CAN cannot be selected on OBDLink $model; use supported hardware."
            }
        }
        requireOk(command("STP $protocolNumber", timeoutMs), "select CAN protocol")
        requireOk(command("ATH1", timeoutMs), "enable CAN headers")
        requireOk(command("ATS1", timeoutMs), "enable separated output")
        requireOk(command("ATD0", timeoutMs), "disable DLC output")
        requireOk(command("STCAF 0", timeoutMs), "select normal CAN addressing")
        requireOk(command("STCSEGR 1", timeoutMs), "enable ISO-TP receive reassembly")
        requireOk(command("STCSEGT 1", timeoutMs), "enable ISO-TP transmit segmentation")
        requireOk(
            command("STCFCPA ${formatId(requestCanId)}, ${formatId(responseCanId)}", timeoutMs),
            "configure ISO-TP flow-control address pair"
        )
        requireOk(command("ATCRA ${formatId(responseCanId)}", timeoutMs), "filter ECU response CAN ID")
        configured = true
    }

    companion object {
        /** Only a complete STDI model/revision is accepted, never a Bluetooth name. */
        internal fun hardwareModel(hardware: String): String? {
            val pattern = Regex("""(?i)^OBDLink\s+(MX\+|MX|EX|CX|LX|SX)(?:\s+r[0-9]+(?:\.[0-9]+)*)?$""")
            return hardware.lineSequence().mapNotNull { pattern.matchEntire(it.trim()) }
                .firstOrNull()?.groupValues?.get(1)?.uppercase(Locale.ROOT)
        }
    }

    private fun requireOk(response: String, operation: String) {
        require(CanConsoleAdapterRestorationPolicy.accepted(response)) {
            "STN adapter failed to $operation: $response"
        }
    }

    private fun isMatchingUdsService(response: ByteArray, requestedService: Byte): Boolean {
        val requestSid = requestedService.toInt() and 0xFF
        val positiveSid = (requestSid + 0x40) and 0xFF
        return (response.isNotEmpty() && (response[0].toInt() and 0xFF) == positiveSid) ||
            (response.size == 3 && (response[0].toInt() and 0xFF) == 0x7F &&
                response[1] == requestedService)
    }

    private fun isResponsePending(response: ByteArray, requestedService: Byte): Boolean =
        response.size == 3 &&
            (response[0].toInt() and 0xFF) == 0x7F &&
            (response[1] == requestedService) &&
            (response[2].toInt() and 0xFF) == 0x78

    /**
     * Parse an STN ISO-TP payload, not raw CAN frames.
     * ATH1 is enabled during configuration: accept ONLY matching responder IDs,
     * including continuations of long STPX responses. Never take two-byte
     * fragments from command echoes, other ECUs, or adapter status lines.
     */
    private fun parseResponse(output: String, expectedCanId: Int): ByteArray {
        // A terminal adapter failure invalidates the entire exchange, even
        // if earlier bytes look like a complete positive response.
        val errors = listOf("NO DATA", "CAN ERROR", "BUS ERROR", "BUFFER FULL",
            "STOPPED", "UNABLE TO CONNECT", "RX ERROR", "DATA ERROR", "LV RESET")
        require(output.lineSequence().none { line ->
            val clean = line.trim()
            clean.contains('?') || errors.any { clean.contains(it, ignoreCase = true) }
        }) { "STN adapter reported a failed diagnostic exchange." }
        val buffer = ArrayList<Byte>()
        var accepting = false
        var matched = false
        var terminal = false
        val headerWidth = if (protocolNumber in setOf(34, 36, 64)) 8 else 3
        for (line in output.replace('\r', '\n').replace(">", "\n>\n").lines()) {
            val tokens = line.trim().split(Regex("\\s+")).filter(String::isNotBlank)
            if (tokens.isEmpty()) continue
            if (tokens.size == 1 && (tokens[0] == ">" || tokens[0].equals("OK", true))) {
                terminal = terminal || matched || tokens[0] == ">"
                accepting = false
                continue
            }
            check(!terminal) { "Unexpected STN data after terminal response." }
            val normalizedFirst = tokens.first().removePrefix("0x").removePrefix("0X")
            val hasHeader = normalizedFirst.length == headerWidth &&
                normalizedFirst.all { it.digitToIntOrNull(16) != null }
            if (hasHeader) {
                val id = normalizedFirst.toLong(16)
                val maxId = if (headerWidth == 8) 0x1FFFFFFFL else 0x7FFL
                check(id in 0L..maxId) { "Invalid CAN identifier in STN diagnostic response." }
                accepting = id == expectedCanId.toLong()
                if (!accepting) continue
                matched = true
            } else if (!accepting) {
                continue
            }
            val data = if (hasHeader) tokens.drop(1) else tokens
            if (data.isEmpty()) continue
            // End a payload on adapter messages; never parse arbitrary hex-like
            // fragments mixed with a status/error or a new command echo.
            if (data.any { token ->
                token.length % 2 != 0 || token.isEmpty() ||
                    token.any { it.digitToIntOrNull(16) == null }
            }) {
                check(!matched) { "Malformed continuation in STN diagnostic response." }
                accepting = false
                continue
            }
            for (token in data) {
                for (offset in token.indices step 2) {
                    check(buffer.size < 4095) { "Oversize ISO-TP payload from STN adapter." }
                    buffer.add(token.substring(offset, offset + 2).toInt(16).toByte())
                }
            }
        }
        require(matched && buffer.isNotEmpty()) {
            "No complete UDS payload for CAN ID " + formatId(expectedCanId)
        }
        return buffer.toByteArray()
    }

    private fun formatId(id: Int): String =
        if (id > 0x7FF) id.toString(16).uppercase(Locale.ROOT).padStart(8, '0')
        else id.toString(16).uppercase(Locale.ROOT).padStart(3, '0')

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02X".format(Locale.ROOT, it.toInt() and 0xFF) }
}
