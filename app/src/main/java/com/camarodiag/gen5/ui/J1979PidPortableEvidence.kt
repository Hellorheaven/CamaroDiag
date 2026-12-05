package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.J1979NetworkEcu
import com.camarodiag.gen5.data.obd.J1979NetworkReport
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/** Mode 01/02 availability, not PID data or a vehicle authentication. */
internal object J1979PidPortableEvidence {
    const val SOURCE_SCHEMA="camarodiag-j1979-pid-availability-can-v1"
    const val REVIEW_SCHEMA="camarodiag-j1979-pid-evidence-review-v1"
    const val MODE08_SOURCE="camarodiag-j1979-mode08-availability-can-v1"
    const val MODE08_REVIEW="camarodiag-j1979-mode08-availability-review-v1"
    private const val MAX_BYTES=64*1024
    private val fields=setOf("schema","protocol","transport","adapter","requested_baud",
        "ecu_tx_can_id","ecu_rx_can_id","source","result","mode","freeze_frame","page_count",
        "supported_pids","exchanges","vin_observed","physical_vehicle_verified",
        "ecu_identity_verified","permits_programming","writes_executed")
    private val exchangeFields=setOf("page_base","request_hex","response_hex")
    private val hex=Regex("[0-9A-F]+")
    private val integer=Regex("0|[1-9][0-9]*")
    data class Review(val mode:Int,val frame:Int?,val pages:Int,val supported:List<Int>,
        val requestId:Long,val responseId:Long,val sourceSha256:String,val json:String)
    private data class Page(val pids:List<Int>,val next:Boolean)
    private fun keys(value:JSONObject,expected:Set<String>) {
        require(value.keys().asSequence().toSet()==expected)
    }
    private fun number(value:Any):Long{
        require(value is Number&&integer.matches(value.toString()))
        return requireNotNull(value.toString().toLongOrNull())
    }
    private fun num(value:JSONObject,key:String)=number(value.get(key))
    private fun text(value:JSONObject,key:String):String{
        val raw=value.get(key)
        require(raw is String)
        return raw
    }
    private fun request(mode:Int,base:Int,frame:Int?):String{
        require(mode in listOf(1,2,8)&&base in 0..224&&base%32==0)
        require(if(mode==2)frame!=null&&frame in 0..255 else frame==null)
        return "%02X%02X".format(Locale.ROOT,mode,base)+
            (frame?.let{"%02X".format(Locale.ROOT,it)}?:"")
    }
    private fun decode(mode:Int,base:Int,frame:Int?,tx:String,rx:String):Page {
        require(tx==request(mode,base,frame)&&rx.length==tx.length+8&&hex.matches(rx))
        val expected="%02X".format(Locale.ROOT,mode+64)+tx.drop(2)
        require(rx.startsWith(expected))
        val pids=ArrayList<Int>(32)
        for(bit in 0 until 32){
            val offset=tx.length+(bit/8)*2
            val mask=rx.substring(offset,offset+2).toInt(16)
            if(mask and (0x80 shr (bit%8))!=0){
                val pid=base+bit+1
                require(pid<=255)
                pids.add(pid)
            }
        }
        return Page(pids,base<224&&base+32 in pids)
    }
    fun review(bytes:ByteArray):Review {
        require(bytes.size in 2..MAX_BYTES)
        try {
            val raw=StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
            StrictEvidenceJson(raw,unsignedIntegersOnly=true).validate()
            val root=JSONObject(raw)
            val mode08=text(root,"schema")==MODE08_SOURCE
            val listKey=if(mode08)"supported_tests" else "supported_pids"
            keys(root,fields-"supported_pids"+listKey)
            require(text(root,"schema")== (if(mode08)MODE08_SOURCE else SOURCE_SCHEMA)&&text(root,"protocol")=="SAE-J1979"&&
                text(root,"transport")=="ISO-15765-4-CLASSIC-CAN"&&
                text(root,"result")=="OBSERVED_SUPPORT_PAGES")
            val source=text(root,"source")
            val adapter=text(root,"adapter")
            val baud=num(root,"requested_baud")
            val tx=num(root,"ecu_tx_can_id")
            val rx=num(root,"ecu_rx_can_id")
            require(baud in listOf(250000L,500000L)&&J1979Mode09PortableReview.physicalPair(tx,rx))
            require(J1979Mode09PortableReview.validAdapterScope(source,adapter,baud,tx))
            require(root.get("vin_observed")===JSONObject.NULL)
            for(key in listOf("physical_vehicle_verified","ecu_identity_verified","permits_programming","writes_executed")) {
                val flag = root.get(key)
                require(flag is Boolean && !flag)
            }
            val mode=num(root,"mode").also{require(if(mode08)it==8L else it in 1L..2L)}.toInt()
            val frame=if(mode==2)num(root,"freeze_frame").also{require(it in 0L..255L)}.toInt()
                else {require(root.get("freeze_frame")===JSONObject.NULL);null}
            val count=num(root,"page_count").also{require(it in 1L..8L)}.toInt()
            val exchanges=root.getJSONArray("exchanges")
            val claimed=root.getJSONArray(listKey)
            require(exchanges.length()==count&&claimed.length()<=255)
            val rebuilt=ArrayList<Int>(255)
            for(index in 0 until count){
                val entry=exchanges.getJSONObject(index)
                keys(entry,exchangeFields)
                val base=index*32
                require(num(entry,"page_base")==base.toLong())
                val page=decode(mode,base,frame,text(entry,"request_hex"),text(entry,"response_hex"))
                require(page.next==(index+1<count))
                rebuilt.addAll(page.pids)
            }
            val listed=if(mode08)rebuilt.filter{it%32!=0} else rebuilt.toList()
            require(claimed.length()==listed.size)
            for(index in listed.indices)require(number(claimed.get(index))==listed[index].toLong())
            val digest=MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString(""){"%02X".format(Locale.ROOT,it.toInt() and 255)}
            val proof=JSONObject().put("schema",if(mode08)MODE08_REVIEW else REVIEW_SCHEMA).put("protocol","SAE-J1979")
                .put("source_schema",if(mode08)MODE08_SOURCE else SOURCE_SCHEMA).put("source_sha256",digest)
                .put("result","CONSISTENT_OFFLINE").put("mode",mode)
                .put("freeze_frame",frame?:JSONObject.NULL).put("page_count",count)
                .put(listKey,JSONArray(listed)).put("physical_vehicle_verified",false)
                .put("ecu_identity_verified",false).put("permits_programming",false)
                .put("authenticity_verified",false)
            return Review(mode,frame,count,listed,tx,rx,digest,proof.toString()+"\n")
        }catch(e:Exception){throw IllegalArgumentException("Invalid SAE J1979 PID availability evidence",e)}
    }

