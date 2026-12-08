package com.camarodiag.gen5.data.obd

/**
 * A deliberately narrow command accepted by CamaroDiag's live CAN console.
 *
 * Only standard, read-only OBD-II requests are admitted. This policy does not
 * accept CAN identifiers, arbitrary payload bytes, UDS write services or ELM
 * adapter commands.
 */
data class SafeObdRequest(
    val service: Int,
    val parameter: Int?,
    val elmCommand: String
)

object SafeObdRequestPolicy {
    // A complete ECU-looking data line does not override a physical adapter
    // failure reported elsewhere in the same ELM/STN command response.
    private val adapterFailureMarkers = Regex(
        """\b(CAN ERROR|BUS ERROR|BUFFER FULL|NO DATA|UNABLE TO CONNECT|STOPPED|ERROR)\b""",
        RegexOption.IGNORE_CASE
    )

    internal fun hasDiagnosticAdapterFailure(response: String): Boolean =
        response.lineSequence().any { line ->
            line.contains('?') || adapterFailureMarkers.containsMatchIn(line)
        }

    // Accepted commands are tiny; reject oversized text before allocating token lists.
    private const val MAX_INPUT_LENGTH = 32

    // Derive read-only Mode 01 admission from the same native definitions
    // used for decoding. A defined width is not proof of vehicle support.
    // Unknown PIDs remain available in the separate raw diagnostic workflows.
    private val allowedParametersByService = mapOf(
        0x01 to (0..255).filter { expectedMode01DataBytes(it) != null }.toSet(),
        0x09 to (setOf(0x02, 0x04, 0x06, 0x08, 0x0A, 0x0B, 0x0D, 0x0F, 0x10, 0x11, 0x12) +
            (0..0xE0 step 0x20))
    )
    // Standard diagnostic trouble-code retrieval modes; these have no PID parameter.
    private val parameterlessReadOnlyServices = setOf(0x03, 0x07, 0x0A)

    /**
     * Accepts one whitelisted read-only request: a service/PID pair such as "010C"
     * or "01 0C", or a parameterless DTC read such as "03", "07" or "0A".
     * Explicit byte prefixes are supported; extra tokens and misplaced prefixes are rejected.
     */
    fun parse(input: String): SafeObdRequest? {
        if (input.length > MAX_INPUT_LENGTH) return null
        val tokens = input.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        val compact = when (tokens.size) {
            1 -> {
                val token = tokens[0]
                when {
                    normalizeHexToken(token, 2) != null -> normalizeHexToken(token, 2)!!
                    normalizeHexToken(token, 4) != null -> normalizeHexToken(token, 4)!!
                    else -> return null
                }
            }
            2 -> {
                val service = normalizeHexToken(tokens[0], 2) ?: return null
                val parameter = normalizeHexToken(tokens[1], 2) ?: return null
                service + parameter
            }
            else -> return null
        }.uppercase()

        val service = compact.substring(0, 2).toIntOrNull(16) ?: return null
        if (service in parameterlessReadOnlyServices) {
            if (compact.length != 2) return null
            return SafeObdRequest(service, null, compact)
        }
        if (compact.length != 4) return null

        val parameter = compact.substring(2, 4).toIntOrNull(16) ?: return null
        if (parameter !in allowedParametersByService[service].orEmpty()) return null

        return SafeObdRequest(service, parameter, compact)
    }

    /**
     * Exact SAE J1979 Mode 01 lengths for the currently whitelisted commands.
     * A short RPM/MAF reading is no more reliable than a malformed ethanol value.
     * This is a check on the returned bytes, not a claim that the ECU supports the PID.
     */
    /** J1979 fuel-trim PIDs may return A alone or A+B. Do not truncate
     * the second encoded bank or assume its attribution without PID 1D. */
    internal fun validMode01DataWidth(pid: Int, count: Int): Boolean =
        if (pid in 0x06..0x09 || pid in 0x55..0x58) count in 1..2
        else expectedMode01DataBytes(pid) == count

