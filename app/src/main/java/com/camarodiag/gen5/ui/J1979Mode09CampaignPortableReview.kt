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
 * Replay the complete portable Mode 09 campaign without opening a transport.
 * The support bitmap, rather than the claimed observations, determines the
 * ordered set that must be replayed and the advertised unimplemented types.
 */
internal object J1979Mode09CampaignPortableReview {
    const val SOURCE_SCHEMA = "camarodiag-j1979-mode09-campaign-can-v1"
    const val SOURCE_SCHEMA_V2 = "camarodiag-j1979-mode09-campaign-can-v2"
    const val SOURCE_SCHEMA_V3 = "camarodiag-j1979-mode09-campaign-can-v3"
    const val SOURCE_SCHEMA_V4 = "camarodiag-j1979-mode09-campaign-can-v4"
    const val REVIEW_SCHEMA = "camarodiag-j1979-mode09-campaign-review-v1"
    val IMPLEMENTED = setOf(2, 4, 6, 8, 10, 11, 13, 15)
    val IMPLEMENTED_V2 = IMPLEMENTED + setOf(0x10,0x11,0x12)
    val IMPLEMENTED_V4 = IMPLEMENTED_V2 + 0x14
    private val ROW_FIELDS = setOf("info_type", "request_hex", "response_hex", "values")
    private val CAMPAIGN_FIELDS = listOf("observed_count", "observations", "unimplemented_info_types")
    private val SCOPE_FIELDS = listOf("protocol", "transport", "source", "adapter",
        "requested_baud", "ecu_tx_can_id", "ecu_rx_can_id")
    private val UNSIGNED = Regex("0|[1-9][0-9]*")

    data class Review(
        val sourceSha256: String,
        val requestCanId: Long,
        val responseCanId: Long,
        val pageCount: Int,
        val observedInfoTypes: List<Int>,
        val unimplementedInfoTypes: List<Int>,
        val json: String,
        val refusedInfoTypes: List<Int> = emptyList()
    )

    private data class Replay(val support: JSONObject, val rows: List<JSONObject>, val review: Review)

    private fun integer(value: Any): Int {
        require(value is Number && UNSIGNED.matches(value.toString())) {
            "Expected unsigned integer in Mode 09 campaign"
        }
        return value.toString().toIntOrNull()
            ?: throw IllegalArgumentException("Unbounded Mode 09 campaign integer")
    }

    private fun selected(support: JSONObject, row: JSONObject): JSONObject {
        val result = JSONObject()
            .put("schema", J1979Mode09PhysicalDataPortableReview.SOURCE_SCHEMA)
            .put("result", "OBSERVED_INFO_TYPE")
            .put("availability", support)
            .put("vin_observed", JSONObject.NULL)
            .put("physical_vehicle_verified", false)
            .put("ecu_identity_verified", false)
            .put("permits_programming", false)
            .put("writes_executed", false)
        for (key in SCOPE_FIELDS) result.put(key, support.get(key))
        for (key in ROW_FIELDS) result.put(key, row.get(key))
        return result
    }