    /** Android network campaigns only acquire frame 00. No other frame may be inferred. */
    fun export(report:J1979NetworkReport,ecu:J1979NetworkEcu,adapter:String,mode:Int):JSONObject? {
        if(mode !in listOf(1,2,8))return null
        val scope=J1979Mode09CanEvidenceExport.physicalScope(report,ecu,adapter)?:return null
        val inv=ecu.inventories.singleOrNull{it.mode==mode}?:return null
        if(inv.status!="COMPLETE"||inv.pages !in 1..8||inv.advertised.size>255)return null
        val frame=if(mode==2)0 else null
        return try{
            val pageRequests=(0 until inv.pages).map { request(mode,it*32,frame) }
            val observedPages=ecu.steps.filter { step ->
                val q=step.requestHex
                q.length==(if(mode==2)6 else 4) &&
                    q.startsWith("%02X".format(Locale.ROOT,mode)) &&
                    (q.substring(2,4).toIntOrNull(16)?.rem(32)==0)
            }
            if(observedPages.map { it.requestHex }!=pageRequests)return null
            val exchanges=JSONArray()
            val supported=ArrayList<Int>(255)
            for(index in 0 until inv.pages){
                val base=index*32
                val tx=request(mode,base,frame)
                val step=ecu.steps.singleOrNull{it.requestHex==tx}?:return null
                if(step.status!="PASSED")return null
                val rx=step.responseHex?:return null
                val page=decode(mode,base,frame,tx,rx)
                if(page.next!=(index+1<inv.pages))return null
                supported.addAll(page.pids)
                exchanges.put(JSONObject().put("page_base",base).put("request_hex",tx).put("response_hex",rx))
            }
            if(supported!=inv.advertised)return null
            val listed=if(mode==8)supported.filter{it%32!=0} else supported.toList()
            val source=JSONObject().put("schema",if(mode==8)MODE08_SOURCE else SOURCE_SCHEMA).put("protocol","SAE-J1979")
                .put("transport","ISO-15765-4-CLASSIC-CAN").put("adapter",adapter)
                .put("requested_baud",scope.baud).put("ecu_tx_can_id",scope.tx).put("ecu_rx_can_id",scope.rx)
                .put("source","ELM327_PHYSICAL_CAN_LINK").put("result","OBSERVED_SUPPORT_PAGES")
                .put("mode",mode).put("freeze_frame",frame?:JSONObject.NULL).put("page_count",inv.pages)
                .put(if(mode==8)"supported_tests" else "supported_pids",JSONArray(listed)).put("exchanges",exchanges)
                .put("vin_observed",JSONObject.NULL).put("physical_vehicle_verified",false)
                .put("ecu_identity_verified",false).put("permits_programming",false).put("writes_executed",false)
            val checked=review(source.toString().toByteArray(Charsets.UTF_8))
            source.takeIf{checked.supported==listed&&checked.requestId==scope.tx&&checked.responseId==scope.rx}
        }catch(e:Exception){null}
    }
}
