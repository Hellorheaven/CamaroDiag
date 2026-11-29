package com.camarodiag.gen5.data.obd

import java.util.Locale

/**
 * Portable, read-only classic CAN Mode 06 evidence shared by Android and
 * both desktop bridges. The input is already correlated to ONE selected ECU;
 * this module does not infer a CAN address from an anonymous ELM response.
 * Monitor numeric relations are not regulatory verdicts.
 */
object J1979Mode06Portable {
    private val hexadecimal=Regex("[0-9A-Fa-f]+")
    private fun exactHex(input:String,width:Int):Boolean =
        input.length==width&&hexadecimal.matches(input)

    fun availability(requestHex:String,responseHex:String):Map<String,Any?>? {
        if(!exactHex(requestHex,4)||!exactHex(responseHex,12))return null
        val base=requestHex.substring(2).toInt(16)
        if(requestHex.substring(0,2).toInt(16)!=6||base>0xE0||base%32!=0)return null
        if(responseHex.substring(0,2).toInt(16)!=0x46||
            responseHex.substring(2,4).toInt(16)!=base)return null
        val decoded=ObdCanMonitorRecords.support(responseHex.uppercase(Locale.ROOT),base)?:return null
        if(decoded.mids.any { it !in 1..255 })return null
        // Portable bitmap evidence includes continuation identifiers.
        // Diagnostic mids contain data identifiers only.
        val advertised = if (decoded.more) decoded.mids + (base + 32) else decoded.mids
        if (advertised.any { it !in 1..255 }) return null
        return linkedMapOf(
            "schema" to "camarodiag-j1979-mode06-availability-v1",
            "protocol" to "SAE-J1979","source" to "OFFLINE_MODE06",
            "request_hex" to requestHex.uppercase(Locale.ROOT),
            "response_hex" to responseHex.uppercase(Locale.ROOT),
            "base_mid" to base,
            "monitor_ids" to advertised.sorted(),
            "next_page_advertised" to decoded.more,
            "physical_vehicle_verified" to false,
            "ecu_attribution_verified" to false,
            "monitor_verdict" to null,
            "diagnostic_verdict" to null,
            "permits_programming" to false
        )
    }

    fun tests(requestHex:String,responseHex:String):Map<String,Any?>? {
        if(!exactHex(requestHex,4)||responseHex.length !in 20..8190||
            responseHex.length%2!=0||!hexadecimal.matches(responseHex))return null
        val mid=requestHex.substring(2).toInt(16)
        if(requestHex.substring(0,2).toInt(16)!=6||mid%32==0)return null
        val parsed=ObdCanMonitorRecords.project(requestHex,responseHex,"PASSED")
        if(parsed.isEmpty()||parsed.size>455)return null
        val rows=parsed.map { row ->
            val result=row.result
            val scaled=result.scaled()?.let { value ->
                linkedMapOf<String,Any?>(
                    "definition" to "ISO15031-5:2006-ANNEX-E-SUBSET",
                    "unit" to value.unit,
                    "value" to value.value,
                    "minimum" to value.minimum,
                    "maximum" to value.maximum,
                    "numeric_relation" to value.numericRelation,
                    "monitor_verdict" to null
                )
            }
            linkedMapOf<String,Any?>(
                "request_hex" to row.requestHex,
                "record_index" to row.recordIndex,
                "monitor_id" to result.mid,
                "test_id" to result.tid,
                "unit_scaling_id" to result.uasid,
                "value_encoded" to result.value,
                "minimum_encoded" to result.minimum,
                "maximum_encoded" to result.maximum,
                "scaled" to scaled
            )
        }
        return linkedMapOf(
            "schema" to "camarodiag-j1979-mode06-tests-v1",
            "protocol" to "SAE-J1979",
            "source" to "OFFLINE_MODE06",
            "request_hex" to requestHex.uppercase(Locale.ROOT),
            "response_hex" to responseHex.uppercase(Locale.ROOT),
            "record_count" to rows.size,
            "records" to rows,
            "physical_vehicle_verified" to false,
            "ecu_attribution_verified" to false,
            "monitor_verdict" to null,
            "diagnostic_verdict" to null,
            "permits_programming" to false
        )
    }
}