    private fun replay(original: ByteArray): Replay {
        require(original.size in 2..64*1024) { "Mode 09 campaign exceeds evidence bounds" }
        try {
            val text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(original)).toString()
            StrictEvidenceJson(text,unsignedIntegersOnly=true).validate()
            val root = JSONObject(text)
            val v2 = root.get("schema") == SOURCE_SCHEMA_V2
            val v3 = root.get("schema") == SOURCE_SCHEMA_V3
            val v4 = root.get("schema") == SOURCE_SCHEMA_V4
            val partial = v3 || (v4 && root.get("result") == "PARTIAL_INFO_TYPES")
            require((v2 || v3 || v4 || root.get("schema") == SOURCE_SCHEMA) &&
                root.get("result") == if (partial) "PARTIAL_INFO_TYPES" else "OBSERVED_IMPLEMENTED_INFO_TYPES")
            val support = JSONObject(text)
            for (key in CAMPAIGN_FIELDS) {
                require(support.has(key))
                support.remove(key)
            }
            support.put("schema", J1979Mode09PortableReview.SOURCE_SCHEMA)
                .put("result", "OBSERVED_SUPPORT_PAGES")
            val inventory = J1979Mode09PortableReview.review(support.toString().toByteArray(Charsets.UTF_8))
            val types = inventory.supportedInfoTypes.filter { it % 32 != 0 }
            require(!v2 || types.any { it in IMPLEMENTED_V2 && it !in IMPLEMENTED })
            require(!v4 || 0x14 in types)
            val catalogue = if(v4) IMPLEMENTED_V4 else if(v2 || v3) IMPLEMENTED_V2 else IMPLEMENTED
            val expected = types.filter { it in catalogue }
            val unknown = types.filterNot { it in catalogue }
            val reportedUnknown = root.getJSONArray("unimplemented_info_types")
            require(reportedUnknown.length() == unknown.size)
            unknown.forEachIndexed { index, type ->
                require(integer(reportedUnknown.get(index)) == type)
            }
            val observations = root.getJSONArray("observations")
            require(observations.length() == expected.size) { "Incomplete or extra campaign observations" }
            val refused = ArrayList<Int>()
            val observed = ArrayList<Int>()
            val rows = ArrayList<JSONObject>(expected.size)
            expected.forEachIndexed { index, type ->
                val row = observations.getJSONObject(index)
                require(row.keys().asSequence().toSet() == ROW_FIELDS)
                require(integer(row.get("info_type")) == type) { "Unexpected Mode 09 campaign order" }
                val tx = row.get("request_hex")
                val rx = row.get("response_hex")
                require(tx is String && rx is String)
                val refusal = if (partial) ObdJ1979Mode09Data.decodeRefusal(tx, rx) else null
                if (refusal != null) {
                    require(refusal.infoType == type && refusal.requestHex == tx &&
                        refusal.responseHex == rx && row.getJSONArray("values").length() == 0)
                    refused.add(type)
                    return@forEachIndexed
                }
                if (v3 || v4) require(ObdJ1979Mode09Data.decodeLive(tx, rx) != null)
                val report = selected(support, row)
                val check = J1979Mode09PhysicalDataPortableReview.review(
                    report.toString().toByteArray(Charsets.UTF_8))
                require(check.infoType == type &&
                    check.requestCanId == inventory.requestCanId &&
                    check.responseCanId == inventory.responseCanId &&
                    check.availabilityPages == inventory.pageCount)
                observed.add(type)
                rows.add(row)
            }
            require(partial == refused.isNotEmpty() &&
                integer(root.get("observed_count")) == observed.size)
            val sha = MessageDigest.getInstance("SHA-256").digest(original)
                .joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 255) }
            val proof = JSONObject().put("schema", REVIEW_SCHEMA)
                .put("result", "CONSISTENT_OFFLINE")
                .put("source_sha256", sha)
                .put("ecu_tx_can_id", inventory.requestCanId)
                .put("ecu_rx_can_id", inventory.responseCanId)
                .put("page_count", inventory.pageCount)
                .put("observed_info_types", JSONArray(observed))
                .put("unimplemented_info_types", JSONArray(unknown))
                .put("physical_vehicle_verified", false)
                .put("ecu_identity_verified", false)
                .put("authenticity_verified", false)
                .put("permits_programming", false)
            if (partial) proof.put("refused_info_types", JSONArray(refused))
            return Replay(support, rows, Review(sha, inventory.requestCanId, inventory.responseCanId,
                inventory.pageCount, observed, unknown, proof.toString()+"\n", refused))
        } catch (failure: IllegalArgumentException) {
            throw failure
        } catch (failure: Exception) {
            throw IllegalArgumentException("Invalid SAE J1979 Mode 09 campaign evidence", failure)
        }
    }

    fun review(original: ByteArray): Review = replay(original).review

    /** A valid selected record cannot be extracted from an otherwise corrupt campaign. */
    fun extract(original: ByteArray, infoType: Int): String {
        val result = replay(original)
        val index = result.review.observedInfoTypes.indexOf(infoType)
        require(index >= 0) { "InfoType not observed by the complete campaign" }
        val json = selected(result.support, result.rows[index]).toString()+"\n"
        J1979Mode09PhysicalDataPortableReview.review(json.toByteArray(Charsets.UTF_8))
        return json
    }
}
