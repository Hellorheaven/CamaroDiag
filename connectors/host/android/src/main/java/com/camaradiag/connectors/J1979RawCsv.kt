package com.camarodiag.connectors

import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/** CSV projection of a verified original CL/1 recording; never applies an
 * undocumented conversion or presents a raw value as a numeric measurement. */
object J1979RawCsv {
    const val MAX_BYTES=40*1024*1024
    data class Verification(val consistent:Boolean,val executionCompleted:Boolean,val samples:Int,
        val captureSha:String,val csvSha:String) {
        fun report():Map<String,Any?> = linkedMapOf(
            "schema" to "camarodiag-j1979-cl1-raw-csv-verification-v1",
            "consistent" to consistent,"execution_completed" to executionCompleted,
            "samples" to samples,"capture_sha256" to captureSha,"csv_sha256" to csvSha,
            "physical_vehicle_verified" to false,"authenticated" to false,"permits_programming" to false
        )
    }
    private fun sha(bytes:ByteArray):String =
        J1979LiveNativeReplay.hex(MessageDigest.getInstance("SHA-256").digest(bytes)).lowercase(Locale.ROOT)

    /** Exact portable CSV contract. A negative comparison is retained as
     * a negative proof; invalid raw evidence or scope produces no proof. */
    fun verify(capture:ByteArray,supplied:ByteArray,vin:String):Verification {
        if(capture.isEmpty()||capture.size>J1979LiveNativeReplay.MAX_CAPTURE||
            supplied.isEmpty()||supplied.size>MAX_BYTES||!CuWire.validVin(vin))
            throw IOException("Invalid bounded CL/1 capture, CSV or independent VIN")
        val replay=J1979LiveNativeReplay.decode(ByteArrayInputStream(capture),null)
        if(!replay.captureIntegrityVerified||replay.profile?.vin!=vin)
            throw IOException("CL/1 differs from independent VIN or is not a complete receipt")
        val expected=encode(replay)
        val consistent=expected.contentEquals(supplied)
        val count=(requireNotNull(replay.result)["samples"] as List<*>).size
        return Verification(consistent,consistent&&replay.completed(),count,sha(capture),sha(supplied))
    }

    fun encode(replay: J1979LiveNativeReplay.Result): ByteArray {
        require(replay.captureIntegrityVerified)
        val profile=requireNotNull(replay.profile)
        val result=requireNotNull(replay.result)
        val samples=result["samples"] as? List<*> ?: error("Missing samples")
        require(samples.size<=J1979LiveNativeReplay.MAX_SAMPLES)
        val out=StringBuilder("cycle,pid_hex,elapsed_ms,status,response_hex,request_can_id,response_can_id,vin,source_completed\r\n")
        fun integer(value: Any?, min: Int, max: Int): Int {
            val n=when(value) {
                is Int -> value.toLong()
                is Long -> value
                else -> error("Invalid integer")
            }
            require(n in min.toLong()..max.toLong())
            return n.toInt()
        }
        for(item in samples) {
            val row=item as? Map<*,*> ?: error("Invalid sample")
            val cycle=integer(row["cycle"],1,profile.cycles)
            val pid=integer(row["pid"],1,255)
            require(pid in profile.pids())
            val elapsed=integer(row["elapsed_ms"],0,604000)
            val status=row["status"] as? String ?: error("Missing status")
            require(status in setOf("RAW","NEGATIVE","TIMEOUT"))
            val response=row["response_hex"] as? String
            require(response==null || (response.length<=8190 && response.length%2==0 &&
                response.all { it in "0123456789ABCDEF" }))
            require((status=="TIMEOUT")==(response==null))
            out.append(cycle).append(',')
                .append(pid.toString(16).uppercase(java.util.Locale.ROOT).padStart(2,'0')).append(',')
                .append(elapsed).append(',').append(status).append(',').append(response.orEmpty()).append(',')
                .append(profile.tx.toString(16).uppercase(java.util.Locale.ROOT)).append(',')
                .append(profile.rx.toString(16).uppercase(java.util.Locale.ROOT)).append(',')
                .append(profile.vin).append(',').append(replay.completed()).append("\r\n")
            require(out.length<=MAX_BYTES)
        }
        return out.toString().toByteArray(Charsets.US_ASCII)
    }
}
