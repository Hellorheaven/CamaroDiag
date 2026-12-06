package com.camarodiag.gen5.ui

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class J1979PidPortableEvidenceTest {
    private fun fixture()=JSONObject()
        .put("schema",J1979PidPortableEvidence.SOURCE_SCHEMA)
        .put("protocol","SAE-J1979").put("transport","ISO-15765-4-CLASSIC-CAN")
        .put("source","SOCKETCAN_PHYSICAL_LINK").put("adapter","SocketCAN:can0")
        .put("requested_baud",500000).put("ecu_tx_can_id",2016).put("ecu_rx_can_id",2024)
        .put("result","OBSERVED_SUPPORT_PAGES").put("mode",2).put("freeze_frame",7)
        .put("page_count",2).put("supported_pids",JSONArray(listOf(1,32,33)))
        .put("exchanges",JSONArray()
            .put(JSONObject().put("page_base",0).put("request_hex","020007").put("response_hex","42000780000001"))
            .put(JSONObject().put("page_base",32).put("request_hex","022007").put("response_hex","42200780000000")))
        .put("vin_observed",JSONObject.NULL).put("physical_vehicle_verified",false)
        .put("ecu_identity_verified",false).put("permits_programming",false).put("writes_executed",false)
    private fun review(value:JSONObject)=J1979PidPortableEvidence.review(value.toString().toByteArray())
    private fun reject(value:JSONObject){
        try{review(value);fail("Invalid PID report accepted")}catch(_:IllegalArgumentException){}
    }
    @Test fun importsLinuxAndWindowsMode02FrameEvidence(){
        val proof=review(fixture())
        assertEquals(2,proof.mode)
        assertEquals(7,proof.frame)
        assertEquals(listOf(1,32,33),proof.supported)
        assertEquals(64,proof.sourceSha256.length)
        val json=JSONObject(proof.json)
        assertFalse(json.getBoolean("authenticity_verified"))
        assertFalse(json.getBoolean("permits_programming"))
        assertEquals(proof.supported,review(fixture().put("source","J2534_PHYSICAL_CAN_LINK").put("adapter","J2534")).supported)
        assertEquals(proof.supported,review(fixture().put("source","ELM327_PHYSICAL_CAN_LINK").put("adapter","ELM327:profile=6")).supported)
    }
    private fun controlFixture()=fixture().apply {
        put("schema",J1979PidPortableEvidence.MODE08_SOURCE)
        put("mode",8)
        put("freeze_frame",JSONObject.NULL)
        remove("supported_pids")
        put("supported_tests",JSONArray(listOf(1,34)))
        put("exchanges",JSONArray()
            .put(JSONObject().put("page_base",0).put("request_hex","0800").put("response_hex","480080000001"))
            .put(JSONObject().put("page_base",32).put("request_hex","0820").put("response_hex","482040000000")))
    }
    @Test fun mode08ReviewsOnlyControlIdentifiersNotContinuationPages(){
        val proof=review(controlFixture())
        assertEquals(8,proof.mode)
        assertNull(proof.frame)
        assertEquals(listOf(1,34),proof.supported)
        val json=JSONObject(proof.json)
        assertEquals(J1979PidPortableEvidence.MODE08_REVIEW,json.getString("schema"))
        assertFalse(json.has("supported_pids"))
        assertFalse(json.getBoolean("permits_programming"))
        reject(controlFixture().put("supported_tests",JSONArray(listOf(1,32,34))))
        reject(controlFixture().put("freeze_frame",0))
        val unsafe=controlFixture()
        unsafe.getJSONArray("exchanges").getJSONObject(0).put("request_hex","0801")
        reject(unsafe)
        reject(controlFixture().put("schema",J1979PidPortableEvidence.SOURCE_SCHEMA))
    }
    @Test fun integerOnlyEvidenceRejectsNoncanonicalWireNumbers(){
        val raw=fixture().toString()
        for((before,after) in listOf(
            "\"page_base\":0" to "\"page_base\":-0",
            "\"freeze_frame\":7" to "\"freeze_frame\":7.0",
            "\"requested_baud\":500000" to "\"requested_baud\":5e5"
        )){
            assertTrue(raw.contains(before))
            try{
                J1979PidPortableEvidence.review(raw.replace(before,after).toByteArray())
                fail("Noncanonical integer token accepted")
            }catch(_:IllegalArgumentException){}
        }
        assertEquals(7,review(fixture()).frame)
        // Mode 06 engineering values retain the original decimal grammar.
        StrictEvidenceJson("""{"minimum":-1.25,"maximum":2e3}""").validate()
    }
    @Test fun refusesForgedSelectorsSourcesAndInventory(){
        reject(fixture().put("freeze_frame",8))
        reject(fixture().put("mode",1))
        reject(fixture().put("ecu_rx_can_id",2025))
        reject(fixture().put("page_count",1))
        reject(fixture().put("supported_pids",JSONArray(listOf(1,32,34))))
        reject(fixture().put("adapter","SocketCAN:bad/name"))
        reject(fixture().put("physical_vehicle_verified",true))
        reject(fixture().put("source","ELM327_PHYSICAL_CAN_LINK").put("adapter","ELM327:profile=7"))
        val altered=fixture()
        altered.getJSONArray("exchanges").getJSONObject(0).put("response_hex","42000780000000")
        reject(altered)
        try{
            J1979PidPortableEvidence.review(fixture().toString().replace("\"mode\":2","\"mode\":1,\"mode\":2").toByteArray())
            fail("Duplicate mode accepted")
        }catch(_:IllegalArgumentException){}
    }
}
