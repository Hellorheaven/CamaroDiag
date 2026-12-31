package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdDpfArchiveReplay
import com.camarodiag.gen5.data.obd.ObdDpfDesktopReplay
import com.camarodiag.gen5.data.obd.ObdMode08Definition
import com.camarodiag.gen5.data.obd.ObdMode08Inventory
import com.camarodiag.gen5.data.obd.ObdMode08Page
import com.camarodiag.gen5.data.obd.ObdMode01Observation
import com.camarodiag.gen5.data.obd.ObdMode01Read
import com.camarodiag.gen5.data.obd.ObdMode09IdentityEvidence
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest

/** Android and desktop archived scan projection, with no transport I/O. */
internal object ObdDpfArchiveJson {
    private class WipingByteArrayOutputStream : ByteArrayOutputStream() {
        fun wipe() {
            buf.fill(0)
            reset()
        }
    }

    const val MAX_BYTES = 16*1024*1024
    data class Source(val sha256:String,val rawLogSha256:String,val snapshot:ObdMode08Definition.DpfComparisonSnapshot,
        val schema:String="camarodiag-obd-scan-v1",val declaredElmProtocol:Int?=null,
        val requestId:String?=null,val responseId:String?=null)
    data class Comparison(val first:Source,val second:Source,val changes:Map<String,String>)

    fun readBounded(stream:InputStream):ByteArray {
        val output=WipingByteArrayOutputStream()
        val buffer=ByteArray(8192)
        try {
            while(true){
                val count=stream.read(buffer)
                if(count<0)break
                require(count>0&&output.size()+count<=MAX_BYTES)
                output.write(buffer,0,count)
            }
            require(output.size()>0)
            return output.toByteArray()
        } finally {
            buffer.fill(0)
            output.wipe()
        }
    }
    private fun JSONArray.strings(max:Int=4096):List<String> {
        require(length()<=max)
        return (0 until length()).map { get(it) as? String ?: error("Expected string") }
    }
    private fun JSONArray.bytes(max:Int=4095):List<Int> {
        require(length()<=max)
        return (0 until length()).map {
            val value=get(it)
            require(value is Number&&value.toDouble()==value.toInt().toDouble()&&value.toInt() in 0..255)
            value.toInt()
        }
    }
    private fun JSONObject.text(key:String):String? =
        if(get(key)==JSONObject.NULL)null else get(key) as? String ?: error("Expected string")
    private fun JSONObject.flag(key:String):Boolean=get(key) as? Boolean ?: error("Expected boolean")
    private fun JSONObject.integer(key:String):Int {
        val value=get(key)
        require(value is Number&&value.toDouble()==value.toInt().toDouble())
        return value.toInt()
    }
    private fun <T> JSONObject.mapping(parse:(String)->T):Map<String,T> {
        require(length()<=32)
        return keys().asSequence().associateWith(parse)
    }