    /** Shared response-width admission across ELM/STN and physical J2534.
     * Unknown PIDs may be retained as raw observations, never as decoded signals. */
    fun acceptsMode01DataWidth(pid:Int,count:Int):Boolean =
        pid in 0..255 && count in 1..4093 &&
            (expectedMode01DataBytes(pid)==null && !ObdJ1979OperatingContext.isTrim(pid) ||
                validMode01DataWidth(pid,count))

    /** Validate every implemented part of a Mode 01 data record.
     * Unknown definitions may remain raw; an empty decoded list is valid
     * when no sensors are supported. Neither case proves ECU support.
     */
    fun acceptsMode01Data(pid: Int, data: List<Int>): Boolean =
        acceptsMode01DataWidth(pid,data.size) && data.all { it in 0..255 } &&
            // Page E0 is terminal: its continuation bit would address PID 0x100.
            (pid!=0xE0 || data.last() and 1 == 0) &&
            // Configuration records must satisfy the same scaling contract
            // as contextual measurements, not merely the response width.
            (!ObdJ1979ScalingContext.isConfiguration(pid) ||
                ObdJ1979ScalingContext.validConfiguration(pid,data)) &&
            // PID 41 has its own drive-cycle layout. A missing PID 01
            // baseline leaves support unknown; it is not a malformed PID 41.
            (pid!=0x41 || ObdJ1979OperatingContext.decodeCycle(data,null)!=null) &&
            (pid!=0x01 || ObdJ1979OperatingContext.validReadiness(data)) &&
            (ObdJ1979MultiSignal.width(pid)==null || ObdJ1979MultiSignal.decodeData(pid,data)!=null) &&
            (ObdJ1979Status.width(pid)==null || ObdJ1979Status.decodeData(pid,data)!=null)

    internal fun expectedMode01DataBytes(pid: Int): Int? = when (pid) {
        0x00, 0x20, 0x40, 0x60, 0x80, 0xA0, 0xC0, 0xE0, 0x01, 0x41, 0x4F, 0x50, 0xA6 -> 4
        0x0C, 0x10, 0x14, 0x15, 0x16, 0x17, 0x1F, 0x42, 0x43, 0x44,
        0x21, 0x22, 0x23, 0x31, 0x32, 0x3C, 0x3D, 0x3E, 0x3F,
        0x4D, 0x4E, 0x53, 0x54, 0x59, 0x5D, 0x5E, 0x63 -> 2
        0x24, 0x25, 0x28, 0x29, 0x34, 0x35, 0x38, 0x39 -> 4
        0x1D, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F,
        0x11, 0x45, 0x46, 0x47, 0x48, 0x49, 0x4A, 0x4B, 0x4C, 0x52,
        0x55, 0x56, 0x57, 0x58, 0x5B,
        0x13, 0x2C, 0x2D, 0x2E, 0x2F, 0x30, 0x33, 0x5A, 0x5C, 0x61, 0x62 -> 1
        else -> ObdJ1979MultiSignal.width(pid) ?: ObdJ1979Status.width(pid)
    }

