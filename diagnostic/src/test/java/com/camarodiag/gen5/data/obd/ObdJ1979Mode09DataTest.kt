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
