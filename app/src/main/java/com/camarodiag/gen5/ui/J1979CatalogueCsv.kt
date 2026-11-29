package com.camarodiag.gen5.ui

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.util.Locale

/** Lossless engineering CSV. No floating point, no implicit numeric
 * conversion of 64-bit values, and no interpreted signals without identity.
 * Text is quoted; spreadsheet-formula-leading labels are escaped separately
 * from exact numeric fields. JSON remains the lossless structured artifact. */
internal object J1979CatalogueCsv {
    const val MAX_BYTES=32*1024*1024
    private val columns=listOf(
        "pid_hex","frame","step_index","cycle","elapsed_ms","source_status","response_hex",
        "projection_status","definition_reference","signal_name","unit","signal_reference",
        "signal_status","raw","enumeration","numerator","denominator","vin","transport","tx","rx",
        "legacy_protocol","legacy_source","source_sha256","catalogue_sha256","reference_sha256",
        "source_completed","final_identity_verified","source_replay_verified","source_application_replay_verified",
        "native_capture_replayed","normative_compliance_verified","physical_vehicle_verified"
    )
    private fun obj(v:Any?)=J1979CatalogueJson.obj(v)
    private fun integer(v:Any?):Int?=when(v){
        null->null
        is Int->v
        is Long->Math.toIntExact(v)
        is BigInteger->{
            // intValueExact is only available on Android API 31+. A signed
            // Int fits exactly iff BigInteger.bitLength() <= 31.
            if(v.bitLength()>31)throw ArithmeticException("BigInteger out of Int range")
            v.toInt()
        }
        else->error("Invalid projection integer")
    }
    private fun exact(v:Any?,signed:Boolean):String? {
        if(v==null)return null
        val s=v as? String ?: error("Exact integer must be a string")
        require(s.matches(if(signed)Regex("-?(0|[1-9][0-9]*)")else Regex("0|[1-9][0-9]*")))
        require(s.length<=256)
        return s
    }
    private fun quote(s:String?,safeText:Boolean=false):String {
        if(s==null)return ""
        val dangerous=s.firstOrNull() in listOf('\t','\r','\n') ||
            s.trimStart().firstOrNull() in listOf('=','+','-','@')
        val clean=if(safeText&&dangerous)"'"+s else s
        return "\""+clean.replace("\"","\"\"")+"\""
    }
    fun encode(result:J1979CatalogueProjection.Result):ByteArray {
        val root=result.document
        require(root["physical_vehicle_verified"]==false&&root["normative_compliance_verified"]==false)
        val vin=root["declared_vin"] as String
        require(J1979CatalogueProjection.validVin(vin))
        require(listOf(result.reportSha,result.catalogueSha,result.referenceSha).all { it.matches(Regex("[0-9a-f]{64}")) })
        val identity=root["final_identity_verified"]==true
        val scope=obj(root["channel"])
        val transport=scope["kind"] as String
        require(transport in setOf("can","legacy"))
        val out=ByteArrayOutputStream()
        fun line(fields:List<String>){
            require(fields.size==columns.size)
            val bytes=(fields.joinToString(",")+"\r\n").toByteArray(Charsets.UTF_8)
            require(bytes.size<=MAX_BYTES-out.size()){"Catalogue CSV byte limit"}
            out.write(bytes)
        }
        line(columns)
        val rows=J1979CatalogueJson.array(root["rows"],0,100000)
        for(entry in rows){
            val row=obj(entry)
            val pid=requireNotNull(integer(row["pid"]))
            require(pid in 1..255&&pid%32!=0)
            val frame=integer(row["frame"])
            val signals=J1979CatalogueJson.array(row["signals"],0,128)
            require(identity||signals.isEmpty()){"Unverified identity carries engineering signals"}
            fun emit(s:Map<String,Any?>?){
                val value=s?.get("value")?.let(::obj)
                val number=exact(value?.get("numerator"),true)
                val denominator=exact(value?.get("denominator"),false)
                require((number==null)==(denominator==null)&&denominator!="0")
                fun text(v:Any?)=quote(v as? String,true)
                fun num(v:Any?)=integer(v)?.toString().orEmpty()
                fun flag(k:String)=if(root[k]==true)"true" else "false"
                line(listOf(
                    pid.toString(16).uppercase(Locale.ROOT).padStart(2,'0'),
                    frame?.toString().orEmpty(),num(row["step_index"]),num(row["cycle"]),num(row["elapsed_ms"]),
                    text(row["source_status"]),quote(row["response_hex"] as? String),text(row["projection_status"]),
                    text(row["reference"]),text(s?.get("name")),text(s?.get("unit")),text(s?.get("reference")),
                    text(s?.get("status")),quote(exact(s?.get("raw"),false)),text(s?.get("enumeration")),
                    quote(number),quote(denominator),quote(vin),quote(transport.uppercase(Locale.ROOT)),
                    num(scope["tx"]),num(scope["rx"]),num(scope["protocol"]),num(scope["source"]),
                    quote(result.reportSha),quote(result.catalogueSha),quote(result.referenceSha),
                    flag("source_completed"),flag("final_identity_verified"),flag("source_replay_verified"),
                    flag("source_application_replay_verified"),flag("native_capture_replayed"),"false","false"))
            }
            if(signals.isEmpty())emit(null) else signals.forEach{emit(obj(it))}
        }
        return out.toByteArray()
    }
}
