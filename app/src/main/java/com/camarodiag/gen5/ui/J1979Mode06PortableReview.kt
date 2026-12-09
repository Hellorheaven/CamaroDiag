package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.J1979Mode06Portable
import com.camarodiag.gen5.data.obd.ObdCanMonitorRecords
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Independent, read-only physical Mode 06 evidence replay for Windows J2534
 * and Linux SocketCAN reports. The original file is untrusted. No adapter
 * is opened; no numeric monitor comparison is a regulatory test verdict.
 */
internal object J1979Mode06PortableReview {
    const val MAX_REPORT_BYTES=256*1024
    const val MAX_CAMPAIGN_BYTES=3*1024*1024
    const val CAMPAIGN_SCHEMA="camarodiag-j1979-mode06-campaign-can-v1"
    const val SOURCE_SCHEMA="camarodiag-j1979-mode06-read-can-v1"
    const val INVENTORY_SCHEMA="camarodiag-j1979-mode06-availability-can-v1"
    const val INVENTORY_REVIEW_SCHEMA="camarodiag-j1979-mode06-availability-review-v1"
    const val REVIEW_SCHEMA="camarodiag-j1979-mode06-review-v1"
    private val ROOT_FIELDS=setOf("schema","protocol","transport","source",
        "adapter","requested_baud","ecu_tx_can_id","ecu_rx_can_id","result",
        "selected_mid","request_hex","response_hex","supported_mids",
        "availability","records","vin_observed","physical_vehicle_verified",
        "ecu_identity_verified","monitor_verdict","permits_programming",
        "writes_executed")
    private val INVENTORY_FIELDS=ROOT_FIELDS-setOf("selected_mid","request_hex","response_hex","records")+"page_count"
    private val PAGE_FIELDS=setOf("base_mid","request_hex","response_hex")
    private val TEST_FIELDS=setOf("record_index","monitor_id","test_id",
        "unit_scaling_id","value_encoded","minimum_encoded","maximum_encoded","scaled")
    private val SCALED_FIELDS=setOf("definition","unit","value","minimum",
        "maximum","numeric_relation","monitor_verdict")
    private val HEX=Regex("[0-9A-F]+")
    private val NUMBER=Regex("(0|[1-9][0-9]*)")

    data class Review(
        val sourceSha256:String,val requestCanId:Long,val responseCanId:Long,
        val source:String,val mid:Int,val recordCount:Int,val availabilityPages:Int,
        val json:String,val supportedMids:List<Int>,val inventoryOnly:Boolean,
        val campaignOnly:Boolean=false,val monitorCount:Int=0
    )

    private fun exactKeys(value:JSONObject,fields:Set<String>) {
        require(value.keys().asSequence().toSet()==fields) {
            "SAE J1979 Mode 06 source has unknown or missing fields"
        }
    }
    private fun number(value:JSONObject,key:String):Long {
        val raw=value.get(key)
        require(raw is Number && NUMBER.matches(raw.toString())) {
            "Mode 06 integer source fields must use unsigned decimal notation"
        }
        return raw.toString().toLongOrNull()
            ?:throw IllegalArgumentException("Unbounded Mode 06 numeric field")
    }
    private fun text(value:JSONObject,key:String):String {
        val raw=value.get(key)
        require(raw is String) { "Mode 06 expected string field" }
        return raw
    }
    private fun falseFlag(value:JSONObject,key:String) {
        val flag = value.get(key)
        require(flag is Boolean && !flag) {
            "Mode 06 report cannot claim vehicle verification or programming"
        }
    }
    private fun hex(value:JSONObject,key:String,minimum:Int,maximum:Int):String {
        val raw=text(value,key)
        require(raw.length in minimum..maximum && raw.length%2==0 &&
            HEX.matches(raw)) { "Uncanonical or unbounded Mode 06 application bytes" }
        return raw
    }
    private fun scaledNumber(value:JSONObject,key:String,expected:Double) {
        val observed=value.get(key)
        require(observed is Number && observed.toDouble().isFinite() &&
            observed.toDouble()==expected) {
            "Mode 06 engineering value cannot be detached from raw response"
        }
    }