    /**
     * A command echo, adapter banner, or UDS negative response is never proof
     * of a successful physical read. Works with spaced and compact ELM/J2534
     * payloads, optionally prefixed by a supported CAN responder header.
     */
    fun hasPositiveResponse(request: SafeObdRequest, response: String,
        expectedResponder: String? = null): Boolean {
        if (parse(request.elmCommand) != request || hasDiagnosticAdapterFailure(response)) return false
        if (request.service in setOf(0x03,0x07,0x0A) &&
            (ObdNumberedDtcRecords.hasPhysicalHeaders(response) ||
                ObdNumberedIdentityFrames.hasSegmentedPhysical(response))) {
            val service = request.service + 0x40
            val groups = ObdNumberedDtcRecords.parsePhysicalByResponder(response,service) ?: return false
            val scoped = if (expectedResponder == null) groups else
                groups.filterKeys { it.equals(expectedResponder,ignoreCase = true) }
            return scoped.isNotEmpty() && scoped.values.all { pdu ->
                pdu != null && ObdNumberedDtcRecords.validPositive(pdu,service)
            }
        }
        if (request.service in setOf(0x03, 0x07, 0x0A) && ':' in response) {
            if (expectedResponder != null) return false
            val records = ObdNumberedDtcRecords.parse(response) ?: return false
            val positiveService = request.service + 0x40
            val positive = records.filter { it.firstOrNull() == positiveService }
            return positive.isNotEmpty() && positive.all {
                ObdNumberedDtcRecords.validPositive(it, positiveService)
            }
        }
        // A segmented CAN reply must be reassembled by actual responder,
        // never accepted by a plausible prefix or by borrowing another ECU's CF.
        if (request.service in setOf(0x01,0x09) &&
            ObdNumberedIdentityFrames.hasSegmentedPhysical(response)) {
            val clean = response.lineSequence().filterNot {
                it.trim().removeSuffix(">").filterNot(Char::isWhitespace)
                    .equals(request.elmCommand,ignoreCase = true)
            }.joinToString("\n")
            val groups = ObdNumberedIdentityFrames.parsePhysicalByResponder(clean) ?: return false
            val scoped = if (expectedResponder == null) groups else
                groups.filterKeys { it.equals(expectedResponder,ignoreCase = true) }
            val valid = scoped.values.map { rows ->
                rows?.takeIf { it.isNotEmpty() &&
                    (request.service != 9 || it.map { row -> row.bytes }.distinct().size == 1) &&
                    it.all { row ->
                        row.bytes.firstOrNull() == request.service + 0x40 &&
                            row.bytes.getOrNull(1) == request.parameter &&
                            hasPositiveResponse(request,row.bytes.joinToString("") {
                                "%02X".format(java.util.Locale.ROOT,it)
                            })
                    }
                }
            }
            // An unscoped VIN identifies one vehicle only if every
            // responding ECU supplies the same independently complete VIN.
            if (request.service == 9 && request.parameter == 2)
                return valid.isNotEmpty() && valid.none { it == null } &&
                    valid.filterNotNull().flatten().map { it.bytes }.distinct().size == 1
            return valid.any { it != null }
        }
        if (request.service in setOf(0x01,0x09) && ':' in response) {
            if (expectedResponder != null) return false
            val clean = response.lineSequence().filterNot {
                it.trim().removeSuffix(">").filterNot(Char::isWhitespace)
                    .equals(request.elmCommand,ignoreCase = true)
            }.joinToString("\n")
            val records = ObdNumberedIdentityFrames.parseAll(clean) ?: return false
            val matching = records.filter { it.getOrNull(0) == request.service + 0x40 &&
                it.getOrNull(1) == request.parameter }
            if (request.service == 0x09 && matching.size != records.size) return false
            if (request.service == 9 && request.parameter == 2 && matching.distinct().size != 1)
                return false
            return matching.isNotEmpty() && matching.all { assembled ->
                hasPositiveResponse(request, assembled.joinToString("") {
                    "%02X".format(java.util.Locale.ROOT, it)
                })
            }
        }
        // Multiple anonymous application records have no physical source.
        // Each must be valid; conflicting VINs cannot identify one vehicle.
        if (request.service == 9 && !ObdNumberedIdentityFrames.hasPhysicalHeaders(response)) {
            val lines = response.lineSequence().map { it.trim().removeSuffix(">").trim() }
                .filter { it.isNotEmpty() && !it.equals("SEARCHING...",true) &&
                    !it.filterNot(Char::isWhitespace).equals(request.elmCommand,true) }.toList()
            if(lines.size>1){
                if(expectedResponder!=null)return false
                val records=ObdNumberedIdentityFrames.parseAll(lines.joinToString("\n")) ?: return false
                if(request.parameter==2&&records.distinct().size!=1)return false
                return records.isNotEmpty()&&records.all { record ->
                    record.getOrNull(0)==0x49&&record.getOrNull(1)==request.parameter&&
                        hasPositiveResponse(request,record.joinToString("") {
                            "%02X".format(java.util.Locale.ROOT,it)
                        })
                }
            }
        }
        // A dynamic Mode 01 signal can legitimately have different values
        // in successive complete records. But a valid record must not hide
        // a malformed or negative record from the same ECU.
        if (request.service == 1 && ObdNumberedIdentityFrames.hasPhysicalHeaders(response)) {
            val lines = response.lineSequence().map {
                it.trim().removeSuffix(">").trim().uppercase(java.util.Locale.ROOT)
            }.filter { it.isNotEmpty() && it != "SEARCHING..." &&
                it.filterNot(Char::isWhitespace) != request.elmCommand }.toList()
            if (lines.size > 1) {
                val groups = linkedMapOf<String,MutableList<Boolean>>()
                for (line in lines) {
                    val frame = parseResponseLine(line,null) ?: return false
                    val source = frame.responder ?: return false
                    if (expectedResponder != null && !source.equals(expectedResponder,true)) continue
                    groups.getOrPut(source){mutableListOf()}.add(
                        hasPositiveResponse(request,line,source))
                }
                return groups.values.any { records -> records.isNotEmpty() && records.all { it } }
            }
        }
        // For unsegmented addressed Mode 09 traffic, do not let an early
        // valid line hide a later contradictory record from the same ECU.
        // Keep the existing single-line decoder (including adapter-stripped
        // PCI) and leave independent anonymous records unattributed.
        if (request.service == 9 && ObdNumberedIdentityFrames.hasPhysicalHeaders(response)) {
            val lines = response.lineSequence().map { it.trim().removeSuffix(">").trim()
                .uppercase(java.util.Locale.ROOT) }
                .filter { it.isNotEmpty() && it != "SEARCHING..." &&
                    it.filterNot(Char::isWhitespace) != request.elmCommand }.toList()
            if (lines.size > 1) {
                val groups = linkedMapOf<String, MutableList<String?>>()
                val prefix = "49%02X".format(java.util.Locale.ROOT,requireNotNull(request.parameter))
                for (line in lines) {
                    val frame = parseResponseLine(line,null) ?: return false
                    val address = frame.responder ?: return false
                    if(expectedResponder != null && !address.equals(expectedResponder,true)) continue
                    var bytes = frame.payload
                    val length = bytes.take(2).toIntOrNull(16)
                    if(length != null && length in 1..7 && bytes.length >= 2+length*2 &&
                        bytes.drop(2).startsWith(prefix)) {
                        if(!validPadding(frame,bytes,bytes.drop(2+length*2))) {
                            groups.getOrPut(address){mutableListOf()}.add(null)
                            continue
                        }
                        bytes=bytes.substring(2,2+length*2)
                    }
                    val valid = hasPositiveResponse(request,line,expectedResponder=address)
                    groups.getOrPut(address){mutableListOf()}.add(bytes.takeIf { valid })
                }
                val valid = groups.values.map { records ->
                    records.distinct().singleOrNull()?.takeIf { records.none { row -> row == null } }
                }
                if(request.parameter==2)
                    return valid.isNotEmpty() && valid.none { it==null } &&
                        valid.distinct().size==1
                return valid.any { it!=null }
            }
        }
        val expected = when (request.service) {
            0x01 -> "41%02X".format(java.util.Locale.ROOT, requireNotNull(request.parameter))
            0x03 -> "43"
            0x07 -> "47"
            0x0A -> "4A"
            0x09 -> "49%02X".format(java.util.Locale.ROOT, requireNotNull(request.parameter))
            else -> return false
        }
        for (line in response.lineSequence()) {
            val trimmed = line.trim().removeSuffix(">").trim().uppercase(java.util.Locale.ROOT)
            if (trimmed.isEmpty() || trimmed.any {
                    it !in '0'..'9' && it !in 'A'..'F' && !it.isWhitespace()
                }) continue
            val frame = parseResponseLine(trimmed, expectedResponder) ?: continue
            var bytes = frame.payload
            // ELM's optional single-frame PCI may precede the positive service.
            val declaredLength = bytes.take(2).toIntOrNull(16)
            if (declaredLength != null && declaredLength in 1..7 &&
                bytes.length >= 2 + declaredLength * 2 &&
                bytes.drop(2).startsWith(expected)) {
                val trailing = bytes.drop(2 + declaredLength * 2)
                // A short DLC, or arbitrary bytes masquerading as CAN padding,
                // must not turn a truncated reply into successful ECU evidence.
                if (!validPadding(frame, bytes, trailing)) continue
                bytes = bytes.substring(2, 2 + declaredLength * 2)
            }
            if (bytes.startsWith(expected) && bytes.length > expected.length &&
                bytes.length % 2 == 0) {
                // Do not accept plausible prefixes with truncated or padded
                // payloads, particularly for engine RPM and ethanol PID 0x52.
                if (request.service == 0x01) {
                    val pid = requireNotNull(request.parameter)
                    val valueBytes = (bytes.length - expected.length) / 2
                    if (!validMode01DataWidth(pid, valueBytes)) continue
                    // Derive validation from the actual decoders, not a second
                    // manually maintained PID list. An empty decoded list is
                    // valid (no supported sensors), unlike a rejected record.
                    val data = bytes.substring(expected.length).chunked(2).map { it.toInt(16) }
                    if (!acceptsMode01Data(pid,data)) continue
                }
                if (request.service == 0x09) {
                    val pid = requireNotNull(request.parameter)
                    if (pid % 32 == 0) {
                        if (bytes.length == 12 && (pid != 0xE0 ||
                                bytes.takeLast(2).toInt(16) and 1 == 0)) return true
                        continue
                    }
                    // Reuse the same strict full-count decoder as the
                    // native evidence and campaign paths; no duplicate
                    // interpretation of record counts or ASCII padding.
                    val record = ObdJ1979Mode09Data.decode(request.elmCommand, bytes) ?: continue
                    if (record.values.any { it.isBlank() }) continue
                    if (pid == 0x0A && (record.values.single().substringBefore('-').isBlank() ||
                            record.values.single().substringAfter('-').isBlank())) continue
                    return true
                }
                if (request.service in setOf(0x03, 0x07, 0x0A)) {
                    val count = bytes.substring(2, 4).toIntOrNull(16) ?: continue
                    val counted = bytes.length == 4 + count * 4 &&
                        (0 until count).none { index ->
                            bytes.substring(4 + index * 4, 8 + index * 4) == "0000"
                        }
                    // Some legacy ELM replies contain DTC pairs followed by
                    // an unused zero slot, without the CAN count byte.
                    // Require at least two full pairs to avoid accepting an
                    // ambiguous truncated count as a valid diagnostic result.
                    val legacy = bytes.length >= 10 &&
                        (bytes.length - 2) % 4 == 0 &&
                        bytes.substring(2).chunked(4).any { it != "0000" }
                    if (!counted && !legacy) continue
                }
                return true
            }
        }
        return false
    }

