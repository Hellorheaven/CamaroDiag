package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class E39FlexFuelBinaryEvidenceTest {
    private val reader = E39FlexFuelBinaryEvidence
    private fun fixture(): ByteArray = ByteArray(reader.SIZE).apply {
        "12655337".toByteArray().copyInto(this, 0x28010)
        "12650588".toByteArray().copyInto(this, 0x38010)
        byteArrayOf(0, 0x0c, 0xcc.toByte(), 0xcd.toByte(),
            0, 0x29, 0x99.toByte(), 0x9a.toByte()).copyInto(this, 0x48310)
        byteArrayOf(5, 0x1e, 2, 0xd0.toByte()).copyInto(this, 0x4831c)
    }
    @Test fun decodesSevenParameters() {
        val b = fixture()
        val s = requireNotNull(reader.inspect(b, reader.OS, "E39"))
        assertEquals(E39FlexFuelBinaryEvidence.State.DISABLED, s.activation)
        assertEquals(E39FlexFuelBinaryEvidence.Sensor.VIRTUAL, s.sensor)
        assertEquals(E39FlexFuelBinaryEvidence.State.DISABLED, s.diagnostic)
        assertEquals(90.0, s.defaultFrequencyHz, 0.0)
        assertEquals(2.0, s.compositionThresholdPercent, 0.002)
        assertEquals(0.20, s.delayVolumeLiters, 0.000001)
        assertEquals(0.65, s.transitionVolumeLiters, 0.000001)
    }
    @Test fun rejectsWrongIdentityAndLayout() {
        val b = fixture()
        assertNull(reader.inspect(b, 12655008L, "E39"))
        assertNull(reader.inspect(b, reader.OS, "E39A"))
        assertNull(reader.inspect(b.copyOf(100), reader.OS, "E39"))
        b[0x28010] = 0
        assertNull(reader.inspect(b, reader.OS, "E39"))
    }
    @Test fun distinguishesParameterControlAndUnexpectedChanges() {
        val before = fixture()
        val after = before.copyOf()
        after[0x48328] = 1
        after[0x48329] = 1
        after[0x29b3e] = 1
        after[0x38000] = 1
        after[0x4831d] = 0x1f
        after[0x80000] = 1
        val report = requireNotNull(reader.compare(before, after, reader.OS, "E39"))
        assertEquals(4, report.parameterChanges.size)
        assertEquals(1, report.controlChanges.size)
        assertEquals(1, report.unexpectedChangeCount)
        assertFalse(report.expectedOffsetsOnly)
        assertFalse(report.checksumVerified)
        assertFalse(report.executionAuthorized)
        assertFalse(report.additiveChecksumsValid)
    }
}
