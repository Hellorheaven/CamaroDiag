package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.J1979NetworkEcu
import com.camarodiag.gen5.data.obd.J1979NetworkReport
import com.camarodiag.gen5.data.obd.ObdJ1979Mode09Data
import org.json.JSONArray
import org.json.JSONObject

/**
 * One ECU, one explicitly observed Mode 09 data InfoType. This can be emitted
 * only if the original read-only campaign, ECU VIN and the ECU-local support
 * pages are complete. The independent PC decoders must replay both parts.
 *
 * No application response authenticates the physical vehicle or ECU.
 */
internal object J1979Mode09DataEvidenceExport {
    const val SCHEMA = "camarodiag-j1979-mode09-read-can-v1"

    /** Export all implemented advertised types, including explicitly verified
     * terminal refusals. Missing, timed-out or conflicting exchanges are not
     * equivalent to a refusal and still invalidate the portable campaign. */
    internal fun encodeCampaign(
        report: J1979NetworkReport, ecu: J1979NetworkEcu, adapter: String
    ): JSONObject? {
        val support = J1979Mode09CanEvidenceExport.encode(report, ecu, adapter) ?: return null
        return try {
            val replay = J1979Mode09PortableReview.review(support.toString().toByteArray(Charsets.UTF_8))
            val types = replay.supportedInfoTypes.filter { it % 32 != 0 }
            val legacy = J1979Mode09CampaignPortableReview.IMPLEMENTED
            val catalogue = J1979Mode09CampaignPortableReview.IMPLEMENTED_V4
            val v2 = types.any { it in catalogue && it !in legacy }
            val implemented = types.filter { it in catalogue }
            val unknown = types.filterNot { it in catalogue }
            val observations = JSONArray()
            val observed = ArrayList<Int>()
            val refused = ArrayList<Int>()
            for (type in implemented) {
                val selected = encode(report, ecu, adapter, type)
                if (selected != null) {
                    observed.add(type)
                    observations.put(JSONObject()
                        .put("info_type", type)
                        .put("request_hex", selected.get("request_hex"))
                        .put("response_hex", selected.get("response_hex"))
                        .put("values", selected.get("values")))
                } else {
                    val request = "09%02X".format(java.util.Locale.ROOT, type)
                    val rows = ecu.steps.filter { it.requestHex == request }
                    // Do not export a mixture of successes, refusals or transport
                    // failures as a single conclusive refusal. The network
                    // campaign's final VIN check remains mandatory.
                    if (rows.isEmpty() || rows.size > 16) return null
                    val response = rows.map { it.responseHex }.distinct().singleOrNull() ?: return null
                    val record = ObdJ1979Mode09Data.decodeRefusal(request, response) ?: return null
                    if (record.responseHex != response || rows.any { row ->
                            val application = row.application
                            row.status != "NEGATIVE" || row.mode09Data != null ||
                                application == null || application.status != "NEGATIVE" ||
                                application.requestHex != request || application.responseHex != response ||
                                application.negativeResponseCode() == null
                        }) return null
                    refused.add(type)
                    observations.put(JSONObject().put("info_type", type)
                        .put("request_hex", record.requestHex)
                        .put("response_hex", record.responseHex)
                        .put("values", JSONArray()))
                }
            }
            val candidate = JSONObject(support.toString())
                .put("schema", when {
                    0x14 in types -> J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V4
                    refused.isNotEmpty() -> J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V3
                    v2 -> J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V2
                    else -> J1979Mode09CampaignPortableReview.SOURCE_SCHEMA
                })
                .put("result", if (refused.isNotEmpty()) "PARTIAL_INFO_TYPES" else "OBSERVED_IMPLEMENTED_INFO_TYPES")
                .put("observed_count", observed.size)
                .put("observations", observations)
                .put("unimplemented_info_types", JSONArray(unknown))
            val reviewed = J1979Mode09CampaignPortableReview.review(
                (candidate.toString() + "\n").toByteArray(Charsets.UTF_8))
            if (reviewed.requestCanId != replay.requestCanId ||
                reviewed.responseCanId != replay.responseCanId ||
                reviewed.observedInfoTypes != observed ||
                reviewed.refusedInfoTypes != refused ||
                reviewed.unimplementedInfoTypes != unknown) null else candidate
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    internal fun encode(
        report: J1979NetworkReport,
        ecu: J1979NetworkEcu,
        adapter: String,
        infoType: Int
    ): JSONObject? {
        if (infoType !in J1979Mode09CampaignPortableReview.IMPLEMENTED_V4) return null
        val support = J1979Mode09CanEvidenceExport.encode(report, ecu, adapter)
            ?: return null
        val supportReplay = try {
            J1979Mode09PortableReview.review(
                (support.toString() + "\n").toByteArray(Charsets.UTF_8))
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (infoType !in supportReplay.supportedInfoTypes ||
            supportReplay.responseCanId != ecu.responseId.toLong() ||
            supportReplay.requestCanId != ecu.requestId.toLong() ||
            supportReplay.source != "ELM327_PHYSICAL_CAN_LINK")
            return null

        // Repeated VIN reads are expected in this campaign. Only identical
        // positive application replies are eligible for a single-source proof;
        // a conflict is not silently resolved by choosing the latest value.
        val request = "%02X%02X".format(java.util.Locale.ROOT,9,infoType)
        val observations = ecu.steps.filter { it.requestHex == request }
        if (observations.isEmpty() || observations.size > 16 ||
            observations.any { it.status !in setOf("PASSED","RAW") || it.responseHex == null })
            return null
        val responses = observations.mapNotNull { it.responseHex }.distinct()
        if (responses.size != 1) return null
        val decoded = ObdJ1979Mode09Data.decodeLive(request, responses.single()) ?: return null
        // Do not filter away failed or inconsistent repeats before comparing.
        // Every selected exchange must support the same decoded observation.
        if (observations.any { it.mode09Data != decoded } ||
            decoded.values.isEmpty() || decoded.values.size > 255)
            return null

        val candidate = JSONObject()
            .put("schema", SCHEMA)
            .put("protocol", "SAE-J1979")
            .put("transport", "ISO-15765-4-CLASSIC-CAN")
            .put("source", "ELM327_PHYSICAL_CAN_LINK")
            .put("adapter", adapter)
            .put("requested_baud", support.getLong("requested_baud"))
            .put("ecu_tx_can_id", ecu.requestId.toLong())
            .put("ecu_rx_can_id", ecu.responseId.toLong())
            .put("result", "OBSERVED_INFO_TYPE")
            .put("info_type", infoType)
            .put("request_hex", decoded.requestHex)
            .put("response_hex", decoded.responseHex)
            .put("values", JSONArray(decoded.values))
            .put("availability", support)
            .put("vin_observed", JSONObject.NULL)
            .put("physical_vehicle_verified", false)
            .put("ecu_identity_verified", false)
            .put("permits_programming", false)
            .put("writes_executed", false)

        // A successful decoder and one availability page are insufficient for
        // export. Independently replay the complete nested physical evidence
        // using the same strict verifier that imports PC and Linux reports.
        return try {
            val verification = J1979Mode09PhysicalDataPortableReview.review(
                (candidate.toString() + "\n").toByteArray(Charsets.UTF_8))
            if (verification.source != "ELM327_PHYSICAL_CAN_LINK" ||
                verification.infoType != infoType ||
                verification.requestCanId != ecu.requestId.toLong() ||
                verification.responseCanId != ecu.responseId.toLong() ||
                verification.availabilityPages != supportReplay.pageCount ||
                verification.values != decoded.values) null else candidate
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