    /**
     * A negative response is still real ECU RX traffic, not an adapter
     * acknowledgement. It must echo the requested service and include one NRC.
     */
    fun hasNegativeResponse(request: SafeObdRequest, response: String,
        expectedResponder: String? = null): Boolean {
        if (parse(request.elmCommand) != request || hasDiagnosticAdapterFailure(response)) return false
        if (request.service in setOf(0x03,0x07,0x0A) &&
            ObdNumberedDtcRecords.hasPhysicalHeaders(response)) {
            return ObdNumberedDtcRecords.hasPhysicalNegative(
                response,request.service,expectedResponder)
        }
        if (request.service in setOf(0x03, 0x07, 0x0A) && ':' in response) {
            if (expectedResponder != null) return false
            return ObdNumberedDtcRecords.parse(response)?.any {
                it.size == 3 && it[0] == 0x7F && it[1] == request.service &&
                    it[2] !in setOf(0, 0x78)
            } == true
        }
        val serviceHex = "%02X".format(java.util.Locale.ROOT, request.service)
        val expectedPrefix = "7F" + serviceHex
        for (line in response.lineSequence()) {
            val trimmed = line.trim().removeSuffix(">").trim().uppercase(java.util.Locale.ROOT)
            if (trimmed.isEmpty() || trimmed.any {
                    it !in '0'..'9' && it !in 'A'..'F' && !it.isWhitespace()
                }) continue
            val frame = parseResponseLine(trimmed, expectedResponder) ?: continue
            var bytes = frame.payload
            if (bytes.startsWith("03" + expectedPrefix) && bytes.length >= 8 &&
                validPadding(frame, bytes, bytes.drop(8))) {
                bytes = bytes.substring(2, 8)
            }
            if (bytes.length == 6 && bytes.startsWith(expectedPrefix)) {
                val nrc = bytes.substring(4, 6).toIntOrNull(16) ?: continue
                // NRC 0 is invalid and ResponsePending is not a final reply.
                if (nrc !in setOf(0x00, 0x78)) return true
            }
        }
        return false
    }