    fun replay(bytes:ByteArray,expectedVin:String):Source {
        require(bytes.size in 1..MAX_BYTES)
        // Reject malformed UTF-8 rather than silently replacing characters.
        val text=Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        val root=JSONObject(text)
        val schema=root.text("schema")
        if(schema in setOf("camarodiag-functional-j1979-can-v1","camarodiag-functional-j1979-can-linux-c-v1"))
            return replayDesktop(root,bytes,expectedVin)
        require(schema=="camarodiag-obd-scan-v1"&&root.text("vin")==expectedVin)
        require(!root.flag("simulated")&&root.get("nativeUsbEvidence")==JSONObject.NULL&&
            root.flag("pidInventoryComplete")&&!root.flag("pidAttributionIncomplete")&&
            root.get("firstUnresolvedPid")==JSONObject.NULL)
        require(!root.getJSONObject("adapterInfo").optString("IDENTIFICATION").contains("SIMULATED",true))
        val physical=root.text("physicalCanResponder")
        val protocol=if(root.get("negotiatedElmProtocol")==JSONObject.NULL)null else root.integer("negotiatedElmProtocol")
        val identity=root.getJSONObject("mode09IdentityEvidence").getJSONObject("02")
        val records=identity.getJSONObject("recordsByResponder")
        val evidence=ObdMode09IdentityEvidence(
            recordsByResponder=records.mapping { records.getJSONArray(it).strings(32) },
            unresolvedResponders=identity.getJSONArray("unresolvedResponders").strings(32).toSet(),
            headerlessValues=identity.getJSONArray("headerlessValues").strings(32),
            physicalResponse=identity.text("physicalResponse"),
            headerlessResponse=identity.text("headerlessResponse"),
            physicalAttributionIncomplete=identity.flag("physicalAttributionIncomplete"))
        val supported=root.getJSONObject("supportedPidsByResponder")
        val pids=supported.mapping { supported.getJSONArray(it).bytes(255).toSet() }
        require(root.getJSONArray("supportedPids").bytes(255).toSet()==pids.values.flatten().toSet())
        val mode=root.getJSONObject("mode08")
        require(!mode.flag("actuationPerformed"))
        val tests=mode.getJSONObject("supportedTestsByResponder")
        val pageArray=mode.getJSONArray("pages")
        require(pageArray.length() in 1..8)
        val pages=(0 until pageArray.length()).map { index ->
            val page=pageArray.getJSONObject(index)
            val rows=page.getJSONObject("recordsByResponder")
            val positives=page.getJSONArray("positiveRecords")
            require(positives.length()<=32)
            ObdMode08Page(page.integer("base"),requireNotNull(page.text("command")),
                requireNotNull(page.text("rawResponse")),
                (0 until positives.length()).map { positives.getJSONArray(it).bytes() },
                rows.mapping { rows.getJSONArray(it).bytes() },
                if(page.has("rawAttempts"))page.getJSONArray("rawAttempts").strings(2)
                else listOf(requireNotNull(page.text("rawResponse"))))
        }
        val mode08=ObdMode08Inventory(mode.getJSONArray("supportedTests").bytes(255).toSet(),
            mode.flag("complete"),pages,mode.text("physicalResponder"),
            tests.mapping { tests.getJSONArray(it).bytes(255).toSet() })
        val readArray=root.getJSONArray("mode01Reads")
        require(readArray.length()<=255)
        val reads=(0 until readArray.length()).map { index ->
            val row=readArray.getJSONObject(index)
            val observations=row.getJSONArray("observations")
            require(observations.length()<=64)
            ObdMode01Read(row.integer("pid"),requireNotNull(row.text("rawResponse")),
                (0 until observations.length()).map {
                    val observation=observations.getJSONObject(it)
                    ObdMode01Observation(observation.text("responder"),observation.getJSONArray("raw").bytes(),
                        observation.flag("eligibleForDecode"),observation.integer("decodedValueCount"),
                        observation.integer("wireRecordCount"))
                },if(row.has("rawAttempts"))row.getJSONArray("rawAttempts").strings(2)
                else listOf(requireNotNull(row.text("rawResponse"))))
        }
        val rawLog=root.getJSONArray("rawLog").strings()
        val snapshot=ObdDpfArchiveReplay.replay(expectedVin,physical,protocol,
            rawLog,evidence,pids,mode08,reads)
        return Source(sha256(bytes),sha256(JSONArray(rawLog).toString().toByteArray(Charsets.UTF_8)),snapshot,
            declaredElmProtocol=protocol,responseId=physical)
    }

    private fun replayDesktop(root:JSONObject,bytes:ByteArray,vin:String):Source {
        val schema=requireNotNull(root.text("schema"))
        val linux=schema=="camarodiag-functional-j1979-can-linux-c-v1"
        require(root.text("protocol")=="SAE-J1979")
        val result=if(linux)root else root.getJSONObject("result")
        require(result.flag("completed")&&!result.flag("cancelled")&&
            !result.flag(if(linux)"physical_vehicle_verified" else "physicalVehicleVerified")&&
            result.text(if(linux)"stop_reason" else "stopReason")==null&&
            result.flag(if(linux)"final_vin_checked" else "finalVinChecked")&&
            result.text(if(linux)"declared_vin" else "declaredVin")==vin&&
            result.text(if(linux)"observed_vin" else "observedVin")==vin&&
            result.text(if(linux)"final_vin" else "finalVin")==vin)
        if(linux){
            require(root.text("transport") in setOf("LINUX_SOCKETCAN_ISOTP","ELM_SERIAL_CLASSIC_ISOTP")&&
                root.text("vin_match")=="MATCH"&&root.text("final_vin_match")=="MATCH")
        }else require(result.flag("nativeFinalIdentityRequired"))
        val durationKey=if(linux)"duration_ms" else "durationMs"
        val duration=result.integer(durationKey)
        require(duration in 0..3600000)
        val steps=result.getJSONArray("steps")
        require(steps.length() in 2..2048)
        var total=0L
        val rows=(0 until steps.length()).map { i ->
            val step=steps.getJSONObject(i)
            val ms=step.integer(durationKey)
            require(ms in 0..3600000)
            total+=ms.toLong()
            ObdDpfDesktopReplay.Exchange(
                requireNotNull(step.text(if(linux)"request_hex" else "requestHex")),
                requireNotNull(step.text(if(linux)"response_hex" else "responseHex")),
                requireNotNull(step.text("status")))
        }
        require(total<=duration.toLong())
        val projection=ObdDpfDesktopReplay.replay(vin,
            requireNotNull(root.text(if(linux)"tx_can_id" else "requestCanId")),
            requireNotNull(root.text(if(linux)"rx_can_id" else "responseCanId")),
            if(linux)null else root.integer("protocolNumber"),linux,rows)
        val transcript=JSONArray(rows.map { row -> JSONArray(listOf(row.request,row.response)) }).toString()
        return Source(sha256(bytes),sha256(transcript.toByteArray(Charsets.UTF_8)),projection.snapshot,
            schema,projection.elmProtocol,projection.tx,projection.rx)
    }

