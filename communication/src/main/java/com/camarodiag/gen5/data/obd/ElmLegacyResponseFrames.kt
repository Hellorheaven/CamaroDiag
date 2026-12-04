package com.camarodiag.gen5.data.obd

import java.util.Locale
import kotlinx.coroutines.ensureActive

data class LegacySourceObservation(val source: String, val status: String,
    val supportedPidBitmap: String?, val rawFrames: List<String>)
data class LegacySourceDiscovery(val protocol: Int, val observedProtocol: Int?,
    val rawResponse: String, val rawProtocolResponse: String,
    val sources: List<LegacySourceObservation>, val error: String? = null) {
    val verifiedSources: List<String> get() =
        if (error == null && protocol == observedProtocol)
            sources.filter { it.status == "PASSED" }.map { it.source } else emptyList()
}

/** ATH1 legacy response records. Never fall back to anonymous application
 * bytes when a recipe requires ECU source attribution. */
internal object ElmLegacyResponseFrames {
    data class Frame(val source: Int, val rawHex: String, val payload: List<Int>)

    fun checksum(protocol: Int, bytes: List<Int>): Int {
        require(protocol in 1..5 && bytes.all { it in 0..255 })
        if (protocol >= 3) return bytes.sum() and 255
        var crc = 255
        for (byte in bytes) {
            crc = crc xor byte
            repeat(8) { crc = ((crc shl 1) xor (if (crc and 128 != 0) 0x1D else 0)) and 255 }
        }
        return crc xor 255
    }