    enum class ReadResponseKind { POSITIVE_ECU, NEGATIVE_ECU, UNMATCHED_OR_ADAPTER }

    /**
     * One shared classification for the console history and its TX/RX status.
     * A negative ECU reply proves delivery but is not a successful diagnostic read.
     */
    fun classifyResponse(request: SafeObdRequest, response: String): ReadResponseKind =
        when {
            hasNegativeResponse(request, response) -> ReadResponseKind.NEGATIVE_ECU
            hasPositiveResponse(request, response) -> ReadResponseKind.POSITIVE_ECU
            else -> ReadResponseKind.UNMATCHED_OR_ADAPTER
        }

    /** Conflicting ECU results are not proof of a successful single read. */
    fun hasUnambiguousPositiveResponse(request: SafeObdRequest, response: String): Boolean =
        hasPositiveResponse(request, response) && !hasNegativeResponse(request, response)

    private data class ResponseLine(val responder: String?, val payload: String)

    /** Generic console traffic may originate from any standard OBD responder.
     * A caller validating an explicit physical address can require that exact
     * header; anonymous records then cannot establish the requested source. */
    private fun parseResponseLine(line: String, expectedResponder: String?): ResponseLine? {
        val compact = line.filterNot(Char::isWhitespace)
        val responder = when {
            compact.length >= 8 && compact.take(8).matches(Regex("18DAF1[0-9A-F]{2}")) ->
                compact.take(8)
            compact.length >= 3 && compact.take(3).matches(Regex("7E[8-F]")) ->
                compact.take(3)
            else -> null
        }
        if (expectedResponder != null && !expectedResponder.equals(responder, ignoreCase = true)) return null
        var body = compact.drop(responder?.length ?: 0)
        // Optional spaced DLC must match the actual frame size and must
        // precede a single-frame PCI. Do not reinterpret arbitrary data.
        if (responder != null) {
            val tokens = line.split(Regex("\\s+"))
            if (tokens.firstOrNull() == responder && tokens.size >= 4) {
                val dlc = tokens[1].takeIf { it.length in 1..2 }?.toIntOrNull(16)
                val pci = tokens[2].takeIf { it.length == 2 }?.toIntOrNull(16)
                if (dlc != null && dlc in 1..8 && pci != null && pci in 1..7 &&
                    tokens.drop(2).all { it.length == 2 } &&
                    tokens.drop(2).size == dlc &&
                    tokens[3].toIntOrNull(16) in setOf(0x41, 0x43, 0x47, 0x49, 0x4A, 0x7F)) {
                    body = tokens.drop(2).joinToString("")
                }
            }
        }
        return ResponseLine(responder, body)
    }

    private fun validPadding(frame: ResponseLine, body: String, trailing: String): Boolean {
        if (trailing.length % 2 != 0) return false
        if (frame.responder != null && body.length == 16) return true
        return trailing.all { it == '0' }
    }

    private fun normalizeHexToken(token: String, expectedLength: Int): String? {
        val value = if (token.startsWith("0x", ignoreCase = true)) token.substring(2) else token
        return value.takeIf {
            it.length == expectedLength && it.all { character ->
                character in '0'..'9' || character in 'A'..'F' || character in 'a'..'f'
            }
        }
    }
}
