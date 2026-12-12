package com.camarodiag.gen5.data.obd

import java.util.Locale

/**
 * ELM auto-formatted ISO-TP identity replies: total byte count followed by
 * numbered rows 0..F. The ECU payload is reconstructed only when every row
 * and the declared byte count are internally consistent.
 */
internal object ObdNumberedIdentityFrames {
    /**
     * A functional request may return several complete ECU records. Keep
     * each separate; a truncated second record must not validate the first
     * as the only observed identity.
     */
    // Classic 12-bit ISO-TP length, including service, InfoType and count.
    private const val MAX_PDU_BYTES = 4095
    private val canHeader = Regex("^(7E[8-F]|18DAF1[0-9A-F]{2})(?=\\s|[0-9A-F]{4,})")

    // Some header-enabled adapters render an extended identifier as four
    // separate bytes. Normalize only the beginning of a physical line:
    // never search for an identifier inside an application payload.
    private val separatedExtendedHeader = Regex("^(18)\\s+(DA)\\s+(F1)\\s+([0-9A-F]{2})(?=\\s|$)")
    internal fun normalizePhysicalHeader(line: String): String {
        val normalized = line.trim().uppercase(Locale.ROOT)
        val match = separatedExtendedHeader.find(normalized) ?: return normalized
        return match.groupValues.drop(1).joinToString("") + normalized.substring(match.range.last + 1)
    }

    internal fun physicalLines(response: String): List<String> =
        response.uppercase(Locale.ROOT).lineSequence().map(::normalizePhysicalHeader).flatMap { line ->
            line.split(Regex("\\s+(?=(?:7E[8-F]|18DAF1[0-9A-F]{2})(?:\\s|[0-9A-F]{4,}))")).asSequence()
        }.map { it.trim().removeSuffix(">").trim() }.filter { it.isNotEmpty() }.toList()

    fun hasPhysicalHeaders(response: String): Boolean = physicalLines(response).any { canHeader.containsMatchIn(it) }

    /** Reassemble classic CAN ISO-TP independently by actual responder.
     * Interleaved CFs are never paired using their arrival order alone. */
    data class AddressedRecord(val responder: String, val bytes: List<Int>)

    /** Keep independent physical responders separate when a functional
     * calibration read is incomplete. Null means that responder is invalid;
     * unaddressed or unrecognized lines still invalidate the entire recovery. */
    fun parsePhysicalByResponder(response: String, strictConsole: Boolean = false): Map<String, List<AddressedRecord>?>? {
        val groups = linkedMapOf<String, MutableList<String>>()
        for (line in physicalLines(response)) {
            if (line in setOf("SEARCHING...", "0902", "0904", "0906", "090A")) continue
            val match = canHeader.find(line) ?: return null
            groups.getOrPut(match.groupValues[1]) { mutableListOf() }.add(line)
        }
        if (groups.isEmpty()) return null
        return groups.mapValues { (_, lines) -> parseAddressedPhysical(lines.joinToString("\n"),strictConsole) }
    }

    /** Inspect individual addressed negative PDUs even if other rows from
     * that responder are incomplete. A terminal refusal is not a retryable
     * missing fragment. The caller has already removed the command echo. */
    fun hasPhysicalTerminalNegative(response:String,service:Int):Boolean =
        hasPhysicalNegative(response,service,includePending=false)

    /** Pending is not a terminal refusal, but retransmission is not safe
     * while a final response may still arrive on the current transaction. */
    fun hasPhysicalNegative(response:String,service:Int,includePending:Boolean):Boolean =
        physicalLines(response).any { line ->
            val rows=parseAddressedPhysical(line,strictConsole=true)?:return@any false
            rows.any { row ->
                val pdu=row.bytes
                pdu.size==3&&pdu[0]==0x7f&&pdu[1]==service&&pdu[2]!=0&&
                    (includePending||pdu[2]!=0x78)
            }
        }

    fun parsePhysical(response: String): List<List<Int>>? =
        parseAddressedPhysical(response)?.map { it.bytes }