    /** Mutation recipes use an explicitly fixed route, never ELM auto mode. */
    fun fixedProtocol(raw: String): Int? {
        val values = raw.replace('>', '\n').lineSequence()
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && it != "ATDPN" }.toList()
        return values.singleOrNull()?.takeIf { it.matches(Regex("[1-5]")) }?.toInt()
    }

    fun decode(protocol: Int, command: String, raw: String): List<Frame> {
        require(protocol in 1..5 && raw.length <= 32768)
        val rows = raw.replace('>', '\n').lineSequence()
            .map { it.uppercase(Locale.ROOT).filterNot(Char::isWhitespace) }
            .filter { it.isNotEmpty() && it != command && it != "SEARCHING..." }.toList()
        if (rows.isEmpty() || rows == listOf("NODATA")) return emptyList()
        require(rows.size <= 128)
        return rows.map { line ->
            require(line.matches(Regex("(?:[0-9A-F]{2}){5,11}"))) {
                "Malformed or unattributed legacy record."
            }
            val bytes = line.chunked(2).map { it.toInt(16) }
            val source = bytes[2]
            require(source !in setOf(0, 0xF1, 0xFF))
            if (protocol >= 4) {
                require(bytes[0] and 0xC0 == 0x80 && bytes[1] == 0xF1 &&
                    bytes[0] and 0x3F == bytes.size - 4)
            } else {
                require(bytes[0] == (if (protocol == 1) 0x41 else 0x48) && bytes[1] == 0x6B)
            }
            require(checksum(protocol, bytes.dropLast(1)) == bytes.last()) { "Legacy checksum mismatch." }
            Frame(source, line, bytes.subList(3, bytes.lastIndex).toList())
        }
    }

    /** PID 00 discovery preserves all observed sources but never names an OEM ECU. */
    fun discover(protocol: Int, raw: String, rawProtocol: String): LegacySourceDiscovery {
        val observed = fixedProtocol(rawProtocol)
        if (observed != protocol) return LegacySourceDiscovery(protocol,observed,raw,rawProtocol,
            emptyList(),"PROTOCOL_UNVERIFIED")
        return try {
            val frames = decode(protocol,"0100",raw)
            val sources = frames.groupBy { it.source }.toSortedMap().map { (source,group) ->
                val payloads = group.map { it.payload }.distinct()
                val single = payloads.singleOrNull()
                val valid = single?.size == 6 && single.take(2) == listOf(0x41,0)
                val negative = group.all { it.payload.size == 3 && it.payload.take(2) == listOf(0x7F,1) &&
                    it.payload[2] != 0 }
                LegacySourceObservation(hex(source),when {
                    valid -> "PASSED"
                    negative -> "NOT_TESTED"
                    else -> "FAILED"
                },if (valid) single!!.drop(2).joinToString("",transform=::hex) else null,
                    group.map { it.rawHex })
            }
            LegacySourceDiscovery(protocol,observed,raw,rawProtocol,sources)
        } catch (_: IllegalArgumentException) {
            LegacySourceDiscovery(protocol,observed,raw,rawProtocol,emptyList(),"MALFORMED_LEGACY_FRAME")
        }
    }

    // Native port of j1979_legacy_discovery.classify_pid00. Keep the
    // strict ELM rule separate from the existing J2534-style discovery
    // view, which may consolidate identical replies.
    data class Pid00Evidence(val source: String, val status: String, val detail: String?,
        val supportedPids: List<Int>?, val hasNextPage: Boolean?, val frames: List<Frame>)

    fun validSource(source: Int): Boolean = source in 1..254 && source != 0xF1

    fun classifyPid00(frames: List<Frame>): List<Pid00Evidence> {
        require(frames.size <= 128 && frames.all { validSource(it.source) })
        return frames.groupBy { it.source }.toSortedMap().map { (source, rows) ->
            val data = rows.singleOrNull()?.payload
            when {
                data != null && data.size == 6 && data.take(2) == listOf(0x41, 0) ->
                    Pid00Evidence(hex(source), "PASSED", null,
                        (0..30).filter { data[2 + it / 8] and (0x80 shr (it % 8)) != 0 }
                            .map { it + 1 }, data.last() and 1 != 0, rows.toList())
                data != null && data.size == 3 && data.take(2) == listOf(0x7F, 1) &&
                    data[2] !in setOf(0, 0x78) ->
                    Pid00Evidence(hex(source), "NOT_TESTED", "NRC_" + hex(data[2]),
                        null, null, rows.toList())
                else -> Pid00Evidence(hex(source), "FAILED", "AMBIGUOUS_OR_INVALID_PID00",
                    null, null, rows.toList())
            }
        }
    }

    data class DiscoveryEvidence(val expectedProtocol: Int, val observedProtocol: Int?,
        val protocolName: String, val completed: Boolean, val stopReason: String?,
        val rawResponse: String?, val frames: List<Frame>, val responders: List<Pid00Evidence>,
        val stepStatus: String, val durationMs: Long) {
        val scope = "FUNCTIONAL_DISCOVERY"
        val cancelled get() = stopReason == "CANCELLED"
        val wholeVehicleCoverageVerified = false
        val observedVin: String? = null
        val requestHex = "0100"
        val notExecuted = listOf("MODE_04_CLEAR", "MODE_08_CONTROL")
    }

    /** Port of j1979_legacy_discovery.discover, independent of the UI.
     * Exchange and protocol confirmation are injected; no implicit ECU selection. */
    suspend fun discoverEvidence(protocol: Int,
        exchange: suspend (String, Long) -> String,
        protocolCheck: suspend () -> Int?,
        budgetMs: Long = 15000,
        clock: () -> Long = { System.nanoTime() / 1000000 },
        current: () -> Boolean = { true }): DiscoveryEvidence {
        require(protocol in 1..5 && budgetMs in 1..600000)
        val names = listOf("SAE J1850 PWM", "SAE J1850 VPW", "ISO 9141-2",
            "ISO 14230-4 slow init", "ISO 14230-4 fast init")
        val start = clock()
        var raw: String? = null
        var frames = emptyList<Frame>()
        var responders = emptyList<Pid00Evidence>()
        var actual: Int? = null
        var stop: String? = null
        fun interrupted(): String? = when {
            !current() -> "CANCELLED"
            clock() - start >= budgetMs -> "BUDGET_EXHAUSTED"
            else -> null
        }
        try {
            stop = interrupted()
            if (stop == null) {
                raw = exchange("0100", minOf(budgetMs, 4000L))
                stop = interrupted()
                if (stop == null) {
                    frames = decode(protocol, "0100", raw)
                    if (frames.isEmpty()) stop = "NO_RESPONSE"
                    else {
                        val candidate = protocolCheck()
                        stop = interrupted()
                        if (stop == null) {
                            if (candidate != protocol) stop = "PROTOCOL_MISMATCH"
                            else {
                                actual = candidate
                                responders = classifyPid00(frames)
                                if (responders.none { it.status == "PASSED" }) stop = "NO_VERIFIED_SOURCE"
                            }
                        }
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Preserve structured coroutine cancellation; explicit current()
            // cancellation above returns the historical interrupted receipt.
            throw e
        } catch (_: IllegalArgumentException) {
            stop = "INVALID_RESPONSE_OR_PROTOCOL"
        } catch (_: java.io.IOException) {
            stop = "TRANSPORT_ERROR"
        } catch (_: IllegalStateException) {
            stop = "TRANSPORT_ERROR"
        }
        val status = when (stop) {
            null -> "PASSED"
            "NO_RESPONSE", "NO_VERIFIED_SOURCE", "CANCELLED", "BUDGET_EXHAUSTED" -> "NOT_TESTED"
            else -> "FAILED"
        }
        return DiscoveryEvidence(protocol, actual, names[protocol-1], stop == null, stop,
            raw, frames, responders, status, (clock()-start).coerceAtLeast(0))
    }

    /** Native counterpart of Python LegacyElmSerial. The transport adapter
     * owns the actual serial device; this class owns the dedicated session.
     * Callbacks must honor the supplied remaining timeout. */
    interface SerialWire {
        suspend fun resetInput()
        suspend fun write(bytes: ByteArray, timeoutMs: Long): Int
        // -1 denotes no byte before this bounded read returns.
        suspend fun readByte(timeoutMs: Long): Int
        fun close()
    }

    class SerialSession(private val wire: SerialWire, val protocol: Int, val baud: Int,
        val headered: Boolean = false, private val clock: () -> Long = { System.nanoTime()/1000000 },
        private val current: () -> Boolean = { true }): AutoCloseable {
        private var used = false
        private var ready = false
        private var closed = false
        init {
            require(protocol in 1..5 && baud in setOf(9600,19200,38400,57600,115200,230400))
        }
        private suspend fun active() {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!current()) throw kotlinx.coroutines.CancellationException("Legacy context ended")
        }
        private suspend fun command(request: String, timeoutMs: Long): String {
            check(!closed)
            require(request.matches(Regex("[A-Z0-9]{1,32}")) && timeoutMs in 1..4000)
            val start=clock()
            suspend fun remaining(): Long {
                active()
                val left=timeoutMs-(clock()-start)
                if(left<=0)throw java.io.IOException("ELM prompt timeout")
                return left
            }
            try {
                val outgoing=(request+"\r").toByteArray(Charsets.US_ASCII)
                if(wire.write(outgoing,minOf(remaining(),1000))!=outgoing.size)
                    throw java.io.IOException("Incomplete ELM write")
                val response=StringBuilder()
                while(true) {
                    val byte=wire.readByte(minOf(remaining(),100))
                    remaining()
                    if(byte == -1)continue
                    if(byte == 62)return response.toString()
                    if(byte !in 32..126 && byte !in setOf(9,10,13))
                        throw java.io.IOException("Non-ASCII ELM response")
                    if(response.length>=32768)throw java.io.IOException("ELM response exceeds bound")
                    response.append(byte.toChar())
                }
            } catch(e:Throwable) {
                ready=false
                throw e
            }
        }
        suspend fun configure() {
            check(!used&&!closed)
            used=true
            try {
                active()
                wire.resetInput()
                val banner=command("ATZ",4000)
                require(Regex("ELM|STN|OBDLINK",RegexOption.IGNORE_CASE).containsMatchIn(banner)) {
                    "Unrecognized ELM-compatible adapter reset"
                }
                val config=mutableListOf("ATE0","ATL0","ATS1",if(headered)"ATH1" else "ATH0","ATSP$protocol")
                if(headered)config += "ATSH"+when(protocol){1->"616AF1";4,5->"C033F1";else->"686AF1"}
                for(request in config){
                    val lines=command(request,2000).lineSequence().map{it.trim().uppercase(Locale.ROOT)}
                        .filter{it.isNotEmpty()&&it!=request}.toList()
                    require(lines==listOf("OK")){"Adapter rejected configuration: $request"}
                }
                ready=true
            }catch(e:Throwable){
                try{close()}catch(closeError:Throwable){e.addSuppressed(closeError)}
                throw e
            }
        }
        suspend fun exchange(request:String,timeoutMs:Long):String {
            require(ready&&ElmJ1979LegacyRead.allowsRead(request)&&timeoutMs in 1..4000)
            return command(request,timeoutMs)
        }
        suspend fun observedProtocol(timeoutMs:Long=2000):Int {
            check(ready)
            require(timeoutMs in 1..2000)
            val reply=command("ATDPN",timeoutMs)
            if(fixedProtocol(reply)!=protocol){
                ready=false
                throw IllegalArgumentException("Adapter did not confirm the selected fixed protocol")
            }
            return protocol
        }
        override fun close(){
            if(closed)return
            closed=true
            ready=false
            wire.close()
        }
    }

    fun hex(value: Int) = "%02X".format(Locale.ROOT, value)
    fun dtcs(mode: Int, frames: List<List<Int>>): List<String>? {
        require(mode in setOf(3, 7, 10))
        if (frames.isEmpty() || frames.any { it.size != 7 || it[0] != mode + 0x40 }) return null
        return frames.flatMap { row ->
            row.drop(1).chunked(2).mapNotNull { pair ->
                val word = (pair[0] shl 8) or pair[1]
                if (word == 0) null else "PCBU"[word ushr 14].toString() +
                    ((word ushr 12) and 3) + "%03X".format(Locale.ROOT, word and 0xFFF)
            }
        }.distinct()
    }
}
