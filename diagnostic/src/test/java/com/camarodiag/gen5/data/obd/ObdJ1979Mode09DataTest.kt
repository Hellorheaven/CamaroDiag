package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdJ1979Mode09DataTest {
    private fun hex(vararg data: Int): String =
        data.joinToString("") { "%02X".format(it) }
    private fun response(type: Int, text: ByteArray, count: Int = 1): String =
        hex(0x49, type, count) + text.joinToString("") {
            "%02X".format(it.toInt() and 0xFF)
        }
    @Test fun type17RetainsObservedRawWordsWithoutLiveQualification() {
        val raw="491701000030E0000030EB0000724A0000727E"
        val expected=listOf("layout_status=UNVERIFIED","raw_word_1=000030E0","raw_word_2=000030EB",
            "raw_word_3=0000724A","raw_word_4=0000727E")
        val d=ObdJ1979Mode09Data
        assertEquals(expected,d.decode("0917",raw)?.values)
        assertEquals("raw_word_4=FFFFFFFF",d.decode("0917",raw.dropLast(8)+"FFFFFFFF")?.values?.last())
        for(bad in listOf(raw.dropLast(2),raw+"00",raw.replaceRange(4,6,"02")))
            assertNull(d.decode("0917",bad))
        assertNull(d.decode("0918",raw))
        assertNull(d.decodeLive("0917",raw))
        assertFalse(0x17 in d.canDataTypes)
    }
    @Test fun type17CandidateProjectionMatchesPairedCaptureAndUnsignedBoundaries() {
        val d=ObdJ1979Mode09Data
        val capture="491701000030E0000030EB0000724A0000727E"
        val expected=listOf("layout_status=UNVERIFIED","recent_distance_km=1251.2",
            "lifetime_distance_km=1252.3","recent_fuel_l=292.58","lifetime_fuel_l=293.10")
        assertEquals(expected,d.decodeType17Candidate("0917",capture))
        assertEquals(listOf("layout_status=UNVERIFIED","recent_distance_km=UNAVAILABLE",
            "lifetime_distance_km=429496729.4","recent_fuel_l=0.01","lifetime_fuel_l=0.00"),
            d.decodeType17Candidate("0917","491701FFFFFFFFFFFFFFFE0000000100000000"))
        assertNull(d.decodeType17Candidate("0918",capture))
        assertNull(d.decodeType17Candidate("0917",capture.dropLast(2)))
        assertNull(d.decodeType17Candidate("0917",capture+"00"))
        assertNull(d.decodeType17Candidate("0917",capture.replaceRange(4,6,"02")))
        assertNull(d.decodeType17Candidate("0914","491401007B"))
        assertNull(d.decodeLive("0917",capture))
    }
    @Test fun evapDistanceReadAndReset() {
        val d = ObdJ1979Mode09Data
        for ((raw, value) in listOf("4914010000" to "0 km",
            "491401007B" to "123 km", "491401FFFE" to "65534 km",
            "491401FFFF" to "MAX_OR_RESET")) {
            assertEquals(listOf(value), d.decodeLive("0914", raw)?.values)
            assertEquals(listOf(value), ObdJ1979ExtendedVehicleInfo.trySelectedRaw("0914",raw,"RAW")?.values)
            assertNull(d.decodeLive("0914",raw.dropLast(2)))
            assertNull(d.decodeLive("0914",raw+"00"))
            assertNull(d.decodeLive("0914",raw.replaceRange(4,6,"02")))
        }
    }
    @Test fun knownSemanticsWithoutLayoutRemainRawOffline() {
        val types=mapOf(
            0x13 to "certification_test_group_or_engine_family",
            0x15 to "motorcycle_type_approval_category",
            0x16 to "ignition_counters_engine_run_idle_time",
            0x18 to "positive_kinetic_energy_engine_output_energy",
            0x19 to "propulsion_system_active_time")
        for ((type,kind) in types) {
            val request=hex(9,type)
            val prefix=hex(0x49,type)
            for(body in listOf("00","01AABBCC","FF"+"01".repeat(4092))) {
                val response=prefix+body
                assertEquals(listOf("layout_status=UNKNOWN","semantic_type=$kind","raw_body_hex=$body"),
                    ObdJ1979Mode09Data.decode(request,response)?.values)
                assertNull(ObdJ1979Mode09Data.decodeLive(request,response))
                assertNull(ObdJ1979Mode09Data.decodeObfcmCandidate(request,response))
            }
            assertNull(ObdJ1979Mode09Data.decode(request,prefix))
            assertNull(ObdJ1979Mode09Data.decode(request,prefix+"A"))
            assertNull(ObdJ1979Mode09Data.decode(request,prefix+"00".repeat(4094)))
            assertNull(ObdJ1979Mode09Data.decode(request,"7F0931"))
            assertNull(ObdJ1979Mode09Data.decode(request,"491401007B"))
            assertFalse(type in ObdJ1979Mode09Data.canDataTypes)
        }
    }
    @Test fun hybridObfcmProjectionPreservesFieldOrderAndDecimalPrecision() {
        val fixtures=listOf(
            Triple("091A","491A01000000010000000A0000007B000003E8FFFFFFFEFFFFFFFF",listOf("layout_status=UNVERIFIED","cd_engine_off_recent_distance_km=0.1","cd_engine_off_lifetime_distance_km=1.0","cd_engine_running_recent_distance_km=12.3","cd_engine_running_lifetime_distance_km=100.0","ci_recent_distance_km=429496729.4","ci_lifetime_distance_km=UNAVAILABLE")),
            Triple("091B","491B010000000100000064FFFFFFFEFFFFFFFF",listOf("layout_status=UNVERIFIED","cd_recent_fuel_l=0.01","cd_lifetime_fuel_l=1.00","ci_recent_fuel_l=42949672.94","ci_lifetime_fuel_l=UNAVAILABLE")),
            Triple("091C","491C01000000010000000A0000007B000003E8FFFFFFFEFFFFFFFF",listOf("layout_status=UNVERIFIED","cd_engine_off_recent_grid_energy_kwh=0.1","cd_engine_off_lifetime_grid_energy_kwh=1.0","cd_engine_running_recent_grid_energy_kwh=12.3","cd_engine_running_lifetime_grid_energy_kwh=100.0","recent_grid_energy_into_battery_kwh=429496729.4","lifetime_grid_energy_into_battery_kwh=UNAVAILABLE")))
        for ((request,raw,values) in fixtures) {
            assertEquals(values,ObdJ1979Mode09Data.decodeObfcmCandidate(request,raw))
            assertNull(ObdJ1979Mode09Data.decodeLive(request,raw))
            for (bad in listOf(raw.dropLast(2),raw+"00",raw.replaceRange(4,6,"02")))
                assertNull(ObdJ1979Mode09Data.decodeObfcmCandidate(request,bad))
            assertNull(ObdJ1979Mode09Data.decodeType17Candidate(request,raw))
        }
        assertNull(ObdJ1979Mode09Data.decodeObfcmCandidate("0914","491401007B"))
    }
    @Test fun hybridObfcmCandidateEnvelopesRemainOffline() {
        val d = ObdJ1979Mode09Data
        for ((type, words) in listOf(0x1A to 6, 0x1B to 4, 0x1C to 6)) {
            val request = hex(9, type)
            val payload = hex(0x49, type, 1) + "01020304".repeat(words - 1) + "FFFFFFFF"
            val record = requireNotNull(d.decode(request, payload))
            assertEquals(words + 1, record.values.size)
            assertEquals("layout_status=UNVERIFIED", record.values.first())
            assertEquals("raw_word_$words=FFFFFFFF", record.values.last())
            for (bad in listOf(payload.dropLast(2), payload + "00",
                payload.replaceRange(4, 6, "02"))) assertNull(d.decode(request, bad))
            assertNull(d.decode(hex(9, 0x17), payload))
            assertNull(d.decodeLive(request, payload))
            assertFalse(type in d.canDataTypes)
        }
    }
    @Test fun decodesCompleteVinCalidCvnAndEcuName() {
        val vin = response(2, "1G1FA1RXXR0123456".encodeToByteArray())
        assertEquals(listOf("1G1FA1RXXR0123456"),
            ObdJ1979Mode09Data.decode("0902", vin)?.values)
        val calid = response(4, "CALID-123".padEnd(16, '\u0000').encodeToByteArray())
        assertEquals(listOf("CALID-123"),
            ObdJ1979Mode09Data.decode("0904", calid)?.values)
        assertEquals(listOf("01234567"),
            ObdJ1979Mode09Data.decode("0906",
                response(6, byteArrayOf(1, 0x23, 0x45, 0x67)))?.values)
        val name = response(10, ("ECM1-" +
            "Powertrain".padEnd(15, '\u0000')).encodeToByteArray())
        assertEquals(listOf("ECM1-Powertrain"),
            ObdJ1979Mode09Data.decode("090a", name)?.values)
    }
    @Test fun decodesExtendedTrackingCountersAndIdentities() {
        val spark = ByteArray(32)
        spark[1] = 10; spark[3] = 20; spark[5] = 3; spark[7] = 6
        val record = requireNotNull(ObdJ1979Mode09Data.decode(
            "0908", response(8, spark, 16)))
        assertEquals(9, record.values.size)
        assertEquals("general_denominator=10", record.values[0])
        assertEquals("ignition_cycles=20", record.values[1])
        assertEquals("catalyst-bank-1=3/6", record.values[2])
        assertEquals("catalyst-bank-2=0/0", record.values[3])
        val diesel = requireNotNull(ObdJ1979Mode09Data.decode(
            "090B", response(11, ByteArray(36), 18)))
        assertEquals(10, diesel.values.size)
        assertEquals("fuel-system=0/0", diesel.values.last())
        val tracking = response(13, ByteArray(2) +
            "MODULE-BUILD-01".encodeToByteArray())
        assertEquals(listOf("MODULE-BUILD-01"),
            ObdJ1979Mode09Data.decode("090D", tracking)?.values)
        val type0f = response(15, "ABCDEFGHIJKLMNOPQ".encodeToByteArray())
        assertEquals(listOf("ABCDEFGHIJKLMNOPQ"),
            ObdJ1979Mode09Data.decode("090F", type0f)?.values)
        assertNull(ObdJ1979Mode09Data.decode("0908",response(8,spark.dropLast(2)
            .toByteArray(),16)))
        assertNull(ObdJ1979Mode09Data.decode("090D",type0f))
    }
    @Test fun rejectsUnrelatedOrMalformedFrames() {
        val good = response(2, "1G1FA1RXXR0123456".encodeToByteArray())
        assertNull(ObdJ1979Mode09Data.decode("0902", good.dropLast(2)))
        assertNull(ObdJ1979Mode09Data.decode("0904", good))
        assertNull(ObdJ1979Mode09Data.decode("0900", "490080000001"))
        assertNull(ObdJ1979Mode09Data.decode("0902", "7F0912"))
        assertNull(ObdJ1979Mode09Data.decode("0902", "4902GG"))
        assertNull(ObdJ1979Mode09Data.decode("0902",
            response(2, "1G1FA1RXXR01234I6".encodeToByteArray())))
        assertNull(ObdJ1979Mode09Data.decode("0904",
            response(4, ("ABC\u0000DEF".padEnd(16,'\u0000')).encodeToByteArray())))
        assertNull(ObdJ1979Mode09Data.decode("0906",
            response(6, byteArrayOf(1,2,3,4),2)))
        assertNull(ObdJ1979Mode09Data.decode("090A",
            response(10, ("ECM1/"+"Powertrain".padEnd(15,'\u0000')).encodeToByteArray())))
    }
    @Test fun fullCountByteForDedicatedCalidAndCvnDecoder() {
        val ids = (1..255).map { "CAL%013d".format(java.util.Locale.ROOT, it) }
        val raw = response(4, ids.joinToString("").encodeToByteArray(), 255)
        assertEquals(8166, raw.length)
        assertEquals(ids, ObdJ1979Mode09Data.decode("0904", raw)?.values)
        assertNull(ObdJ1979Mode09Data.decode("0904", raw.dropLast(2)))
        assertNull(ObdJ1979Mode09Data.decode("0904", raw + "00".repeat(13)))
        val cvns = response(6, ByteArray(255 * 4), 255)
        assertEquals(List(255) { "00000000" }, ObdJ1979Mode09Data.decode("0906", cvns)?.values)
        assertNull(ObdJ1979Mode09Data.decode("0906", "490600"))
    }

    @Test fun liveIdentityRequiresNonblankFixedFieldsButHistoryRemainsReadable() {
        val calid=response(4,(" ".repeat(5)+"\u0000".repeat(11)).encodeToByteArray())
        val blankAcronym=response(10,("    -"+"Powertrain".padEnd(15,'\u0000')).encodeToByteArray())
        val blankDescription=response(10,("A-B1-"+" ".repeat(15)).encodeToByteArray())
        val blankSerial=response(13,(" ".repeat(17)).encodeToByteArray())
        for((request,raw) in listOf("0904" to calid,"090A" to blankAcronym,
            "090A" to blankDescription,"090D" to blankSerial)) {
            assertNotNull(ObdJ1979Mode09Data.decode(request,raw))
            assertNull(ObdJ1979Mode09Data.decodeLive(request,raw))
            assertFalse(SafeObdRequestPolicy.hasPositiveResponse(
                requireNotNull(SafeObdRequestPolicy.parse(request)),raw))
        }
        val name=response(10,("A-B1-"+"Powertrain".padEnd(15,'\u0000')).encodeToByteArray())
        assertEquals(listOf("A-B1-Powertrain"),ObdJ1979Mode09Data.decodeLive("090A",name)?.values)
        val spaced=response(4," CAL ID ".padEnd(16,'\u0000').encodeToByteArray())
        assertEquals(listOf(" CAL ID "),ObdJ1979Mode09Data.decodeLive("0904",spaced)?.values)
    }

    @Test fun recordsAreIndependentImmutableSnapshots() {
        val record = requireNotNull(ObdJ1979Mode09Data.decode(
            "0906", response(6, byteArrayOf(1,2,3,4))))
        assertEquals("0906",record.requestHex)
        assertEquals("49060101020304",record.responseHex)
        try {
            @Suppress("UNCHECKED_CAST")
            (record.values as MutableList<String>).clear()
            fail("Mode 09 data should never be caller mutable")
        } catch (_: UnsupportedOperationException) {}
        assertEquals(listOf("01020304"),record.values)
    }
}
