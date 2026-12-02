package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdMode01Observation
import com.camarodiag.gen5.data.obd.ObdMode01Read
import com.camarodiag.gen5.data.obd.ObdScanReport
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The UI export consumes the same native, source-scoped scan data; no Python or ECU I/O. */
class ObdScanOperatingContextExportTest {
    private fun read(pid:Int,raw:String,source:String,data:List<Int>) =
        ObdMode01Read(pid,raw,listOf(ObdMode01Observation(source,data,true,1)))

    private fun report(reads:List<ObdMode01Read>,support:Map<String,Set<Int>>) =
        ObdScanReport(
            supportedPids=support.values.flatten().toSet(),
            liveData=emptyList(),
            confirmedDtcs=emptyList(),
            pendingDtcs=emptyList(),
            permanentDtcs=emptyList(),
            vin=null,
            calibrationIds=emptyList(),
            calibrationVerificationNumbers=emptyList(),
            ecuNames=emptyList(),
            readiness=null,
            freezeFrame=emptyMap(),
            monitorTestRaw=null,
            adapterInfo=mapOf("IDENTIFICATION" to "ELM327 physical"),
            respondingEcuAddresses=support.keys.toList(),
            rawLog=listOf("> 0106"),
            supportedPidsByResponder=support,
            mode01Reads=reads
        )

    @Test fun exportRetainsSourceScopedCycleAndUnverifiedUpperBank() {
        val reads=listOf(
            read(0x01,"7E8 06 41 01 80 07 01 00","7E8",listOf(128,7,1,0)),
            read(0x41,"7E8 06 41 41 00 11 01 01","7E8",listOf(0,17,1,1)),
            read(0x06,"7E8 04 41 06 80 90","7E8",listOf(128,144)),
            read(0x1D,"7E8 03 41 1D 30","7E8",listOf(48))
        )
        val support=mapOf("7E8" to setOf(0x01,0x06,0x1D,0x41))
        val root=JSONObject(ObdScanJsonExport.encode(report(reads,support),42))
        assertEquals("camarodiag-obd-scan-v1",root.getString("schema"))
        assertEquals(42L,root.getLong("exportedAtMillis"))
        assertEquals(4,root.getJSONArray("mode01Reads").length())
        val context=root.getJSONObject("operatingContextsByResponder").getJSONObject("7E8")
        val cycle=context.getJSONObject("drive_cycle")
        assertTrue(cycle.getBoolean("support_verified"))
        assertEquals("0141",cycle.getString("request_hex"))
        assertEquals("misfire",cycle.getJSONArray("monitors").getJSONObject(0).getString("name"))
        val trim=context.getJSONArray("fuel_trims").getJSONObject(0)
        assertTrue(trim.getBoolean("upper_bank_verified"))
        assertEquals(12.5,trim.getJSONArray("signals").getJSONObject(1).getDouble("number"),0.0)

        // Same raw PID 1D cannot authorize an upper bank without same-ECU support.
        val unsupported=JSONObject(ObdScanJsonExport.encode(
            report(reads,mapOf("7E8" to setOf(0x01,0x06,0x41))),42
        )).getJSONObject("operatingContextsByResponder").getJSONObject("7E8")
            .getJSONArray("fuel_trims").getJSONObject(0)
        assertTrue(unsupported.isNull("layout_1d"))
        assertTrue(unsupported.getJSONArray("signals").getJSONObject(1).isNull("number"))
    }

    @Test fun unaddressedOrUnverifiedEvidenceNeverCreatesAnEcuProjection() {
        val anonymous=ObdMode01Read(0x06,"41 06 80 90",
            listOf(ObdMode01Observation(null,listOf(128,144),true,1)))
        val invalid=read(0x06,"7E9 04 41 06 80 90","7E9",listOf(128,144))
            .copy(observations=listOf(ObdMode01Observation("7E9",listOf(128,144),false,0)))
        val root=JSONObject(ObdScanJsonExport.encode(
            report(listOf(anonymous,invalid),mapOf("7E9" to setOf(0x06))),42
        ))
        assertEquals(0,root.getJSONObject("operatingContextsByResponder").length())
        assertEquals(2,root.getJSONArray("mode01Reads").length())
        assertEquals(1,root.getJSONArray("rawLog").length())
    }
}
