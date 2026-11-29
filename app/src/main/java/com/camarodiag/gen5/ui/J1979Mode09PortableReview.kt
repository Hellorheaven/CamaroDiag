package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdJ1979Mode09Availability
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Offline SAE J1979 Mode 09 evidence verifier for reports produced by either
 * the Windows J2534 host or the Linux SocketCAN host.
 *
 * The byte digest binds this review to the exact source bytes. A consistent
 * payload is NOT vehicle authentication, a successful physical recipe or a
 * permission to communicate with or program any ECU.
 */
internal object J1979Mode09PortableReview {
    const val SOURCE_SCHEMA = "camarodiag-j1979-mode09-availability-can-v1"
    const val REVIEW_SCHEMA = "camarodiag-j1979-mode09-evidence-review-v1"
    private const val MAX_BYTES = 64 * 1024
    private val ROOT_FIELDS = setOf(
        "schema", "protocol", "transport", "adapter", "requested_baud",
        "ecu_tx_can_id", "ecu_rx_can_id", "source", "result", "page_count",
        "supported_info_types", "exchanges", "vin_observed",
        "physical_vehicle_verified", "ecu_identity_verified",
        "permits_programming", "writes_executed"
    )
    private val EXCHANGE_FIELDS = setOf("page_base", "request_hex", "response_hex")
    private val HEX = Regex("[0-9A-F]+")
    private val UNSIGNED = Regex("(0|[1-9][0-9]*)")

    data class Review(
        val sourceSha256: String,
        val requestCanId: Long,
        val responseCanId: Long,
        val source: String,
        val supportedInfoTypes: List<Int>,
        val pageCount: Int,
        val json: String
    )

    private data class Scope(val keys: MutableSet<String>?)

    /**
     * Android versions of org.json differ in their handling of duplicate
     * object fields. Check each object key, including decoded Unicode escapes,
     * before allowing the platform JSON parser to consume the document.
     */
    internal fun uniqueKeys(document: String) {
        val contexts = ArrayDeque<Scope>()
        var index = 0
        var completed = false
        var rootSeen = false
        while (index < document.length) {
            if (completed) {
                require(document[index].isWhitespace()) {
                    "Trailing JSON content is not part of the original report"
                }
                index++
                continue
            }
            when (document[index]) {
                '{' -> {
                    if (contexts.isEmpty()) {
                        require(!rootSeen) { "Multiple JSON root objects" }
                        rootSeen = true
                    }
                    contexts.addLast(Scope(HashSet()))
                }
                '[' -> contexts.addLast(Scope(null))
                '}' -> {
                    require(contexts.isNotEmpty() && contexts.last().keys != null) {
                        "Malformed JSON object scope"
                    }
                    contexts.removeLast()
                    if (contexts.isEmpty()) completed = true
                }
                ']' -> {
                    require(contexts.isNotEmpty() && contexts.last().keys == null) {
                        "Malformed JSON array scope"
                    }
                    contexts.removeLast()
                }
                '"' -> {
                    val start = index
                    index++
                    var escaped = false
                    while (index < document.length) {
                        val ch = document[index]
                        if (escaped) escaped = false
                        else if (ch == '\\') escaped = true
                        else if (ch == '"') break
                        index++
                    }
                    require(index < document.length) { "Unterminated JSON string" }
                    val literal = document.substring(start, index + 1)
                    var next = index + 1
                    while (next < document.length && document[next].isWhitespace()) next++
                    if (next < document.length && document[next] == ':') {
                        require(contexts.isNotEmpty() && contexts.last().keys != null) {
                            "Property outside JSON object"
                        }
                        val key = JSONArray("[$literal]").getString(0)
                        require(contexts.last().keys!!.add(key)) {
                            "Ambiguous duplicate JSON property"
                        }
                    }
                }
            }
            index++
        }
        require(contexts.isEmpty() && completed && rootSeen) {
            "Expected one complete JSON evidence object"
        }
    }

    private fun exactKeys(objectValue: JSONObject, keys: Set<String>) {
        require(objectValue.keys().asSequence().toSet() == keys) {
            "Unexpected or missing JSON evidence property"
        }
    }

    private fun integer(objectValue: JSONObject, key: String): Long {
        val value = objectValue.get(key)
        require(value is Number && UNSIGNED.matches(value.toString())) {
            "Expected an unsigned integer field"
        }
        return value.toString().toLongOrNull()
            ?: throw IllegalArgumentException("Unbounded integer evidence field")
    }

    internal fun physicalPair(tx: Long, rx: Long): Boolean {
        if (tx in 0..0x7FF)
            return tx in 0x7E0..0x7E7 && rx == tx + 8
        if (tx !in 0..0x1FFFFFFF || rx !in 0..0x1FFFFFFF ||
            (tx and 0x1FFF00FF) != 0x18DA00F1)
            return false
        val ecu = (tx shr 8) and 0xFF
        return ecu < 0xF0 && rx == (0x18DAF100 or ecu)
    }

    internal fun validAdapterScope(source: String, adapter: String, baud: Long, tx: Long): Boolean {
        if (adapter.isBlank() || adapter.length > 256) return false
        if (source == "SOCKETCAN_PHYSICAL_LINK")
            return Regex("SocketCAN:[A-Za-z0-9_.-]{1,15}").matches(adapter)
        if (source == "ELM327_PHYSICAL_CAN_LINK" && adapter.startsWith("ELM327:profile=")) {
            val profile = adapter.removePrefix("ELM327:profile=")
            if (profile !in setOf("6", "7", "8", "9")) return false
            return baud == (if (profile == "6" || profile == "7") 500000L else 250000L) &&
                (tx > 0x7FF) == (profile == "7" || profile == "9")
        }
        return source == "J2534_PHYSICAL_CAN_LINK" || source == "ELM327_PHYSICAL_CAN_LINK"
    }