    private fun sha256(bytes:ByteArray):String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(java.util.Locale.ROOT,it.toInt() and 255)
        }

    fun compare(first:Source,second:Source):Comparison {
        require(first.sha256!=second.sha256&&first.rawLogSha256!=second.rawLogSha256)
        val a=first.snapshot;val b=second.snapshot
        require(a.vin==b.vin)
        require(first.declaredElmProtocol==null||second.declaredElmProtocol==null||
            first.declaredElmProtocol==second.declaredElmProtocol)
        require(first.requestId==null||second.requestId==null||first.requestId==second.requestId)
        require(first.responseId==null||second.responseId==null||first.responseId==second.responseId)
        val bothAndroid=first.schema=="camarodiag-obd-scan-v1"&&second.schema=="camarodiag-obd-scan-v1"
        val changes=if(bothAndroid)ObdMode08Definition.compareSnapshots(a,b)
            else a.byResponder.keys.intersect(b.byResponder.keys).sorted().associateWith { source ->
                ObdMode08Definition.compareDpfState(a.byResponder.getValue(source),b.byResponder.getValue(source))
            }
        require(changes.isNotEmpty())
        return Comparison(first,second,changes)
    }

    private fun assessments(source:Source):JSONObject = JSONObject().apply {
        source.snapshot.byResponder.forEach { (ecu,dpf) ->
            put(ecu,JSONObject().put("support",dpf.support)
                .put("fuelTypeEncoded",dpf.fuelType?:JSONObject.NULL)
                .put("regeneration",dpf.regeneration).put("regenerationType",dpf.regenerationType)
                .put("speedKmh",dpf.speedKmh?:JSONObject.NULL).put("rpm",dpf.rpm?:JSONObject.NULL)
                .put("reason",dpf.reason).put("activationAuthorized",false)
                .put("measurements",JSONArray(dpf.measurements.map { signal ->
                    JSONObject().put("pid",signal.pid).put("name",signal.name)
                        .put("unit",signal.unit).put("number",signal.number)
                        .put("rawEncoded",signal.rawEncoded)
                })))
        }
    }

    fun encode(comparison:Comparison):String = JSONObject()
        .put("schema","camarodiag-j1979-dpf-android-comparison-v1")
        .put("verificationScope","ORDERED_HISTORICAL_OBSERVATIONS_ONLY")
        .put("chronologyVerified",false).put("physicalVehicleVerified",false)
        .put("transportProvenanceVerified",false).put("activationAuthorized",false)
        .put("regenerationCompletionVerified",false).put("commandCausalityVerified",false)
        .put("vin",comparison.first.snapshot.vin)
        .put("transportScope",if(comparison.first.snapshot.transportScope==comparison.second.snapshot.transportScope)
            comparison.first.snapshot.transportScope else "MIXED_DECLARED_CAN_SCOPES")
        .put("firstTransportScope",comparison.first.snapshot.transportScope)
        .put("secondTransportScope",comparison.second.snapshot.transportScope)
        .put("firstSourceSchema",comparison.first.schema).put("secondSourceSchema",comparison.second.schema)
        .put("firstDeclaredElmProtocol",comparison.first.declaredElmProtocol?:JSONObject.NULL)
        .put("secondDeclaredElmProtocol",comparison.second.declaredElmProtocol?:JSONObject.NULL)
        .put("firstRequestCanId",comparison.first.requestId?:JSONObject.NULL)
        .put("secondRequestCanId",comparison.second.requestId?:JSONObject.NULL)
        .put("firstResponseCanId",comparison.first.responseId?:JSONObject.NULL)
        .put("secondResponseCanId",comparison.second.responseId?:JSONObject.NULL)
        .put("canRateVerified",false).put("serializedProjectionsVerified",false)
        .put("distinctPhysicalCapturesVerified",false)
        .put("firstSha256",comparison.first.sha256).put("secondSha256",comparison.second.sha256)
        .put("firstRawLogSha256",comparison.first.rawLogSha256).put("secondRawLogSha256",comparison.second.rawLogSha256)
        .put("firstAssessmentsByResponder",assessments(comparison.first))
        .put("secondAssessmentsByResponder",assessments(comparison.second))
        .put("changesByResponder",JSONObject().apply {
            comparison.changes.forEach { (source,change) -> put(source,change) }
        })
        .toString(2)
}
