package com.camarodiag.gen5.ui

import com.camarodiag.connectors.J1979LiveNativeReplay
import com.camarodiag.connectors.J1979LiveScalarProjection
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Portable scalar evidence, always rebuilt from a complete original CL/1
 * receipt. Never trusts a user-supplied numeric value or claims physical proof. */
internal object J1979ScalarVerification {
    const val MAX_REPORT_BYTES=64*1024*1024
    private val continuous=setOf("number","minimum","maximum","mean","last_verified_value","mean_range")
    data class Verified(val bytes:ByteArray,val captureSha:String,val reportSha:String,
        val consistent:Boolean=true,val hostVerified:Boolean?=null,val originalTerminalCompleted:Boolean?=null)

    internal fun matches(expected:Any?,actual:Any?,field:String=""):Boolean {
        if(expected==null||actual==null)return expected==null&&actual==null
        if(field in continuous&&expected is Number&&actual is Number) {
            val a=expected.toDouble();val b=actual.toDouble()
            if(b==0.0&&actual is BigDecimal&&actual.signum()!=0)return false
            return a.isFinite()&&b.isFinite()&&abs(a-b)<=max(1e-9,abs(a)*1e-9)
        }
        return when(expected) {
            is Int -> actual is BigInteger&&actual==BigInteger.valueOf(expected.toLong())
            is Long -> actual is BigInteger&&actual==BigInteger.valueOf(expected)
            is BigInteger -> actual is BigInteger&&actual==expected
            is BigDecimal -> actual is BigDecimal&&actual==expected
            is String -> actual is String&&actual==expected
            is Boolean -> actual is Boolean&&actual==expected
            is Map<*,*> -> actual is Map<*,*>&&actual.keys==expected.keys&&expected.all { (k,v) ->
                k is String&&matches(v,actual[k],k)
            }
            is List<*> -> actual is List<*>&&actual.size==expected.size&&
                expected.indices.all { matches(expected[it],actual[it],field) }
            else -> false
        }
    }

    const val MAX_CSV_BYTES=40*1024*1024
    private val decimalCell=Regex("-?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")

    private fun decodeCsv(data:ByteArray):String {
        require(data.isNotEmpty()&&data.size<=MAX_CSV_BYTES)
        return Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString()
    }
    private class CsvRows(private val source:String) {
        private var pos=0
        fun done()=pos==source.length
        fun next():String {
            val end=source.indexOf("\r\n",pos)
            require(end>=0) { "Incomplete scalar CSV record" }
            return source.substring(pos,end).also { pos=end+2 }
        }
    }
    private fun cells(row:String):List<String> {
        val fields=ArrayList<String>(13)
        var pos=0
        repeat(13) { field ->
            val start=pos
            if(pos<row.length&&row[pos]=='"') {
                pos++;var closed=false
                while(pos<row.length) {
                    val ch=row[pos++]
                    require(ch!='\r'&&ch!='\n'&&ch!='\u0000')
                    if(ch!='"')continue
                    if(pos<row.length&&row[pos]=='"'){pos++;continue}
                    closed=true;break
                }
                require(closed)
            } else while(pos<row.length&&row[pos]!=',') {
                val ch=row[pos++]
                require(ch!='"'&&ch!='\r'&&ch!='\n'&&ch!='\u0000')
            }
            fields+=row.substring(start,pos)
            if(field==12)require(pos==row.length)
            else require(pos<row.length&&row[pos++]==',')
        }
        return fields
    }
    private fun numericCell(expected:String,actual:String):Boolean {
        if(expected.isEmpty())return actual.isEmpty()
        if(actual.length !in 1..128||!decimalCell.matches(actual))return false
        val e=expected.toDoubleOrNull()?:return false
        val a=actual.toDoubleOrNull()?:return false
        // Reject nonzero mantissas rounded to zero by the host floating parser.
        if(a==0.0&&actual.takeWhile { it!='e'&&it!='E' }.any { it in '1'..'9' })return false
        return e.isFinite()&&a.isFinite()&&abs(a-e)<=max(1e-9,abs(e)*1e-9)
    }
    internal fun verifyCsv(expected:ByteArray,actual:ByteArray) {
        val canonical=CsvRows(decodeCsv(expected))
        val candidate=CsvRows(decodeCsv(actual))
        require(canonical.next()==candidate.next()) { "Scalar CSV header differs" }
        while(!canonical.done()) {
            val e=cells(canonical.next())
            val a=cells(candidate.next())
            require(e.indices.all { if(it==6)numericCell(e[it],a[it]) else e[it]==a[it] }) {
                "Scalar CSV differs from independent CL/1 replay"
            }
        }
        require(candidate.done()) { "Extra scalar CSV records" }
    }

    suspend fun verify(capture:ByteArray,report:ByteArray,vin:String,csv:Boolean=false):Verified {
        require(capture.isNotEmpty()&&capture.size<=J1979LiveNativeReplay.MAX_CAPTURE)
        require(report.isNotEmpty()&&report.size<=(if(csv)MAX_CSV_BYTES else MAX_REPORT_BYTES))
        require(J1979CatalogueProjection.validVin(vin))
        currentCoroutineContext().ensureActive()
        val captureSha=J1979DocumentedCatalogue.sha(capture)
        val reportSha=J1979DocumentedCatalogue.sha(report)
        val replay=J1979LiveNativeReplay.decode(ByteArrayInputStream(capture),null)
        val projected=J1979LiveScalarProjection.project(replay,vin)
        if(csv)verifyCsv(J1979LiveScalarProjection.csv(projected,captureSha),report)
        else {
            val expected=projected.report().toMutableMap().apply {
                put("capture_sha256",captureSha)
                put("expected_vin_independently_supplied",true)
            }
            val actual=J1979CatalogueJson.parse(report,MAX_REPORT_BYTES)
            require(matches(expected,actual)) { "CL/1 projection differs from independent replay" }
        }
        currentCoroutineContext().ensureActive()
        val proof=linkedMapOf<String,Any?>(
            "schema" to if(csv)"camarodiag-j1979-cl1-scalar-csv-verification-v1" else "camarodiag-j1979-cl1-projection-verification-v1",
            "consistent" to true,
            "capture_sha256" to captureSha,
            "projection_sha256" to reportSha,
            "numeric_projection_complete" to projected.numericProjectionComplete,
            "physical_vehicle_verified" to false,
            "authenticated" to false,
            "permits_programming" to false
        )
        return Verified(J1979CatalogueJson.encode(proof),captureSha,reportSha)
    }
}
