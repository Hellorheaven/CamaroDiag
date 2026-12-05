package com.camarodiag.gen5.ui

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class J1979Mode06PortableReviewTest {
    private fun physical():JSONObject {
        val monitor=JSONObject()
            .put("record_index",0).put("monitor_id",33)
            .put("test_id",128).put("unit_scaling_id",36)
            .put("value_encoded",100).put("minimum_encoded",0)
            .put("maximum_encoded",200)
            .put("scaled",JSONObject()
                .put("definition","ISO15031-5:2006-ANNEX-E-SUBSET")
                .put("unit","count").put("value",100)
                .put("minimum",0).put("maximum",200)
                .put("numeric_relation","WITHIN")
                .put("monitor_verdict",JSONObject.NULL))
        return JSONObject()
            .put("schema",J1979Mode06PortableReview.SOURCE_SCHEMA)
            .put("protocol","SAE-J1979")
            .put("transport","ISO-15765-4-CLASSIC-CAN")
            .put("source","J2534_PHYSICAL_CAN_LINK")
            .put("adapter","SYNTHETIC_J2534")
            .put("requested_baud",500000)
            .put("ecu_tx_can_id",2016).put("ecu_rx_can_id",2024)
            .put("result","OBSERVED_MONITOR_TESTS")
            .put("selected_mid",33)
            .put("request_hex","0621")
            .put("response_hex","462180240064000000C8")
            .put("supported_mids",JSONArray(listOf(1,32,33)))
            .put("availability",JSONArray()
                .put(JSONObject().put("base_mid",0)
                    .put("request_hex","0600").put("response_hex","460080000001"))
                .put(JSONObject().put("base_mid",32)
                    .put("request_hex","0620").put("response_hex","462080000000")))
            .put("records",JSONArray().put(monitor))
            .put("vin_observed",JSONObject.NULL)
            .put("physical_vehicle_verified",false)
            .put("ecu_identity_verified",false)
            .put("monitor_verdict",JSONObject.NULL)
            .put("permits_programming",false)
            .put("writes_executed",false)
    }
    private fun read(json:JSONObject)=J1979Mode06PortableReview.review(
        (json.toString()+"\n").toByteArray(Charsets.UTF_8))
    private fun reject(json:JSONObject){
        try{read(json);fail("Altered Mode 06 physical evidence accepted")}
        catch(_:IllegalArgumentException){}
    }
    @Test fun replaysAllPhysicalPagesAndMonitorValues() {
        val evidence=physical()
        val result=read(evidence)
        assertEquals(33,result.mid)
        assertEquals(2,result.availabilityPages)
        assertEquals(1,result.recordCount)
        assertEquals(2016L,result.requestCanId)
        assertEquals(2024L,result.responseCanId)
        assertEquals(64,result.sourceSha256.length)
        val output=JSONObject(result.json)
        assertEquals("CONSISTENT_OFFLINE",output.getString("result"))
        assertEquals(result.sourceSha256,output.getString("source_sha256"))
        assertFalse(output.getBoolean("physical_vehicle_verified"))
        assertFalse(output.getBoolean("authenticity_verified"))
        assertTrue(output.isNull("monitor_verdict"))
    }
    @Test fun replaysFullSizePhysicalMonitorPayload() {
        val evidence=physical()
        val prototype=evidence.getJSONArray("records").getJSONObject(0).toString()
        val rows=JSONArray()
        val raw=StringBuilder("46")
        repeat(454){i->
            val tid=i%256
            raw.append("21%02X240064000000C8".format(java.util.Locale.ROOT,tid))
            rows.put(JSONObject(prototype).put("record_index",i).put("test_id",tid))
        }
        evidence.put("response_hex",raw.toString()).put("records",rows)
        assertTrue(evidence.toString().toByteArray().size>64*1024)
        assertEquals(454,read(evidence).recordCount)
    }
    @Test fun replaysCompleteCampaignAndRejectsMissingOrReorderedMids(){
        val root=physical().apply {
            for(key in listOf("selected_mid","request_hex","response_hex","records"))remove(key)
            put("schema",J1979Mode06PortableReview.CAMPAIGN_SCHEMA)
            put("result","OBSERVED_ALL_ADVERTISED_MONITORS")
            put("page_count",2);put("monitor_count",2);put("record_count",2)
            put("observations",JSONArray()
                .put(JSONObject().put("mid",1).put("request_hex","0601")
                    .put("response_hex","460180240064000000C8").put("record_count",1))
                .put(JSONObject().put("mid",33).put("request_hex","0621")
                    .put("response_hex","462180240064000000C8").put("record_count",1)))
        }
        val review=read(root)
        val original=root.toString().toByteArray(Charsets.UTF_8)
        val extracted=J1979Mode06PortableReview.extractCampaignMid(original,33)
        val selected=J1979Mode06PortableReview.review(extracted.toByteArray(Charsets.UTF_8))
        assertEquals(33,selected.mid);assertEquals(1,selected.recordCount)
        assertEquals(review.requestCanId,selected.requestCanId)
        assertEquals(review.responseCanId,selected.responseCanId)
        assertFalse(selected.campaignOnly);assertFalse(selected.inventoryOnly)
        val first=JSONObject(J1979Mode06PortableReview.extractCampaignMid(original,1))
        assertEquals("0601",first.getString("request_hex"))
        assertEquals("460180240064000000C8",first.getString("response_hex"))
        for(mid in listOf(0,32,34,256)){
            try{J1979Mode06PortableReview.extractCampaignMid(original,mid);fail("Unadvertised/page MID accepted")}
            catch(_:IllegalArgumentException){}
        }
        val foreign=JSONObject(root.toString())
        foreign.getJSONArray("observations").getJSONObject(0).put("response_hex","462180240064000000C8")
        try{J1979Mode06PortableReview.extractCampaignMid(foreign.toString().toByteArray(),33);fail("Invalid unrelated MID ignored")}
        catch(_:IllegalArgumentException){}
        assertTrue(review.campaignOnly)
        assertEquals(2,review.monitorCount);assertEquals(2,review.recordCount)
        reject(JSONObject(root.toString()).put("record_count",3))
        reject(JSONObject(root.toString()).put("monitor_count",1))
        val altered=JSONObject(root.toString())
        altered.getJSONArray("observations").getJSONObject(1).put("mid",1)
        reject(altered)
    }
    @Test fun replaysInventoryWithoutSelectedMonitor() {
        val evidence=physical().apply {
            put("schema",J1979Mode06PortableReview.INVENTORY_SCHEMA)
            put("result","OBSERVED_SUPPORT_PAGES")
            put("page_count",2)
            for(key in listOf("selected_mid","request_hex","response_hex","records"))remove(key)
        }
        val result=read(evidence)
        assertTrue(result.inventoryOnly)
        assertEquals(listOf(1,32,33),result.supportedMids)
        assertEquals(0,result.recordCount)
        assertEquals(J1979Mode06PortableReview.INVENTORY_REVIEW_SCHEMA,JSONObject(result.json).getString("schema"))
        assertEquals(64,result.sourceSha256.length)
        reject(JSONObject(evidence.toString()).put("page_count",3))
        reject(JSONObject(evidence.toString()).put("selected_mid",33))
        reject(JSONObject(evidence.toString()).put("supported_mids",JSONArray(listOf(1,32,34))))
        assertTrue(read(JSONObject(evidence.toString()).put("source","SOCKETCAN_PHYSICAL_LINK")
            .put("adapter","SocketCAN:can0")).inventoryOnly)
    }
    @Test fun replaysLinuxSocketCanSource() {
        val evidence=physical().put("source","SOCKETCAN_PHYSICAL_LINK")
            .put("adapter","SocketCAN:can0")
        assertEquals("SOCKETCAN_PHYSICAL_LINK",read(evidence).source)
        reject(evidence.put("adapter","somewhere else"))
    }
    @Test fun replaysPhysicalElm327EcuCapture() {
        val evidence=physical().put("source","ELM327_PHYSICAL_CAN_LINK")
            .put("adapter","ANDROID_ELM327")
        val verification=read(evidence)
        assertEquals("ELM327_PHYSICAL_CAN_LINK",verification.source)
        assertEquals(33,verification.mid)
        assertEquals(1,verification.recordCount)
    }
    @Test fun rejectsUnadvertisedOrMutatedPhysicalMonitor() {
        reject(physical().put("selected_mid",4294967329L))
        reject(physical().put("selected_mid",34))
        reject(physical().put("response_hex","462180240065000000C8"))
        reject(physical().put("request_hex","0622"))
        reject(physical().put("supported_mids",JSONArray(listOf(1,32,34))))
        val alteredPage=physical()
        alteredPage.getJSONArray("availability").getJSONObject(1)
            .put("response_hex","462000000000")
        reject(alteredPage)
        reject(physical().put("ecu_rx_can_id",2025))
        reject(physical().put("requested_baud",125000))
        reject(physical().put("physical_vehicle_verified",true))
        reject(physical().put("monitor_verdict","PASSED"))
        reject(physical().put("permits_programming",true))
        reject(physical().put("vin_observed","INVENTED"))
        reject(physical().put("source","UNVERIFIED"))
        reject(physical().put("new_field","INJECTED"))
        val forged=physical()
        forged.getJSONArray("records").getJSONObject(0)
            .getJSONObject("scaled").put("value",101)
        reject(forged)
    }
    @Test fun refusesDuplicatesAndInvalidSourceBytes() {
        val original=physical().toString()
        val duplicate=original.replaceFirst("\"schema\":",
            "\"schema\":\"UNKNOWN\",\"schema\":")
        try{
            J1979Mode06PortableReview.review(duplicate.toByteArray())
            fail("Duplicate JSON field accepted")
        }catch(_:IllegalArgumentException){}
        for(payload in listOf((original+" {}").toByteArray(Charsets.UTF_8),
            byteArrayOf(0x7B,0x22,0xFF.toByte()),
            ByteArray(J1979Mode06PortableReview.MAX_REPORT_BYTES+1))) {
            try{J1979Mode06PortableReview.review(payload);fail("Invalid source accepted")}
            catch(_:IllegalArgumentException){}
        }
    }
}