    fun parseAddressedPhysical(response: String, strictConsole: Boolean = false): List<AddressedRecord>? {
        data class Pending(val total: Int, val bytes: MutableList<Int>, var sequence: Int = 1)
        val pending = mutableMapOf<String, Pending>()
        val completed = mutableListOf<AddressedRecord>()
        var seen = false
        for (line in physicalLines(response)) {
            if (line in setOf("SEARCHING...", "0902", "0904", "0906", "090A")) continue
            val match = canHeader.find(line) ?: return null
            seen = true
            val address = match.groupValues[1]
            val body = line.drop(match.value.length).trim().split(Regex("\\s+"))
            // An adapter may remove PCI/DLC on one ECU's complete application
            // PDU while retaining them on another. Current Mode 01/02/06/08/09 scans
            // and the live console opt in; historical replay stays unchanged.
            if (strictConsole) {
                val compact = body.joinToString("")
                if (compact.length in 4..(MAX_PDU_BYTES*2) && compact.length%2==0 &&
                    compact.all { it in "0123456789ABCDEF" } &&
                    compact.take(2).toInt(16) in setOf(0x41,0x42,0x46,0x48,0x49,0x7F)) {
                    if (address in pending) return null
                    completed += AddressedRecord(address,compact.chunked(2).map { it.toInt(16) })
                    continue
                }
            }
            val frame = physicalFrame(body) ?: return null
            if (frame.size !in 2..8) return null
            when (frame[0] ushr 4) {
                0 -> {
                    if (address in pending) return null
                    val length = frame[0] and 15
                    if (length !in 1..7 || frame.size < length + 1) return null
                    if (strictConsole && frame.size != 8 && frame.drop(length+1).any { it!=0 }) return null
                    completed += AddressedRecord(address, frame.drop(1).take(length))
                }
                1 -> {
                    if (address in pending || frame.size != 8) return null
                    val length = ((frame[0] and 15) shl 8) or frame[1]
                    if (length !in 8..MAX_PDU_BYTES) return null
                    pending[address] = Pending(length, frame.drop(2).toMutableList())
                }
                2 -> {
                    val record = pending[address] ?: return null
                    if ((frame[0] and 15) != record.sequence) return null
                    val remaining = record.total - record.bytes.size
                    val take = minOf(7, remaining)
                    if (frame.size - 1 < take) return null
                    if (strictConsole && frame.size != 8 && frame.drop(take+1).any { it!=0 }) return null
                    record.bytes += frame.drop(1).take(take)
                    record.sequence = (record.sequence + 1) and 15
                    if (record.bytes.size == record.total) {
                        completed += AddressedRecord(address, record.bytes.toList())
                        pending.remove(address)
                    }
                }
                else -> return null
            }
        }
        return completed.takeIf { seen && pending.isEmpty() && it.isNotEmpty() }
    }

    /** Admit a retry only for one syntactically valid, incomplete positive
     * ISO-TP prefix, not a sequence gap, foreign ECU, negative response,
     * complete conflicting record or malformed CAN frame. No data are decoded
     * from this prefix and no bytes may be carried into the next exchange. */
    fun incompletePositiveSource(response: String, service: Int, type: Int): String? {
        var source: String? = null
        var declared = 0
        var captured = 0
        var sequence = 1
        for (line in physicalLines(response)) {
            if (line == "SEARCHING...") continue
            val match = canHeader.find(line) ?: return null
            val frame = physicalFrame(line.drop(match.value.length).trim().split(Regex("\\s+")))
                ?: return null
            // An unfinished prefix can contain only full non-final frames.
            if (frame.size != 8) return null
            val address = match.groupValues[1]
            if (source == null) {
                if (frame[0] ushr 4 != 1 || frame[2] != service || frame[3] != type) return null
                declared = ((frame[0] and 15) shl 8) or frame[1]
                if (declared !in 8..MAX_PDU_BYTES) return null
                source = address
                captured = 6
            } else {
                if (address != source || frame[0] != (0x20 or sequence)) return null
                captured += 7
                sequence = (sequence + 1) and 15
            }
            if (captured >= declared) return null
        }
        return source
    }

    /** A separated one-nibble token is explicitly a DLC, not a PCI.
     * Reject inconsistent lengths instead of treating the DLC as payload. */
    private fun physicalFrame(body: List<String>): List<Int>? {
        val explicitDlc = body.firstOrNull()?.takeIf { it.matches(Regex("[0-8]")) }
        val compact = if (explicitDlc != null) body.drop(1).joinToString("")
            else body.joinToString("")
        if (!compact.matches(Regex("(?:[0-9A-F]{2}){2,9}"))) return null
        val bytes = compact.chunked(2).map { it.toInt(16) }
        if (explicitDlc != null) {
            return bytes.takeIf { it.size == explicitDlc.toInt() && it.size in 2..8 }
        }
        // Two-digit or compact DLC is ambiguous; retain existing recognition
        // only if the following bytes agree with the declared length and PCI.
        return if (bytes.size >= 3 && bytes[0] == bytes.size - 1 &&
            bytes[1] ushr 4 in 0..2 && (bytes.size == 9 ||
                bytes[1] ushr 4 != 0 || bytes[2] in setOf(0x41, 0x42, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x49, 0x4A, 0x7F)))
            bytes.drop(1) else bytes
    }

