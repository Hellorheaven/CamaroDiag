package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdJ1979Mode09Data
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * An independent read-only replay of physical Mode 09 ECU data and its
 * separately captured availability pages. It does not acquire an adapter
 * and never equates valid bytes with physical vehicle authentication.
 */
internal object J1979Mode09PhysicalDataPortableReview {
    const val SOURCE_SCHEMA = "camarodiag-j1979-mode09-read-can-v1"
    const val REVIEW_SCHEMA = "camarodiag-j1979-mode09-data-review-v1"
    private val ROOT_FIELDS = setOf(
        "schema", "protocol", "transport", "source", "adapter",
        "requested_baud", "ecu_tx_can_id", "ecu_rx_can_id", "result",
        "info_type", "request_hex", "response_hex", "values",
        "availability", "vin_observed", "physical_vehicle_verified",
        "ecu_identity_verified", "permits_programming", "writes_executed"
    )
    private val HEX = Regex("[0-9A-F]+")
    private val UNSIGNED = Regex("(0|[1-9][0-9]*)")

    data class Review(
        val sourceSha256: String,
        val requestCanId: Long,
        val responseCanId: Long,
        val source: String,
        val infoType: Int,
        val values: List<String>,
        val availabilityPages: Int,
        val json: String
    )

    private fun exactKeys(obj: JSONObject, keys: Set<String>) {
        require(obj.keys().asSequence().toSet() == keys) {
            "Missing or unexpected Mode 09 data evidence field"
        }
    }
    private fun numeric(obj: JSONObject, name: String): Long {
        val value = obj.get(name)
        require(value is Number && UNSIGNED.matches(value.toString())) {
            "Expected canonical unsigned integer in Mode 09 evidence"
        }
        return value.toString().toLongOrNull()
            ?: throw IllegalArgumentException("Unbounded Mode 09 evidence integer")
    }
    private fun text(obj: JSONObject, name: String): String {
        val value = obj.get(name)
        require(value is String) { "Expected a Mode 09 evidence string" }
        return value
    }
    private fun falseFlag(obj: JSONObject, name: String) {
        val flag = obj.get(name)
        require(flag is Boolean && !flag) {
            "Mode 09 data cannot assert vehicle qualification or write access"
        }
    }

    fun review(original: ByteArray): Review {
        require(original.size in 2..64 * 1024) { "Mode 09 data report size limit" }
        try {
            val documentText = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(original)).toString()
            StrictEvidenceJson(documentText,unsignedIntegersOnly=true).validate()
            val root = JSONObject(documentText)
            exactKeys(root, ROOT_FIELDS)
            require(text(root, "schema") == SOURCE_SCHEMA &&
                text(root, "protocol") == "SAE-J1979" &&
                text(root, "transport") == "ISO-15765-4-CLASSIC-CAN" &&
                text(root, "result") == "OBSERVED_INFO_TYPE") {
                "Mode 09 data schema, transport or result differs"
            }

            val support = root.get("availability")
            require(support is JSONObject) {
                "Physical Mode 09 data requires an ECU-local availability report"
            }
            val supportReview = J1979Mode09PortableReview.review(
                (support.toString() + "\n").toByteArray(Charsets.UTF_8))

            for (name in listOf("protocol","transport","source","adapter")) {
                require(text(root, name) == text(support, name)) {
                    "Mode 09 data and availability belong to different ECU contexts"
                }
            }
            for (name in listOf("requested_baud","ecu_tx_can_id","ecu_rx_can_id")) {
                require(numeric(root, name) == numeric(support, name)) {
                    "Mode 09 CAN addresses or bitrate differ from ECU availability"
                }
            }
            val source = text(root, "source")
            require(source == supportReview.source &&
                numeric(root, "ecu_tx_can_id") == supportReview.requestCanId &&
                numeric(root, "ecu_rx_can_id") == supportReview.responseCanId) {
                "Mode 09 data cannot borrow another ECU's support bitmaps"
            }
            require(root.get("vin_observed") === JSONObject.NULL)
            for (name in listOf("physical_vehicle_verified","ecu_identity_verified",
                "permits_programming","writes_executed"))
                falseFlag(root, name)
            val info = numeric(root, "info_type")
            require(info in 1L..255L && info.toInt() in ObdJ1979Mode09Data.canDataTypes &&
                info.toInt() in supportReview.supportedInfoTypes) {
                "Mode 09 InfoType was not independently advertised by selected ECU"
            }
            val request = text(root, "request_hex")
            val response = text(root, "response_hex")
            require(request.length == 4 && HEX.matches(request) &&
                response.length in 6..8190 && response.length % 2 == 0 &&
                HEX.matches(response)) {
                "Mode 09 application TX/RX must be complete canonical hexadecimal"
            }
            val decoded = ObdJ1979Mode09Data.decode(request, response)
                ?: throw IllegalArgumentException("Mode 09 reply does not match requested data")
            require(decoded.infoType == info.toInt() &&
                decoded.requestHex == request && decoded.responseHex == response)
            val listed = root.get("values")
            require(listed is JSONArray && listed.length() == decoded.values.size)
            for (i in decoded.values.indices)
                require(listed.get(i) is String && listed.getString(i) == decoded.values[i]) {
                    "Decoded Mode 09 values were altered relative to raw application bytes"
                }

            val sha256 = MessageDigest.getInstance("SHA-256").digest(original)
                .joinToString("") { "%02X".format(Locale.ROOT, it.toInt() and 255) }
            val reviewJson = JSONObject()
                .put("schema", REVIEW_SCHEMA)
                .put("protocol", "SAE-J1979")
                .put("source_schema", SOURCE_SCHEMA)
                .put("source_sha256", sha256)
                .put("result", "CONSISTENT_OFFLINE")
                .put("info_type", decoded.infoType)
                .put("values", JSONArray(decoded.values))
                .put("availability_pages", supportReview.pageCount)
                .put("physical_vehicle_verified", false)
                .put("ecu_identity_verified", false)
                .put("authenticity_verified", false)
                .put("permits_programming", false)
                .toString() + "\n"
            return Review(sha256, supportReview.requestCanId,
                supportReview.responseCanId, source, decoded.infoType,
                decoded.values.toList(), supportReview.pageCount, reviewJson)
        } catch (failure: IllegalArgumentException) {
            throw failure
        } catch (failure: Exception) {
            throw IllegalArgumentException("Invalid SAE J1979 Mode 09 ECU data evidence", failure)
        }
    }
}
