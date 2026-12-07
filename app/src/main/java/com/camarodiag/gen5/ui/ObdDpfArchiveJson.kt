package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdDpfArchiveReplay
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

/** Android desktop-independent archived scan projection, with no transport I/O. */
internal object ObdDpfArchiveJson {
    const val MAX_BYTES = 16*1024*1024
    data class Source(val sha256:String,val rawLogSha256:String,val snapshot:ObdMode08Definition.DpfComparisonSnapshot)
    data class Comparison(val first:Source,val second:Source,val changes:Map<String,String>)

    fun readBounded(stream:InputStream):ByteArray {
        val output=ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true){
            val count=stream.read(buffer)
            if(count<0)break
            require(count>0&&output.size()+count<=MAX_BYTES)
            output.write(buffer,0,count)
        }
        return output.toByteArray().also { require(it.isNotEmpty()) }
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
        require(root.text("schema")=="camarodiag-obd-scan-v1"&&root.text("vin")==expectedVin)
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
                rows.mapping { rows.getJSONArray(it).bytes() })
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
                })
        }
        val rawLog=root.getJSONArray("rawLog").strings()
        val snapshot=ObdDpfArchiveReplay.replay(expectedVin,physical,protocol,
            rawLog,evidence,pids,mode08,reads)
        return Source(sha256(bytes),sha256(JSONArray(rawLog).toString().toByteArray(Charsets.UTF_8)),snapshot)
    }

    private fun sha256(bytes:ByteArray):String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(java.util.Locale.ROOT,it.toInt() and 255)
        }

    fun compare(first:Source,second:Source):Comparison {
        require(first.sha256!=second.sha256&&first.rawLogSha256!=second.rawLogSha256)
        val changes=ObdMode08Definition.compareSnapshots(first.snapshot,second.snapshot)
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
        .put("transportScope",comparison.first.snapshot.transportScope)
        .put("firstSha256",comparison.first.sha256).put("secondSha256",comparison.second.sha256)
        .put("firstRawLogSha256",comparison.first.rawLogSha256).put("secondRawLogSha256",comparison.second.rawLogSha256)
        .put("firstAssessmentsByResponder",assessments(comparison.first))
        .put("secondAssessmentsByResponder",assessments(comparison.second))
        .put("changesByResponder",JSONObject().apply {
            comparison.changes.forEach { (source,change) -> put(source,change) }
        })
        .toString(2)
}