    /** A segmented physical response must not fall back to individual lines.
     * Check PCI after an optional DLC, including compact ELM headers. */
    fun hasSegmentedPhysical(response: String): Boolean = physicalLines(response).any { line ->
        val match = canHeader.find(line) ?: return@any false
        val body = line.drop(match.value.length).trim().split(Regex("\\s+"))
        // Even a malformed DLC must not enable an unsegmented fallback.
        val compact = if (body.firstOrNull()?.matches(Regex("[0-8]")) == true)
            "0" + body.joinToString("") else body.joinToString("")
        if (!compact.matches(Regex("(?:[0-9A-F]{2}){2,9}"))) return@any false
        val bytes = compact.chunked(2).map { it.toInt(16) }
        bytes[0] ushr 4 in 1..2 ||
            (bytes.size >= 3 && bytes[0] == bytes.size - 1 && bytes[1] ushr 4 in 1..2) ||
            (body.firstOrNull()?.matches(Regex("[0-8]")) == true &&
                bytes.getOrNull(1)?.let { it ushr 4 in 1..2 } == true)
    }

    fun parseAll(response: String): List<List<Int>>? {
        if (hasPhysicalHeaders(response)) return parsePhysical(response)
        val lines = response.trim().removeSuffix(">").trim().uppercase(Locale.ROOT)
            .lineSequence().map(String::trim)
            .filter { it.isNotEmpty() && it != "SEARCHING..." &&
                it !in setOf("0902", "0904", "0906", "090A") }.toList()
        if (lines.isEmpty()) return null
        val records = mutableListOf<List<Int>>()
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            if (line.matches(Regex("[0-9A-F]{3}"))) {
                val block = mutableListOf(line)
                index++
                while (index < lines.size && lines[index].matches(Regex("[0-9A-F]:.*"))) {
                    block += lines[index++]
                }
                records += parse(block.joinToString("\n")) ?: return null
            } else {
                // Headerless complete records may be mixed with numbered
                // responses. A physical header is not inferred here.
                val compact = line.filterNot(Char::isWhitespace)
                if (compact.length !in 6..(MAX_PDU_BYTES * 2) || compact.length % 2 != 0 ||
                    compact.any { it !in "0123456789ABCDEF" }) {
                    // Retain support for a single compact numbered block.
                    return if (records.isEmpty() && index == 0) parse(lines.joinToString("\n"))?.let(::listOf)
                    else null
                }
                records += compact.chunked(2).map { it.toInt(16) }
                index++
            }
        }
        return records
    }

    fun parse(response: String): List<Int>? {
        val text = response.trim().removeSuffix(">").trim().uppercase(Locale.ROOT)
            .removePrefix("SEARCHING...").trim()
        val markers = Regex("""(?:^|\s)([0-9A-F]):""").findAll(text).toList()
        if (markers.isEmpty()) return null
        val header = text.substring(0, markers.first().range.first).trim()
        if (!header.matches(Regex("[0-9A-F]{3}"))) return null
        val expected = header.toInt(16)
        if (expected !in 3..MAX_PDU_BYTES) return null
        val bytes = mutableListOf<Int>()
        for ((row, marker) in markers.withIndex()) {
            if (marker.groupValues[1].toInt(16) != row % 16) return null
            val end = markers.getOrNull(row + 1)?.range?.first ?: text.length
            val hex = text.substring(marker.range.last + 1, end).filterNot(Char::isWhitespace)
            val rowSize = minOf(if (row == 0) 6 else 7, expected - bytes.size)
            if (rowSize <= 0 || hex.length != 2 * rowSize ||
                hex.any { it !in "0123456789ABCDEF" }) return null
            bytes += hex.chunked(2).map { it.toInt(16) }
        }
        return bytes.takeIf { it.size == expected }
    }
}