    private fun reviewCampaign(original:ByteArray,root:JSONObject):Review {
        exactKeys(root,INVENTORY_FIELDS+setOf("monitor_count","record_count","observations"))
        require(text(root,"result")=="OBSERVED_ALL_ADVERTISED_MONITORS")
        val inventory=JSONObject(root.toString()).apply {
            remove("monitor_count");remove("record_count");remove("observations")
            put("schema",INVENTORY_SCHEMA);put("result","OBSERVED_SUPPORT_PAGES")
        }
        val base=review(inventory.toString().toByteArray(Charsets.UTF_8))
        require(base.inventoryOnly)
        val mids=base.supportedMids.filter{it%32!=0}
        val rows=root.get("observations")
        require(rows is JSONArray && mids.size<=248 && rows.length()==mids.size &&
            number(root,"monitor_count")==mids.size.toLong())
        var records=0
        for(index in mids.indices){
            val row=rows.get(index)
            require(row is JSONObject)
            exactKeys(row,setOf("mid","request_hex","response_hex","record_count"))
            val mid=mids[index]
            val request=hex(row,"request_hex",4,4)
            val response=hex(row,"response_hex",20,8190)
            require(number(row,"mid")==mid.toLong() && request=="06%02X".format(Locale.ROOT,mid))
            val observed=ObdCanMonitorRecords.projectSelected(request,response,"PASSED")
            require(observed.size in 1..454 && observed.all{it.result.mid==mid} &&
                number(row,"record_count")==observed.size.toLong())
            records+=observed.size
        }
        require(number(root,"record_count")==records.toLong())
        val digest=MessageDigest.getInstance("SHA-256").digest(original)
            .joinToString(""){"%02x".format(Locale.ROOT,it.toInt() and 255)}
        val proof=JSONObject().put("schema","camarodiag-j1979-mode06-campaign-review-v1")
            .put("result","CONSISTENT_OFFLINE").put("source_sha256",digest)
            .put("ecu_tx_can_id",base.requestCanId).put("ecu_rx_can_id",base.responseCanId)
            .put("monitor_count",mids.size).put("record_count",records)
            .put("supported_mids",JSONArray(base.supportedMids)).put("page_count",base.availabilityPages)
            .put("authenticity_verified",false).put("physical_vehicle_verified",false)
            .put("ecu_identity_verified",false).put("monitor_verdict",JSONObject.NULL)
            .put("permits_programming",false).toString()+"\n"
        return base.copy(sourceSha256=digest,recordCount=records,json=proof,inventoryOnly=false,
            campaignOnly=true,monitorCount=mids.size)
    }

    // Same selected-record schema used by physical export and campaign extraction.
    // Unknown UASIDs keep the exact words and a null engineering projection.
    internal fun selectedRecords(mid:Int,request:String,response:String):JSONArray {
        require(mid in 1..255 && mid%32!=0 && request=="06%02X".format(Locale.ROOT,mid))
        require(response.length in 20..8190 && response.length%2==0 && HEX.matches(response))
        val observed=ObdCanMonitorRecords.projectSelected(request,response,"PASSED")
        require(observed.size in 1..454 && observed.all{it.result.mid==mid})
        val records=JSONArray()
        for((index,entry) in observed.withIndex()){
            val test=entry.result
            val scaled=test.scaled()?.let{value->
                JSONObject().put("definition","ISO15031-5:2006-ANNEX-E-SUBSET")
                    .put("unit",value.unit).put("value",value.value)
                    .put("minimum",value.minimum).put("maximum",value.maximum)
                    .put("numeric_relation",value.numericRelation)
                    .put("monitor_verdict",JSONObject.NULL)
            }?:JSONObject.NULL
            records.put(JSONObject().put("record_index",index).put("monitor_id",test.mid)
                .put("test_id",test.tid).put("unit_scaling_id",test.uasid)
                .put("value_encoded",test.value).put("minimum_encoded",test.minimum)
                .put("maximum_encoded",test.maximum).put("scaled",scaled))
        }
        return records
    }

    /** Fully replay all MIDs before extracting one. No transport is opened. */
    fun extractCampaignMid(original:ByteArray,mid:Int):String {
        require(mid in 1..255 && mid%32!=0)
        val campaign=review(original)
        require(campaign.campaignOnly && mid in campaign.supportedMids)
        val root=JSONObject(original.toString(Charsets.UTF_8))
        val rows=root.getJSONArray("observations")
        val selected=(0 until rows.length()).map{rows.getJSONObject(it)}
            .single{number(it,"mid")==mid.toLong()}
        val request=text(selected,"request_hex")
        val response=text(selected,"response_hex")
        val records=selectedRecords(mid,request,response)
        require(records.length().toLong()==number(selected,"record_count"))
        for(key in listOf("page_count","monitor_count","record_count","observations"))root.remove(key)
        root.put("schema",SOURCE_SCHEMA).put("result","OBSERVED_MONITOR_TESTS")
            .put("selected_mid",mid).put("request_hex",request)
            .put("response_hex",response).put("records",records)
        val extracted=root.toString()+"\n"
        val proof=review(extracted.toByteArray(Charsets.UTF_8))
        require(!proof.campaignOnly && !proof.inventoryOnly && proof.mid==mid &&
            proof.recordCount==records.length() && proof.source==campaign.source &&
            proof.requestCanId==campaign.requestCanId && proof.responseCanId==campaign.responseCanId)
        return extracted
    }

