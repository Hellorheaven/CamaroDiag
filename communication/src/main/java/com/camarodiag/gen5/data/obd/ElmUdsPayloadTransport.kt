package com.camarodiag.gen5.data.obd

import com.camarodiag.gen5.domain.model.DiagnosticWireEvidence
import com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException

import java.util.Locale
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Normal-addressed Classical ISO-TP, with ELM CAF0 and automatic receive flow
 * control. Only single-frame read requests are implemented; the adapter sends
 * flow control for multi-frame replies. No write/programming capability implied.
 */
internal class ElmUdsPayloadTransport(
    private val requestCanId: Int,
    private val responseCanId: Int,
    private val protocolNumber: Int,
    private val send: suspend (String, Long) -> String
) : UdsPayloadTransport {
    private val mutex = Mutex()
    private val extended = protocolNumber in setOf(34, 36)
    private val elmProtocol = DiagnosticRouteSelector.elmCanProtocol(extended,
        if (protocolNumber in setOf(35, 36)) 250_000 else 500_000)
    private var configured = false

    init {
        require(protocolNumber in setOf(33, 34, 35, 36))
        val max = if (extended) 0x1FFFFFFF else 0x7FF
        require(requestCanId in 0..max && responseCanId in 0..max &&
            requestCanId != responseCanId)
    }

    private fun id(value: Int) = value.toString(16).uppercase(Locale.ROOT)
        .padStart(if (extended) 8 else 3, '0')

    override suspend fun exchange(payload: ByteArray, timeoutMs: Long): ByteArray =
        exchangeInternal(payload, timeoutMs, observation = false)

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

    private suspend fun exchangeInternal(payload: ByteArray, timeoutMs: Long, observation: Boolean): ByteArray = mutex.withLock {
        require(payload.size in 2..7 && ((payload[0].toInt() and 255) in setOf(0x19, 0x22) ||
            isMileageContextRead(payload) || isGmlanIdentityRead(payload) ||
            (observation && supportsE39CalibrationRead && E39CalibrationReadTrace.matchesRequest(payload)) ||
            (observation && supportsE39BootPartRead && E39BootProgrammingTrace.matchesBootPartRequest(payload)))) {
            "ELM UDS supports single-frame diagnostic read requests only."
        }
        val deadline = if (observation) DiagnosticReadDeadline(timeoutMs) else null
        suspend fun commandWithinBudget(command: String): String =
            send(command, deadline?.remainingMs() ?: timeoutMs)
        if (!configured) {
            // ELM327 AT command reference: CAF0 does not disable CFC1.
            // Explicit FC mode 1 is needed for manufacturer physical ID pairs.
            for (command in listOf("ATSP$elmProtocol", "ATH1", "ATS1", "ATD0",
                "ATCAF0", "ATSH ${id(requestCanId)}", "ATCRA ${id(responseCanId)}",
                "ATFCSH ${id(requestCanId)}", "ATFCSD 30 00 00", "ATFCSM1", "ATCFC1")) {
                check(CanConsoleAdapterRestorationPolicy.accepted(commandWithinBudget(command))) {
                    "ELM adapter rejected diagnostic configuration: $command"
                }
            }
            // An acknowledged ATSP is not evidence that the controller
            // switched networks. Verify the selected profile before the
            // first diagnostic payload, including on trial-command clones.
            check(CanMonitorProtocolPolicy.verifiedElmProtocol(elmProtocol.toInt(), commandWithinBudget("ATDPN"))) {
                "ELM diagnostic protocol does not match the selected network."
            }
            configured = true
        }
        val frame = byteArrayOf(payload.size.toByte()) + payload
        val command = frame.joinToString("") { "%02X".format(Locale.ROOT, it.toInt() and 255) }
        val output = commandWithinBudget(command)
        val response = try {
            decode(output, responseCanId, extended)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val cause = if (observation)
                DiagnosticWireRejectedException(DiagnosticWireEvidence.capture("ELM", output), e)
            else e
            throw ObdUdsResponseUncorrelatedException(
                "ELM response could not be correlated to the selected ECU and ISO-TP exchange.", cause
            )
        }
        // A complete, physically scoped ISO-TP PDU can be invalid at the
        // application level. The mileage observer must see those exact bytes,
        // including terminal pending; it stops rather than replaying a request.
        if (observation) return@withLock response
        val sid = payload[0].toInt() and 255
        check(response.isNotEmpty() &&
            ((response[0].toInt() and 255) == sid + 0x40 ||
             (response.size == 3 && response[0] == 0x7F.toByte() && response[1] == payload[0]))) {
            throw ObdUdsResponseUncorrelatedException(
                "ELM UDS response does not match the requested service."
            )
        }
        // Older ELM variants cannot reliably continue waiting after a prompt.
        // Return no invented positive response and never replay the request.
        if (response.size == 3 && response[0] == 0x7F.toByte() &&
            response[1] == payload[0] && (response[2].toInt() and 0xFF) == 0x78) {
            throw ObdUdsResponsePendingException(
                "ECU response pending; this ELM transport cannot safely continue the exchange."
            )
        }
        response
    }

    override suspend fun sendOnly(payload: ByteArray, timeoutMs: Long) {
        error("ELM diagnostic read transport does not support send-only services.")
    }

    companion object {
        /** Reject truncated, duplicate and out-of-order ISO-TP messages. */
        internal fun decode(output: String, responder: Int, extended: Boolean): ByteArray {
            val bytes = ArrayList<Byte>()
            var expected = 0
            var seq = 1
            var complete = false
            val width = if (extended) 8 else 3
            var terminal = false
            for (line in output.replace('\r', '\n').replace(">", "\n>\n").lines()) {
                val clean = line.trim()
                if (clean.isEmpty()) continue
                if (clean == ">") {
                    terminal = true
                    continue
                }
                check(!terminal) { "Unexpected ELM data after terminal response." }
                check(!CanConsoleAdapterReplyPolicy.isFailure(clean) &&
                    !listOf("LV RESET", "FB ERROR").any { clean.contains(it, true) }) {
                    "ELM diagnostic exchange failed: $clean"
                }
                if (clean.startsWith("FC:", true)) continue
                val tokens = clean.split(Regex("\\s+"))
                val headerCount = if (extended && tokens.take(4).size == 4 &&
                    tokens.take(4).all { it.length == 2 && it.all { c -> c.digitToIntOrNull(16) != null } }) 4 else 1
                val header = tokens.take(headerCount).joinToString("")
                val expectedHeader = responder.toString(16).uppercase(Locale.ROOT).padStart(width, '0')
                val data = when {
                    // Some ELM clones ignore ATS1 and return contiguous hex.
                    // Accept only an explicit, exact selected CAN header.
                    tokens.size == 1 && clean.startsWith(expectedHeader, ignoreCase = true) -> {
                        val body = clean.drop(width)
                        check(body.length in 2..16 && body.length % 2 == 0) {
                            "Malformed compact ELM frame from selected ECU."
                        }
                        body.chunked(2)
                    }
                    header.length == width && header.equals(expectedHeader, ignoreCase = true) -> {
                        val tail = tokens.drop(headerCount)
                        if (tail.size == 1 && tail.single().length > 2) {
                            val body = tail.single()
                            check(body.length in 2..16 && body.length % 2 == 0) {
                                "Malformed compact ELM payload from selected ECU."
                            }
                            body.chunked(2)
                        } else tail
                    }
                    else -> continue
                }
                check(data.size in 1..8 && data.all { it.length == 2 && it.all { c -> c.digitToIntOrNull(16) != null } }) {
                    "Malformed ELM CAN frame from selected ECU."
                }
                val raw = data.map { it.toInt(16) }
                check(!complete) { "Multiple ISO-TP responses from selected ECU." }
                when (raw[0] ushr 4) {
                    0 -> {
                        check(expected == 0)
                        expected = raw[0] and 15
                        check(expected in 1..7 && raw.size >= expected + 1)
                        bytes.addAll(raw.drop(1).take(expected).map(Int::toByte))
                    }
                    1 -> {
                        check(expected == 0 && raw.size == 8)
                        expected = ((raw[0] and 15) shl 8) or raw[1]
                        check(expected in 8..4095)
                        bytes.addAll(raw.drop(2).map(Int::toByte))
                    }
                    2 -> {
                        check(expected > bytes.size && expected > 7 && (raw[0] and 15) == seq)
                        val remaining = expected - bytes.size
                        check(raw.size >= minOf(remaining, 7) + 1)
                        bytes.addAll(raw.drop(1).take(remaining).map(Int::toByte))
                        seq = (seq + 1) and 15
                    }
                    else -> error("Unexpected ISO-TP frame from selected ECU.")
                }
                complete = expected > 0 && bytes.size == expected
            }
            check(complete) { "No complete ISO-TP response from selected ECU." }
            return bytes.toByteArray()
        }

        fun restoreCommandsFor(protocol: Int): List<String> =
            listOf("ATFCSM0", "ATCRA", "ATCFC1", "ATD0") +
                ElmObdSessionProfile(protocol).restoreCommands()

        val restoreCommands = restoreCommandsFor(6)
    }
}