    private fun requireFalse(objectValue: JSONObject, key: String) {
        require(objectValue.get(key) === java.lang.Boolean.FALSE) {
            "Evidence cannot claim vehicle verification, ECU identity or write privileges"
        }
    }

    private fun hexadecimal(objectValue: JSONObject, key: String, width: Int): String {
        val value = objectValue.getString(key)
        require(value.length == width && HEX.matches(value)) {
            "Incorrect canonical SAE J1979 hexadecimal evidence"
        }
        return value
    }

    fun review(original: ByteArray): Review {
        require(original.size in 2..MAX_BYTES) { "Mode 09 report size is invalid" }
        try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = decoder.decode(ByteBuffer.wrap(original)).toString()
            uniqueKeys(text)
            val root = JSONObject(text)
            exactKeys(root, ROOT_FIELDS)
            require(root.getString("schema") == SOURCE_SCHEMA &&
                root.getString("protocol") == "SAE-J1979" &&
                root.getString("transport") == "ISO-15765-4-CLASSIC-CAN" &&
                root.getString("result") == "OBSERVED_SUPPORT_PAGES") {
                "Not a completed SAE J1979 Mode 09 support-page report"
            }
            val source = root.getString("source")
            require(source == "J2534_PHYSICAL_CAN_LINK" ||
                source == "SOCKETCAN_PHYSICAL_LINK" ||
                source == "ELM327_PHYSICAL_CAN_LINK") {
                "Unrecognized acquisition source"
            }
            require(root.get("adapter") is String)
            val adapter = root.getString("adapter")
            require(adapter.isNotBlank() && adapter.length <= 256)
            val baud = integer(root, "requested_baud")
            require(baud == 250000L || baud == 500000L)
            val tx = integer(root, "ecu_tx_can_id")
            val rx = integer(root, "ecu_rx_can_id")
            require(physicalPair(tx, rx)) {
                "The recorded response ID does not belong to the selected physical ECU"
            }
            require(validAdapterScope(source, adapter, baud, tx)) { "Adapter scope disagrees with CAN evidence" }
            require(root.get("vin_observed") === JSONObject.NULL)
            for (name in listOf("physical_vehicle_verified", "ecu_identity_verified",
                "permits_programming", "writes_executed"))
                requireFalse(root, name)

            val exchanges = root.getJSONArray("exchanges")
            val claimed = root.getJSONArray("supported_info_types")
            val pageCountRaw = integer(root, "page_count")
            require(pageCountRaw in 1L..8L) { "Unbounded page count" }
            val pageCount = pageCountRaw.toInt()
            require(exchanges.length() == pageCount &&
                claimed.length() <= 256) { "Mode 09 report exceeds support-page bounds" }
            val rebuilt = ArrayList<Int>(256)
            for (index in 0 until pageCount) {
                val item = exchanges.getJSONObject(index)
                exactKeys(item, EXCHANGE_FIELDS)
                val base = index * 32
                require(integer(item, "page_base") == base.toLong())
                val request = hexadecimal(item, "request_hex", 4)
                val response = hexadecimal(item, "response_hex", 12)
                require(request == "%02X%02X".format(Locale.ROOT, 9, base))
                val page = ObdJ1979Mode09Availability.decode(request, response)
                    ?: throw IllegalArgumentException("Unrelated Mode 09 ECU reply")
                require(index + 1 == pageCount || page.hasNextPage) {
                    "A support-page continuation was not advertised by the ECU"
                }
                require(index + 1 != pageCount || !page.hasNextPage) {
                    "A requested support-page continuation was omitted"
                }
                rebuilt.addAll(page.supportedInfoTypes)
            }
            require(claimed.length() == rebuilt.size)
            for (index in rebuilt.indices)
                require(claimed.get(index) is Number &&
                    claimed.get(index).toString().toLongOrNull() ==
                        rebuilt[index].toLong()) {
                    "Claimed supported types differ from raw ECU exchanges"
                }

            val digest = MessageDigest.getInstance("SHA-256").digest(original)
                .joinToString("") { "%02X".format(Locale.ROOT, it.toInt() and 0xFF) }
            val reviewJson = JSONObject()
                .put("schema", REVIEW_SCHEMA)
                .put("protocol", "SAE-J1979")
                .put("source_schema", SOURCE_SCHEMA)
                .put("source_sha256", digest)
                .put("result", "CONSISTENT_OFFLINE")
                .put("page_count", pageCount)
                .put("info_type_count", rebuilt.size)
                .put("supported_info_types", JSONArray(rebuilt))
                .put("physical_vehicle_verified", false)
                .put("ecu_identity_verified", false)
                .put("permits_programming", false)
                .put("authenticity_verified", false)
                .toString() + "\n"
            return Review(digest, tx, rx, source, rebuilt.toList(), pageCount, reviewJson)
        } catch (failure: IllegalArgumentException) {
            throw failure
        } catch (failure: Exception) {
            throw IllegalArgumentException("Invalid SAE J1979 Mode 09 report", failure)
        }
    }
}