    fun review(original:ByteArray):Review {
        require(original.size in 2..MAX_CAMPAIGN_BYTES) { "Mode 06 source size limit" }
        try {
            val decoded=StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(original)).toString()
            J1979Mode09PortableReview.uniqueKeys(decoded)
            val root=JSONObject(decoded)
            val schema=text(root,"schema")
            if(schema==CAMPAIGN_SCHEMA)return reviewCampaign(original,root)
            require(original.size<=MAX_REPORT_BYTES)
            val inventoryOnly=schema==INVENTORY_SCHEMA
            require(!inventoryOnly || original.size<=64*1024)
            exactKeys(root,if(inventoryOnly) INVENTORY_FIELDS else ROOT_FIELDS)
            require(text(root,"schema") in setOf(SOURCE_SCHEMA,INVENTORY_SCHEMA) &&
                text(root,"protocol")=="SAE-J1979" &&
                text(root,"transport")=="ISO-15765-4-CLASSIC-CAN" &&
                text(root,"result")== (if(inventoryOnly) "OBSERVED_SUPPORT_PAGES" else "OBSERVED_MONITOR_TESTS"))
            val source=text(root,"source")
            require(source in setOf("J2534_PHYSICAL_CAN_LINK",
                "SOCKETCAN_PHYSICAL_LINK","ELM327_PHYSICAL_CAN_LINK")) {
                "Unrecognized physical CAN source"
            }
            val adapter=text(root,"adapter")
            require(adapter.isNotBlank() && adapter.length<=256)
            if(source=="SOCKETCAN_PHYSICAL_LINK")
                require(adapter.startsWith("SocketCAN:") &&
                    adapter.removePrefix("SocketCAN:").matches(
                        Regex("[A-Za-z0-9_.-]{1,15}")))
            val baud=number(root,"requested_baud")
            require(baud in listOf(250000L,500000L))
            val tx=number(root,"ecu_tx_can_id")
            val rx=number(root,"ecu_rx_can_id")
            require(J1979Mode09PortableReview.physicalPair(tx,rx)) {
                "Mode 06 physical ECU address was not selected or correlated"
            }
            if(source=="ELM327_PHYSICAL_CAN_LINK" && adapter.startsWith("ELM327:profile=")) {
                val profile=adapter.removePrefix("ELM327:profile=")
                require(profile in setOf("6","7","8","9"))
                require(baud==(if(profile=="6"||profile=="7")500000L else 250000L))
                require((tx>0x7ff)==(profile=="7"||profile=="9"))
            }
            require(root.get("vin_observed")===JSONObject.NULL &&
                root.get("monitor_verdict")===JSONObject.NULL)
            for(name in listOf("physical_vehicle_verified","ecu_identity_verified",
                "permits_programming","writes_executed"))falseFlag(root,name)

            val pages=root.get("availability")
            require(pages is JSONArray && pages.length() in 1..8)
            val supported=ArrayList<Int>(255)
            for(index in 0 until pages.length()) {
                val page=pages.get(index)
                require(page is JSONObject)
                exactKeys(page,PAGE_FIELDS)
                val base=index*32
                require(number(page,"base_mid")==base.toLong())
                val request=hex(page,"request_hex",4,4)
                val response=hex(page,"response_hex",12,12)
                require(request=="06%02X".format(Locale.ROOT,base))
                val reconstructed=J1979Mode06Portable.availability(request,response)
                    ?:throw IllegalArgumentException("Unrelated Mode 06 support-page response")
                @Suppress("UNCHECKED_CAST")
                val ids=reconstructed["monitor_ids"] as List<Int>
                val next=reconstructed["next_page_advertised"] as Boolean
                require(index+1<pages.length() && next ||
                    index+1==pages.length() && !next) {
                    "Incomplete or extra Mode 06 ECU support page"
                }
                supported.addAll(ids)
            }
            val claimed=root.get("supported_mids")
            require(claimed is JSONArray && claimed.length()==supported.size &&
                claimed.length()<=255)
            for(index in supported.indices)
                require(claimed.get(index) is Number &&
                    claimed.get(index).toString()==supported[index].toString()) {
                    "Mode 06 MID was not announced by this ECU"
                }

            if(inventoryOnly) {
                require(number(root,"page_count")==pages.length().toLong())
                val digest=MessageDigest.getInstance("SHA-256").digest(original)
                    .joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 255) }
                val proof=JSONObject()
                    .put("schema",INVENTORY_REVIEW_SCHEMA).put("result","CONSISTENT_OFFLINE")
                    .put("source_sha256",digest).put("supported_mids",JSONArray(supported))
                    .put("page_count",pages.length()).put("ecu_tx_can_id",tx).put("ecu_rx_can_id",rx)
                    .put("authenticity_verified",false).put("physical_vehicle_verified",false)
                    .put("ecu_identity_verified",false).put("monitor_verdict",JSONObject.NULL)
                    .put("permits_programming",false).toString()+"\n"
                return Review(digest,tx,rx,source,0,0,pages.length(),proof,supported.toList(),true)
            }
            val selectedMid=number(root,"selected_mid")
            require(selectedMid in 1L..255L) {
                "Selected Mode 06 MID must fit one exact byte"
            }
            val mid=selectedMid.toInt()
            require(mid%32!=0 && mid in supported)
            val request=hex(root,"request_hex",4,4)
            val response=hex(root,"response_hex",20,8190)
            require(request=="06%02X".format(Locale.ROOT,mid))
            val observed=ObdCanMonitorRecords.projectSelected(request,response,"PASSED")
            require(observed.isNotEmpty() && observed.size<=454) {
                "Mode 06 physical test records incomplete"
            }
            val records=root.get("records")
            require(records is JSONArray && records.length()==observed.size)
            for(index in observed.indices) {
                val entry=records.get(index)
                require(entry is JSONObject)
                exactKeys(entry,TEST_FIELDS)
                val actual=observed[index].result
                require(number(entry,"record_index")==index.toLong() &&
                    number(entry,"monitor_id")==actual.mid.toLong() &&
                    number(entry,"test_id")==actual.tid.toLong() &&
                    number(entry,"unit_scaling_id")==actual.uasid.toLong() &&
                    number(entry,"value_encoded")==actual.value.toLong() &&
                    number(entry,"minimum_encoded")==actual.minimum.toLong() &&
                    number(entry,"maximum_encoded")==actual.maximum.toLong()) {
                    "Mode 06 monitor record does not agree with raw application data"
                }
                val scaled=entry.get("scaled")
                val expected=actual.scaled()
                if(expected==null) {
                    require(scaled===JSONObject.NULL)
                }else {
                    require(scaled is JSONObject)
                    exactKeys(scaled,SCALED_FIELDS)
                    require(text(scaled,"definition")==
                        "ISO15031-5:2006-ANNEX-E-SUBSET" &&
                        text(scaled,"unit")==expected.unit &&
                        text(scaled,"numeric_relation")==expected.numericRelation &&
                        scaled.get("monitor_verdict")===JSONObject.NULL)
                    scaledNumber(scaled,"value",expected.value)
                    scaledNumber(scaled,"minimum",expected.minimum)
                    scaledNumber(scaled,"maximum",expected.maximum)
                }
            }
            val digest=MessageDigest.getInstance("SHA-256").digest(original)
                .joinToString("") { "%02X".format(Locale.ROOT,it.toInt() and 255) }
            val proof=JSONObject()
                .put("schema",REVIEW_SCHEMA).put("protocol","SAE-J1979")
                .put("source_schema",SOURCE_SCHEMA).put("source_sha256",digest)
                .put("result","CONSISTENT_OFFLINE")
                .put("selected_mid",mid).put("availability_pages",pages.length())
                .put("record_count",observed.size)
                .put("ecu_tx_can_id",tx).put("ecu_rx_can_id",rx)
                .put("physical_vehicle_verified",false)
                .put("ecu_identity_verified",false)
                .put("authenticity_verified",false)
                .put("monitor_verdict",JSONObject.NULL)
                .put("permits_programming",false).toString()+"\n"
            return Review(digest,tx,rx,source,mid,observed.size,pages.length(),proof,supported.toList(),false)
        }catch(e:IllegalArgumentException){throw e}
        catch(e:Exception){
            throw IllegalArgumentException("Invalid SAE J1979 Mode 06 physical evidence",e)
        }
    }
}
