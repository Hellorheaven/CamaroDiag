package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class J1979Mode06PortableTest {
    @Test fun availabilityMatchesNativeWindowsAndLinuxWithoutInventingProvenance() {
        val report=requireNotNull(J1979Mode06Portable.availability("0600","460080000001"))
        assertEquals("camarodiag-j1979-mode06-availability-v1",report["schema"])
        assertEquals("OFFLINE_MODE06",report["source"])
        assertEquals(listOf(1,32),report["monitor_ids"])
        assertEquals(true,report["next_page_advertised"])
        assertEquals(false,report["ecu_attribution_verified"])
        assertEquals(false,report["physical_vehicle_verified"])
        assertNull(report["diagnostic_verdict"])
        for(page in 0..0xE0 step 0x20) {
            val requested="06%02X".format(page)
            val response="46%02X80000000".format(page)
            val decoded=requireNotNull(J1979Mode06Portable.availability(requested,response))
            assertEquals(listOf(page+1),decoded["monitor_ids"])
            assertEquals(false,decoded["next_page_advertised"])
        }
        val terminal=requireNotNull(J1979Mode06Portable.availability("06E0","46E080000000"))
        assertEquals(listOf(225),terminal["monitor_ids"])
        assertEquals(false,terminal["next_page_advertised"])
        for((request,response) in listOf(
            "06E0" to "46E000000001",
            "0600" to "462080000001",
            "0600" to "46008000000",
            "0621" to "462180000001",
            "0600" to "46008000000G"
        ))assertNull(J1979Mode06Portable.availability(request,response))
    }

    @Test fun multipleMode06TestsRetainUnknownCodesAndSignedScales() {
        val payload="462180240064000000C82181240065000000C8"
        val report=requireNotNull(J1979Mode06Portable.tests("0621",payload))
        assertEquals("camarodiag-j1979-mode06-tests-v1",report["schema"])
        assertEquals(2,report["record_count"])
        val rows=report["records"] as List<*>
        val first=rows[0] as Map<*,*>
        val second=rows[1] as Map<*,*>
        assertEquals(0x21,first["monitor_id"])
        assertEquals(0x80,first["test_id"])
        assertEquals(100,first["value_encoded"])
        assertEquals(101,second["value_encoded"])
        val scaled=first["scaled"] as Map<*,*>
        assertEquals("ISO15031-5:2006-ANNEX-E-SUBSET",scaled["definition"])
        assertEquals("count",scaled["unit"])
        assertEquals(100.0,scaled["value"])
        assertEquals("WITHIN",scaled["numeric_relation"])
        assertNull(scaled["monitor_verdict"])
        val unknown=requireNotNull(J1979Mode06Portable.tests("0621","462101FF000100000002"))
        val source=(unknown["records"] as List<*>)[0] as Map<*,*>
        assertNull(source["scaled"])
        assertEquals(1,source["value_encoded"])
        val signed=requireNotNull(J1979Mode06Portable.tests("0621","46210190FFFF80000000"))
        val signedScalar=((signed["records"] as List<*>)[0] as Map<*,*>)["scaled"] as Map<*,*>
        assertEquals(-1.0,signedScalar["value"])
        assertEquals(-32768.0,signedScalar["minimum"])
        assertEquals(false,signed["permits_programming"])
        val booleanInvalid=requireNotNull(J1979Mode06Portable.tests("0621","4621012E000200000001"))
        assertNull(((booleanInvalid["records"] as List<*>)[0] as Map<*,*>)["scaled"])
        assertNull(J1979Mode06Portable.tests("0621","4621012E00020000000"))
        assertNull(J1979Mode06Portable.tests("0621","7F0611"))
        for((request,response) in listOf(
            "0620" to payload,
            "0621" to payload.dropLast(2),
            "0621" to "462280240064000000C8",
            "0621" to payload+"00",
            "0621" to payload.replace('2','G')
        ))assertNull(J1979Mode06Portable.tests(request,response))
    }
}
