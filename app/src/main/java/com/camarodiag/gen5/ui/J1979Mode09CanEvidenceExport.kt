package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.J1979NetworkEcu
import com.camarodiag.gen5.data.obd.J1979NetworkReport
import com.camarodiag.gen5.data.obd.ObdJ1979Mode09Data
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports exactly one independently observed ELM327 physical ECU's Mode 09
 * support-page observations into the Windows/Linux interoperable CAN schema.
 * A functional broadcast or merged responder inventory is not sufficient.
 *
 * Export is allowed only after the network campaign and target ECU completed
 * with the same independently observed VIN. It never authorizes programming
 * or claims that the vehicle was tested/qualified on genuine hardware.
 */
internal object J1979Mode09CanEvidenceExport {
    private fun readOnlyCommand(hex: String): Boolean {
        if (hex.length % 2 != 0 || hex.any { it !in '0'..'9' && it !in 'A'..'F' })
            return false
        return when (hex.length) {
            2 -> hex in setOf("03","07","0A")
            4 -> hex.startsWith("01") || hex.startsWith("06") ||
                hex.startsWith("09") ||
                (hex.startsWith("08") && (hex.substring(2).toIntOrNull(16) ?: 1) % 32 == 0)
            6 -> hex.startsWith("02") && hex.endsWith("00")
            else -> false
        }
    }

    internal data class PhysicalScope(val tx:Long,val rx:Long,val baud:Int)

    internal fun physicalScope(
        report: J1979NetworkReport,ecu:J1979NetworkEcu,adapter:String
    ):PhysicalScope? {
        val plan = report.plan
        if (plan.protocol !in 6..9 || !J1979Mode09PortableReview.validAdapterLabel(adapter) ||
            !plan.valid || !report.completed || !report.discovery.completed ||
            !report.discovery.requestSent ||
            report.discovery.protocol != plan.protocol ||
            report.discovery.observedProtocol != plan.protocol ||
            !ecu.completed || ecu.status != "PASSED" ||
            ecu.stopReason != null || report.stopReason != null ||
            report.discovery.stopReason != null ||
            ecu.observedVin != plan.vin ||
            ecu.steps.isEmpty() ||
            ecu.steps.any { !readOnlyCommand(it.requestHex) } ||
            report.ecus.singleOrNull { it.responseId == ecu.responseId } !== ecu ||
            !plan.selectedResponseIds.contains(ecu.responseId) ||
            !report.discovery.eligibleResponseIds.contains(ecu.responseId))
            return null

        // Rebuild identity from the actual application observations rather
        // than accepting a completed flag and a producer-supplied VIN.
        // Network campaigns may perform the initial PID 00 probe first.
        val identityRows = ecu.steps.withIndex().filter { it.value.requestHex == "0902" }
        if (identityRows.size < 2 ||
            identityRows.first().index > 1 ||
            ecu.steps.take(identityRows.first().index).any { it.requestHex != "0100" } ||
            identityRows.last().index != ecu.steps.lastIndex ||
            identityRows.any { (_, step) ->
                step.status != "PASSED" ||
                    step.responseHex?.let { ObdJ1979Mode09Data.decode("0902",it) }?.values != listOf(plan.vin)
            })
            return null

        val responder = report.discovery.responders.singleOrNull { it.responseId == ecu.responseId }
            ?: return null
        if (responder.status != "PASSED" || responder.requestId != ecu.requestId) return null

        val tx = ecu.requestId.toLong()
        val rx = ecu.responseId.toLong()
        val extended = plan.protocol == 7 || plan.protocol == 9
        if (!J1979Mode09PortableReview.physicalPair(tx, rx) ||
            (tx > 0x7FF) != extended)
            return null

        return PhysicalScope(tx,rx,if(plan.protocol==6||plan.protocol==7)500000 else 250000)
    }

    internal fun encode(
        report:J1979NetworkReport,ecu:J1979NetworkEcu,adapter:String
    ):JSONObject? {
        val scope=physicalScope(report,ecu,adapter)?:return null
        val tx=scope.tx
        val rx=scope.rx
        val availability = ecu.mode09Availability
        if (availability.status != "COMPLETE" ||
            availability.pages.size !in 1..8 ||
            availability.pages.any { it.responseHex.length != 12 })
            return null

        // The decoded inventory is independently replayed from ECU-local
        // chronological steps. The bytes below are those received, not
        // synthesized from a catalogue or from another responder.
        val pages = availability.pages
        val inventory = availability.supportedInfoTypes
        if (inventory.size > 256 || pages.sumOf { it.supportedInfoTypes.size } != inventory.size)
            return null
        val exchanges = JSONArray()
        for ((index, page) in pages.withIndex()) {
            if (page.baseInfoType != index * 32 ||
                page.requestHex != "%02X%02X".format(java.util.Locale.ROOT, 9, index * 32) ||
                (index + 1 < pages.size && !page.hasNextPage) ||
                (index == pages.lastIndex && page.hasNextPage))
                return null
            exchanges.put(JSONObject()
                .put("page_base", page.baseInfoType)
                .put("request_hex", page.requestHex)
                .put("response_hex", page.responseHex))
        }
        // Complete network status and a stable VIN were prerequisites for
        // export, but no source-provided VIN is used to forge identity.
        val candidate = JSONObject()
            .put("schema", J1979Mode09PortableReview.SOURCE_SCHEMA)
            .put("protocol", "SAE-J1979")
            .put("transport", "ISO-15765-4-CLASSIC-CAN")
            .put("adapter", adapter)
            .put("requested_baud", scope.baud)
            .put("ecu_tx_can_id", tx)
            .put("ecu_rx_can_id", rx)
            .put("source", "ELM327_PHYSICAL_CAN_LINK")
            .put("result", "OBSERVED_SUPPORT_PAGES")
            .put("page_count", pages.size)
            .put("supported_info_types", JSONArray(inventory))
            .put("exchanges", exchanges)
            .put("vin_observed", JSONObject.NULL)
            .put("physical_vehicle_verified", false)
            .put("ecu_identity_verified", false)
            .put("permits_programming", false)
            .put("writes_executed", false)

        // The portable verifier is independent of this exporter. Never make a
        // file selectable in the UI unless it replays byte-for-byte as a
        // complete ECU-local CAN report under the same schema as both PCs.
        return try {
            val proof = J1979Mode09PortableReview.review(
                (candidate.toString() + "\n").toByteArray(Charsets.UTF_8))
            if (proof.source != "ELM327_PHYSICAL_CAN_LINK" ||
                proof.pageCount != pages.size ||
                proof.requestCanId != tx ||
                proof.responseCanId != rx ||
                proof.supportedInfoTypes != inventory)
                null
            else candidate
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
