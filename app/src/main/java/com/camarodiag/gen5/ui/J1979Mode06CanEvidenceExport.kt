package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.J1979Mode06Portable
import com.camarodiag.gen5.data.obd.J1979NetworkEcu
import com.camarodiag.gen5.data.obd.J1979NetworkReport
import com.camarodiag.gen5.data.obd.ObdCanMonitorRecords
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Read-only Mode 06 physical evidence from a completed ECU-scoped ELM327
 * campaign. Source fields are the exact application bytes retained by the
 * campaign, never reconstructed or attributed to another CAN responder.
 * Numeric monitor limits do not constitute a monitor-completion verdict.
 */
internal object J1979Mode06CanEvidenceExport {
    internal fun encode(
        report:J1979NetworkReport,ecu:J1979NetworkEcu,
        adapter:String,mid:Int
    ):JSONObject? = if(mid in 1..255 && mid%32!=0) build(report,ecu,adapter,mid) else null

    internal fun encodeInventory(report:J1979NetworkReport,ecu:J1979NetworkEcu,adapter:String):JSONObject? =
        build(report,ecu,adapter,null)

    internal fun encodeCampaign(report:J1979NetworkReport,ecu:J1979NetworkEcu,adapter:String):JSONObject? {
        val root=encodeInventory(report,ecu,adapter)?:return null
        val support=root.getJSONArray("supported_mids")
        val mids=(0 until support.length()).map{support.getInt(it)}.filter{it%32!=0}
        val rows=JSONArray()
        var records=0
        for(mid in mids){
            val request="06%02X".format(Locale.ROOT,mid)
            val step=ecu.steps.singleOrNull{it.requestHex==request}?:return null
            if(step.status !in setOf("PASSED","RAW"))return null
            val response=step.responseHex?:return null
            if(response.length>8190)return null
            val decoded=ObdCanMonitorRecords.project(request,response,"PASSED")
            if(decoded.size !in 1..454||decoded.any{it.result.mid!=mid})return null
            records+=decoded.size
            rows.put(JSONObject().put("mid",mid).put("request_hex",request)
                .put("response_hex",response).put("record_count",decoded.size))
        }
        root.put("schema",J1979Mode06PortableReview.CAMPAIGN_SCHEMA)
            .put("result","OBSERVED_ALL_ADVERTISED_MONITORS")
            .put("monitor_count",mids.size).put("record_count",records).put("observations",rows)
        return try{
            val review=J1979Mode06PortableReview.review((root.toString()+"\n").toByteArray(Charsets.UTF_8))
            root.takeIf{review.campaignOnly&&review.monitorCount==mids.size&&review.recordCount==records}
        }catch(_:IllegalArgumentException){null}
    }

