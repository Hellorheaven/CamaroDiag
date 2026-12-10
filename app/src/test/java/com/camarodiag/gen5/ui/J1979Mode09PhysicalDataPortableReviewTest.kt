package com.camarodiag.gen5.ui

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class J1979Mode09PhysicalDataPortableReviewTest {
    // Include a VIN byte with an A-F hex digit so lowercase corruption actually changes the wire.
    private val vin="1G1FA1RZXR0123456"
    private val vinReply="490201"+vin.toByteArray(Charsets.US_ASCII)
        .joinToString("") { "%02X".format(it.toInt() and 255) }
    private fun support():JSONObject=JSONObject()
        .put("schema",J1979Mode09PortableReview.SOURCE_SCHEMA)
        .put("protocol","SAE-J1979")
        .put("transport","ISO-15765-4-CLASSIC-CAN")
        .put("adapter","TEST_VCI").put("requested_baud",500000)
        .put("ecu_tx_can_id",2016).put("ecu_rx_can_id",2024)
        .put("source","J2534_PHYSICAL_CAN_LINK")
        .put("result","OBSERVED_SUPPORT_PAGES")
        .put("page_count",1)
        .put("supported_info_types",JSONArray(listOf(2,4)))
        .put("exchanges",JSONArray().put(JSONObject()
            .put("page_base",0).put("request_hex","0900")
            .put("response_hex","490050000000")))
        .put("vin_observed",JSONObject.NULL)
        .put("physical_vehicle_verified",false)
        .put("ecu_identity_verified",false)
        .put("permits_programming",false)
        .put("writes_executed",false)
    private fun evidence():JSONObject=JSONObject()
        .put("schema",J1979Mode09PhysicalDataPortableReview.SOURCE_SCHEMA)
        .put("protocol","SAE-J1979")
        .put("transport","ISO-15765-4-CLASSIC-CAN")
        .put("source","J2534_PHYSICAL_CAN_LINK")
        .put("adapter","TEST_VCI").put("requested_baud",500000)
        .put("ecu_tx_can_id",2016).put("ecu_rx_can_id",2024)
        .put("result","OBSERVED_INFO_TYPE").put("info_type",2)
        .put("request_hex","0902").put("response_hex",vinReply)
        .put("values",JSONArray(listOf(vin)))
        .put("availability",support())
        .put("vin_observed",JSONObject.NULL)
        .put("physical_vehicle_verified",false)
        .put("ecu_identity_verified",false)
        .put("permits_programming",false)
        .put("writes_executed",false)
    private fun replay(payload:JSONObject)=
        J1979Mode09PhysicalDataPortableReview.review(
            (payload.toString()+"\n").toByteArray(Charsets.UTF_8))
    private fun reject(report:JSONObject){
        try{replay(report);fail("Altered evidence was accepted")}
        catch(_:IllegalArgumentException){}
    }

    @Test fun independentDataAndSupportReplayComputesSourceDigest(){
        val accepted=replay(evidence())
        assertEquals("J2534_PHYSICAL_CAN_LINK",accepted.source)
        assertEquals(2,accepted.infoType)
        assertEquals(listOf(vin),accepted.values)
        assertEquals(1,accepted.availabilityPages)
        assertEquals(2016L,accepted.requestCanId)
        assertEquals(2024L,accepted.responseCanId)
        assertEquals(64,accepted.sourceSha256.length)
        val output=JSONObject(accepted.json)
        assertEquals("CONSISTENT_OFFLINE",output.getString("result"))
        assertFalse(output.getBoolean("authenticity_verified"))
        assertFalse(output.getBoolean("physical_vehicle_verified"))
        assertFalse(output.getBoolean("permits_programming"))
    }

    @Test fun replaysFullCountCalidReportWithoutForgedValues() {
        val ids = (1..255).map { "CAL%013d".format(java.util.Locale.ROOT, it) }
        val raw = "4904FF" + ids.joinToString("").encodeToByteArray()
            .joinToString("") { "%02X".format(it.toInt() and 255) }
        val report = evidence().put("info_type",4).put("request_hex","0904")
            .put("response_hex",raw).put("values",JSONArray(ids))
        assertEquals(ids,replay(report).values)
        reject(JSONObject(report.toString()).put("response_hex",raw.dropLast(2)))
        val forged=ids.toMutableList()
        forged[254]="FORGED"
        reject(JSONObject(report.toString()).put("values",JSONArray(forged)))
    }

    @Test fun replaysExtendedIptAndRejectsCounterForgery(){
        val counters=ByteArray(35)
        counters[0]=0x49; counters[1]=8; counters[2]=16
        counters[4]=10; counters[6]=20; counters[8]=3; counters[10]=6
        val record=counters.joinToString("") { "%02X".format(it.toInt() and 255) }
        val base=evidence()
        base.put("info_type",8).put("request_hex","0908")
            .put("response_hex",record)
            .put("values",JSONArray(listOf(
                "general_denominator=10","ignition_cycles=20","catalyst-bank-1=3/6",
                "catalyst-bank-2=0/0","oxygen-sensor-bank-1=0/0",
                "oxygen-sensor-bank-2=0/0","egr-vvt=0/0",
                "secondary-air=0/0","evap=0/0"
            )))
        base.getJSONObject("availability")
            .put("supported_info_types",JSONArray(listOf(2,4,8)))
            .getJSONArray("exchanges").getJSONObject(0)
            .put("response_hex","490051000000")
        val proof=replay(base)
        assertEquals(8,proof.infoType)
        assertEquals(9,proof.values.size)
        assertEquals("catalyst-bank-1=3/6",proof.values[2])
        reject(JSONObject(base.toString()).put("values",
            JSONArray(listOf("MONITOR_PASSED"))))
        val wrong=JSONObject(base.toString())
        wrong.getJSONObject("availability").put("supported_info_types",
            JSONArray(listOf(2,4)))
        reject(wrong)
    }

    @Test fun nestedIntegerTokensAreValidatedBeforeReserialization(){
        val single=evidence().toString()
        val multiple=campaign().toString()
        for((raw,review) in listOf(
            single to { bytes:ByteArray -> J1979Mode09PhysicalDataPortableReview.review(bytes); Unit },
            multiple to { bytes:ByteArray -> J1979Mode09CampaignPortableReview.review(bytes); Unit }
        )){
            for((before,after) in listOf(
                "\"page_base\":0" to "\"page_base\":-0",
                "\"page_count\":1" to "\"page_count\":1.0",
                "\"requested_baud\":500000" to "\"requested_baud\":5e5"
            )){
                assertTrue(raw.contains(before))
                val changed=raw.replace(before,after)
                assertTrue(runCatching { review(changed.toByteArray()) }.isFailure)
            }
            review(raw.toByteArray())
        }
    }

    @Test fun nestedAvailabilityCannotCoerceNumericHexToWireEvidence(){
        val altered=evidence()
        altered.getJSONObject("availability").getJSONArray("exchanges").getJSONObject(0)
            .put("response_hex",490050000000L)
        reject(altered)
        val campaignWithNumericReply=campaign()
        campaignWithNumericReply.getJSONArray("exchanges").getJSONObject(0)
            .put("response_hex",490080000000L)
        campaignWithNumericReply.put("supported_info_types",JSONArray(listOf(1)))
            .put("observed_count",0).put("observations",JSONArray())
        rejectCampaign(campaignWithNumericReply)
        assertEquals(2,replay(evidence()).infoType)
    }

    @Test fun rejectsForgeryAndCrossEcuScope(){
        reject(evidence().put("info_type",4))
        reject(evidence().put("values",JSONArray(listOf("INVENTED"))))
        reject(evidence().put("response_hex","490201"))
        val lowercaseReply = vinReply.lowercase(java.util.Locale.ROOT)
        assertNotEquals(vinReply, lowercaseReply)
        reject(evidence().put("response_hex",lowercaseReply))
        reject(evidence().put("ecu_rx_can_id",2025))
        reject(evidence().put("requested_baud",250000))
        reject(evidence().put("source","SOCKETCAN_PHYSICAL_LINK"))
        reject(evidence().put("physical_vehicle_verified",true))
        reject(evidence().put("ecu_identity_verified",true))
        reject(evidence().put("writes_executed",true))
        reject(evidence().put("permits_programming",true))
        reject(evidence().put("vin_observed",vin))
        reject(evidence().put("adapter",1))
        // JSONObject normalizes 2.0 to 2 when serializing; test the actual noncanonical wire token.
        val decimalType = evidence().toString().replace("\"info_type\":2", "\"info_type\":2.0")
        assertTrue(decimalType.contains("\"info_type\":2.0"))
        try {
            J1979Mode09PhysicalDataPortableReview.review(decimalType.toByteArray(Charsets.UTF_8))
            fail("Noncanonical decimal InfoType accepted")
        } catch (_: IllegalArgumentException) {}
        reject(evidence().put("unexpected","other"))
        val tampered=evidence()
        tampered.getJSONObject("availability").put("supported_info_types",JSONArray(listOf(4)))
        reject(tampered)
        val differentEcu=evidence()
        differentEcu.getJSONObject("availability").put("ecu_rx_can_id",2025)
        reject(differentEcu)
    }

    private fun campaign(): JSONObject = support()
        .put("schema", J1979Mode09CampaignPortableReview.SOURCE_SCHEMA)
        .put("result", "OBSERVED_IMPLEMENTED_INFO_TYPES")
        .put("supported_info_types", JSONArray(listOf(1,2,6)))
        .put("exchanges",JSONArray().put(JSONObject().put("page_base",0)
            .put("request_hex","0900").put("response_hex","4900C4000000")))
        .put("observed_count",2)
        .put("unimplemented_info_types",JSONArray(listOf(1)))
        .put("observations",JSONArray()
            .put(JSONObject().put("info_type",2).put("request_hex","0902")
                .put("response_hex",vinReply).put("values",JSONArray(listOf(vin))))
            .put(JSONObject().put("info_type",6).put("request_hex","0906")
                .put("response_hex","49060112345678").put("values",JSONArray(listOf("12345678")))))

    private fun rejectCampaign(source: JSONObject) {
        try {
            J1979Mode09CampaignPortableReview.review(source.toString().toByteArray())
            fail("Forged campaign accepted")
        } catch (_: IllegalArgumentException) {}
    }

    @Test fun extendedCampaignReplaysOnlyWithItsDeclaredCatalogueRevision() {
        val old=campaign().put("supported_info_types",JSONArray(listOf(1,2,6,16,17,18)))
        old.getJSONArray("exchanges").getJSONObject(0).put("response_hex","4900C401C000")
        old.put("unimplemented_info_types",JSONArray(listOf(1,16,17,18)))
        assertEquals(listOf(2,6),J1979Mode09CampaignPortableReview.review(old.toString().toByteArray()).observedInfoTypes)
        val newer=JSONObject(old.toString()).put("schema",J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V2)
            .put("observed_count",5).put("unimplemented_info_types",JSONArray(listOf(1)))
        for((type,reply,value) in listOf(
            Triple(16,"49100102","2"),Triple(17,"4911014754525F3030312E303032","GTR_001.002"),
            Triple(18,"4912010956","2390"))){
            newer.getJSONArray("observations").put(JSONObject().put("info_type",type)
                .put("request_hex","09%02X".format(type)).put("response_hex",reply)
                .put("values",JSONArray(listOf(value))))
        }
        val bytes=newer.toString().toByteArray()
        assertEquals(listOf(2,6,16,17,18),J1979Mode09CampaignPortableReview.review(bytes).observedInfoTypes)
        assertEquals(listOf("2390"),J1979Mode09PhysicalDataPortableReview.review(
            J1979Mode09CampaignPortableReview.extract(bytes,18).toByteArray()).values)
        rejectCampaign(JSONObject(newer.toString()).put("schema",J1979Mode09CampaignPortableReview.SOURCE_SCHEMA))
        rejectCampaign(JSONObject(old.toString()).put("schema",J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V2))
    }

    @Test fun evapV4CampaignKeepsHistoricalMembershipAndSupportsRefusals() {
        val old=campaign().put("supported_info_types",JSONArray(listOf(1,2,6,20)))
            .put("unimplemented_info_types",JSONArray(listOf(1,20)))
        old.getJSONArray("exchanges").getJSONObject(0).put("response_hex","4900C4001000")
        assertEquals(listOf(20,1).sorted(),J1979Mode09CampaignPortableReview.review(
            old.toString().toByteArray()).unimplementedInfoTypes)
        val current=JSONObject(old.toString()).put("schema",J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V4)
            .put("observed_count",3).put("unimplemented_info_types",JSONArray(listOf(1)))
        current.getJSONArray("observations").put(JSONObject().put("info_type",20)
            .put("request_hex","0914").put("response_hex","491401007B").put("values",JSONArray(listOf("123 km"))))
        val bytes=current.toString().toByteArray()
        assertEquals(listOf(2,6,20),J1979Mode09CampaignPortableReview.review(bytes).observedInfoTypes)
        assertEquals(listOf("123 km"),J1979Mode09PhysicalDataPortableReview.review(
            J1979Mode09CampaignPortableReview.extract(bytes,20).toByteArray()).values)
        rejectCampaign(JSONObject(current.toString()).put("schema",J1979Mode09CampaignPortableReview.SOURCE_SCHEMA))
        val partial=JSONObject(current.toString()).put("result","PARTIAL_INFO_TYPES").put("observed_count",2)
        partial.getJSONArray("observations").getJSONObject(2).put("response_hex","7F0922").put("values",JSONArray())
        assertEquals(listOf(20),J1979Mode09CampaignPortableReview.review(partial.toString().toByteArray()).refusedInfoTypes)
        rejectCampaign(JSONObject(partial.toString()).put("result","OBSERVED_IMPLEMENTED_INFO_TYPES"))
    }

    @Test fun partialCampaignV3PreservesRefusalAndExtractsOnlyPositiveRecords() {
        for (nrc in listOf("11", "22", "31", "33")) {
            val partial = campaign()
                .put("schema", J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V3)
                .put("result", "PARTIAL_INFO_TYPES").put("observed_count", 1)
            // Refusal precedes the positive row: extraction must not use a raw row index.
            partial.getJSONArray("observations").getJSONObject(0)
                .put("response_hex", "7F09$nrc").put("values", JSONArray())
            val bytes = partial.toString().toByteArray()
            val proof = J1979Mode09CampaignPortableReview.review(bytes)
            assertEquals(listOf(6), proof.observedInfoTypes)
            assertEquals(listOf(2), proof.refusedInfoTypes)
            assertEquals(2, JSONObject(proof.json).getJSONArray("refused_info_types").getInt(0))
            assertEquals(listOf("12345678"), J1979Mode09PhysicalDataPortableReview.review(
                J1979Mode09CampaignPortableReview.extract(bytes, 6).toByteArray()).values)
            assertTrue(runCatching { J1979Mode09CampaignPortableReview.extract(bytes, 2) }.isFailure)
            rejectCampaign(JSONObject(partial.toString()).put("observed_count", 2))
            rejectCampaign(JSONObject(partial.toString()).put("result", "OBSERVED_IMPLEMENTED_INFO_TYPES"))
            rejectCampaign(JSONObject(partial.toString()).put("schema", J1979Mode09CampaignPortableReview.SOURCE_SCHEMA))
            for (bad in listOf("7F0978", "7F0900", "7F0822", "7f0922", "7F092200")) {
                val changed = JSONObject(partial.toString())
                changed.getJSONArray("observations").getJSONObject(0).put("response_hex", bad)
                rejectCampaign(changed)
            }
            val forged = JSONObject(partial.toString())
            forged.getJSONArray("observations").getJSONObject(0).put("values", JSONArray(listOf(vin)))
            rejectCampaign(forged)
        }
    }

    @Test fun allRefusedCampaignIsReplayableButContainsNoExtractableValue() {
        val partial=campaign().put("schema",J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V3)
            .put("result","PARTIAL_INFO_TYPES").put("observed_count",0)
        val rows=partial.getJSONArray("observations")
        rows.getJSONObject(0).put("response_hex","7F0922").put("values",JSONArray())
        rows.getJSONObject(1).put("response_hex","7F0931").put("values",JSONArray())
        val bytes=partial.toString().toByteArray()
        val reviewed=J1979Mode09CampaignPortableReview.review(bytes)
        assertTrue(reviewed.observedInfoTypes.isEmpty())
        assertEquals(listOf(2,6),reviewed.refusedInfoTypes)
        assertEquals(listOf(1),reviewed.unimplementedInfoTypes)
        for(type in listOf(2,6))
            assertTrue(runCatching { J1979Mode09CampaignPortableReview.extract(bytes,type) }.isFailure)
    }

    @Test fun completeCampaignReplayAndExtraction() {
        val source=campaign()
        val bytes=source.toString().toByteArray()
        val proof=J1979Mode09CampaignPortableReview.review(bytes)
        assertEquals(listOf(2,6),proof.observedInfoTypes)
        assertEquals(listOf(1),proof.unimplementedInfoTypes)
        assertEquals(2024L,proof.responseCanId)
        val expectedDigest=java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        assertEquals(expectedDigest,proof.sourceSha256)
        val selected=J1979Mode09CampaignPortableReview.extract(bytes,6)
        assertEquals(listOf("12345678"),
            J1979Mode09PhysicalDataPortableReview.review(selected.toByteArray()).values)
        try {
            J1979Mode09CampaignPortableReview.extract(bytes,1)
            fail("Unimplemented InfoType extracted")
        } catch (_: IllegalArgumentException) {}
        val empty=campaign().put("supported_info_types",JSONArray(listOf(1)))
            .put("observed_count",0).put("observations",JSONArray())
        empty.getJSONArray("exchanges").getJSONObject(0).put("response_hex","490080000000")
        assertEquals(emptyList<Int>(),J1979Mode09CampaignPortableReview.review(
            empty.toString().toByteArray()).observedInfoTypes)
    }

    @Test fun fullEightPageCampaignKeepsHighAdvertisedTypesSeparateFromDecodedValues(){
        val pages=listOf("490044001241","492000800001","494080000021","496080000401",
            "498000000201","49A000020005","49C000000001","49E000000002")
        val unknown=listOf(20,23,26,41,65,91,97,118,151,175,190,255)
        val all=listOf(2,6,20,23,26,32,41,64,65,91,96,97,118,128,151,160,175,190,192,224,255)
        val report=support().put("schema",J1979Mode09CampaignPortableReview.SOURCE_SCHEMA)
            .put("result","OBSERVED_IMPLEMENTED_INFO_TYPES")
            .put("page_count",8).put("supported_info_types",JSONArray(all))
            .put("exchanges",JSONArray(pages.mapIndexed { i,page ->
                JSONObject().put("page_base",32*i)
                    .put("request_hex","09%02X".format(java.util.Locale.ROOT,32*i))
                    .put("response_hex",page)
            }))
            .put("observed_count",2).put("observations",JSONArray(listOf(
                JSONObject().put("info_type",2).put("request_hex","0902").put("response_hex",vinReply)
                    .put("values",JSONArray(listOf(vin))),
                JSONObject().put("info_type",6).put("request_hex","0906").put("response_hex","49060101234567")
                    .put("values",JSONArray(listOf("01234567")))
            ))).put("unimplemented_info_types",JSONArray(unknown))
        val bytes=report.toString().toByteArray(Charsets.UTF_8)
        val reviewed=J1979Mode09CampaignPortableReview.review(bytes)
        assertEquals(8,reviewed.pageCount)
        assertEquals(listOf(2,6),reviewed.observedInfoTypes)
        assertEquals(unknown,reviewed.unimplementedInfoTypes)
        assertEquals(listOf("01234567"),J1979Mode09PhysicalDataPortableReview.review(
            J1979Mode09CampaignPortableReview.extract(bytes,6).toByteArray()).values)
        rejectCampaign(JSONObject(report.toString()).put("unimplemented_info_types",JSONArray(unknown.dropLast(1))))
        val overflow=JSONObject(report.toString())
        overflow.getJSONArray("exchanges").getJSONObject(7).put("response_hex","49E000000003")
        rejectCampaign(overflow)
        for(type in unknown)assertTrue(runCatching {
            J1979Mode09CampaignPortableReview.extract(bytes,type)
        }.isFailure)
    }

    @Test fun rejectsPartialAndForgedCampaignEvenWhenSelectedRecordIsValid() {
        rejectCampaign(campaign().put("observed_count",1))
        rejectCampaign(campaign().put("observed_count","2"))
        rejectCampaign(campaign().put("unimplemented_info_types",JSONArray()))
        rejectCampaign(campaign().put("unimplemented_info_types",JSONArray(listOf("1"))))
        rejectCampaign(campaign().put("unimplemented_info_types",JSONArray(listOf(1,6))))
        rejectCampaign(campaign().put("physical_vehicle_verified",true))
        rejectCampaign(campaign().put("writes_executed",true))
        rejectCampaign(campaign().put("ecu_rx_can_id",2025))
        rejectCampaign(campaign().put("unexpected","extra"))
        val missing=campaign()
        missing.getJSONArray("observations").remove(1)
        rejectCampaign(missing)
        val bad=campaign()
        bad.getJSONArray("observations").getJSONObject(1)
            .put("values",JSONArray(listOf("00000000")))
        rejectCampaign(bad)
        try {
            J1979Mode09CampaignPortableReview.extract(bad.toString().toByteArray(),2)
            fail("Selected record extracted from corrupt complete campaign")
        } catch (_: IllegalArgumentException) {}
        val swapped=campaign()
        val original=swapped.getJSONArray("observations")
        swapped.put("observations",JSONArray().put(original.get(1)).put(original.get(0)))
        rejectCampaign(swapped)
        val duplicate=campaign()
        duplicate.getJSONArray("observations").put(1,duplicate.getJSONArray("observations").get(0))
        rejectCampaign(duplicate)
    }

    @Test fun rejectsAmbiguousJsonAndMalformedUtf8(){
        val source=evidence().toString()
        val duplicated=source.replaceFirst("\"schema\":",
            "\"schema\":\"INVENTED\",\"schema\":")
        try {
            J1979Mode09PhysicalDataPortableReview.review(
                duplicated.toByteArray(Charsets.UTF_8))
            fail("Duplicate field was accepted")
        } catch(_:IllegalArgumentException){}
        try {
            J1979Mode09PhysicalDataPortableReview.review(
                (source+" {}").toByteArray(Charsets.UTF_8))
            fail("Trailing JSON was accepted")
        } catch(_:IllegalArgumentException){}
        try {
            J1979Mode09PhysicalDataPortableReview.review(
                byteArrayOf(0x7B, 0x22, 0xFF.toByte()))
            fail("Invalid UTF-8 was accepted")
        } catch(_:IllegalArgumentException){}
    }
}