    private fun build(report:J1979NetworkReport,ecu:J1979NetworkEcu,adapter:String,mid:Int?):JSONObject? {
        // Full read-only campaign, stable VIN, exact physical responder,
        // observed connector protocol and ECU identity context are required.
        val scope=J1979Mode09CanEvidenceExport.physicalScope(report,ecu,adapter)
            ?:return null
        val inv=ecu.inventories.singleOrNull { it.mode==6 }?:return null
        if(inv.status!="COMPLETE" || inv.pages !in 1..8 ||
           inv.advertised.size>255 || (mid!=null && mid !in inv.advertised))return null

        val pages=JSONArray()
        val observed=ArrayList<Int>(255)
        for(index in 0 until inv.pages) {
            val base=index*32
            val request="06%02X".format(Locale.ROOT,base)
            val matching=ecu.steps.filter { it.requestHex==request }
            if(matching.size!=1)return null
            val valid=matching.filter { step ->
                step.status=="PASSED" &&
                step.responseHex?.let { reply ->
                    J1979Mode06Portable.availability(request,reply)!=null
                }==true
            }
            if(valid.size!=1)return null
            val response=valid.single().responseHex?:return null
            val page=J1979Mode06Portable.availability(request,response)?:return null
            @Suppress("UNCHECKED_CAST")
            val types=page["monitor_ids"] as List<Int>
            val next=page["next_page_advertised"] as Boolean
            if(index+1<inv.pages && !next ||
               index+1==inv.pages && next)return null
            observed.addAll(types)
            pages.put(JSONObject()
                .put("base_mid",base)
                .put("request_hex",request)
                .put("response_hex",response))
        }
        if(observed!=inv.advertised || observed.size>255)return null

        val common=JSONObject()
            .put("protocol","SAE-J1979").put("transport","ISO-15765-4-CLASSIC-CAN")
            .put("source","ELM327_PHYSICAL_CAN_LINK").put("adapter",adapter)
            .put("requested_baud",scope.baud).put("ecu_tx_can_id",scope.tx).put("ecu_rx_can_id",scope.rx)
            .put("supported_mids",JSONArray(observed)).put("availability",pages)
            .put("vin_observed",JSONObject.NULL).put("physical_vehicle_verified",false)
            .put("ecu_identity_verified",false).put("monitor_verdict",JSONObject.NULL)
            .put("permits_programming",false).put("writes_executed",false)
        if(mid==null) {
            val candidate=common.put("schema",J1979Mode06PortableReview.INVENTORY_SCHEMA)
                .put("result","OBSERVED_SUPPORT_PAGES").put("page_count",inv.pages)
            return try {
                val review=J1979Mode06PortableReview.review(candidate.toString().toByteArray(Charsets.UTF_8))
                candidate.takeIf { review.inventoryOnly && review.supportedMids==observed &&
                    review.requestCanId==scope.tx && review.responseCanId==scope.rx }
            }catch(_:IllegalArgumentException){null}
        }
        val request="06%02X".format(Locale.ROOT,mid)
        val matching=ecu.steps.filter { it.requestHex==request }
        if(matching.size!=1)return null
        val hits=matching.filter { step ->
            step.status in setOf("PASSED","RAW") &&
            step.responseHex?.let { reply ->
                ObdCanMonitorRecords.project(request,reply,"PASSED").isNotEmpty()
            }==true
        }
        if(hits.size!=1)return null
        val response=hits.single().responseHex?:return null
        val tests=ObdCanMonitorRecords.project(request,response,"PASSED")
        if(tests.size !in 1..454 || tests.any { it.result.mid!=mid })return null

        val records=JSONArray()
        for((index,entry) in tests.withIndex()) {
            val test=entry.result
            val scaled=test.scaled()?.let { value ->
                JSONObject().put("definition","ISO15031-5:2006-ANNEX-E-SUBSET")
                    .put("unit",value.unit)
                    .put("value",value.value)
                    .put("minimum",value.minimum)
                    .put("maximum",value.maximum)
                    .put("numeric_relation",value.numericRelation)
                    .put("monitor_verdict",JSONObject.NULL)
            }?:JSONObject.NULL
            records.put(JSONObject()
                .put("record_index",index).put("monitor_id",test.mid)
                .put("test_id",test.tid).put("unit_scaling_id",test.uasid)
                .put("value_encoded",test.value)
                .put("minimum_encoded",test.minimum)
                .put("maximum_encoded",test.maximum)
                .put("scaled",scaled))
        }

        val candidate=common
            .put("schema",J1979Mode06PortableReview.SOURCE_SCHEMA)
            .put("result","OBSERVED_MONITOR_TESTS")
            .put("selected_mid",mid).put("request_hex",request)
            .put("response_hex",response).put("records",records)

        // A candidate is not offered to the UI until a separate decoder
        // has independently replayed its exact bitmap/test record bytes.
        return try {
            val review=J1979Mode06PortableReview.review(
                (candidate.toString()+"\n").toByteArray(Charsets.UTF_8))
            if(review.source=="ELM327_PHYSICAL_CAN_LINK" &&
               review.mid==mid && review.recordCount==tests.size &&
               review.availabilityPages==inv.pages &&
               review.requestCanId==ecu.requestId.toLong() &&
               review.responseCanId==ecu.responseId.toLong())candidate else null
        }catch(_:IllegalArgumentException){null}
    }
}
