package com.camarodiag.gen5.data.obd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class VatObjectGraphReviewTest {
    private val start = 1000
    private val strings = mapOf(
        100 to "100_200", 120 to "Engine Control Module", 160 to "ECM Odometer",
        200 to "Transmission Control Module\$TCM - T43-6L",
        240 to "BCD(Model Year,2012,=)&&BCD(Engine Identifier,3.6L (LFX),=)",
        280 to "Freeze Frame/Failure Records"
    )

    private fun fixture(badArray: Boolean = false, mismatch: Boolean = false): ByteArray {
        // Three objects (60+48+72), two arrays (24 each).
        val arrayStart = start + 180
        val b = ByteBuffer.allocate(228).order(ByteOrder.LITTLE_ENDIAN)
        fun field(tag: Int, value: Double) { b.putInt(tag).putDouble(value) }
        b.putInt(16924).putInt(42).putInt(4)
        field(3, 1.0); field(5, 100.0); field(5, 120.0); field(5, 160.0)
        b.putInt(17157).putInt(42).putInt(3)
        field(3, 16.0); field(5, 200.0)
        field(6, (arrayStart + if (badArray) 4 else 0).toDouble())
        b.putInt(17355).putInt(44).putInt(5)
        field(3, 1.0); field(5, 100.0); field(6, (arrayStart + 24).toDouble())
        field(5, 280.0); field(5, 100.0)
        b.putInt(6).putInt(43).putInt(5).putInt(1).putDouble(240.0)
        b.putInt(6).putInt(43).putInt(if (mismatch) 17157 else 16924).putInt(1).putDouble(start.toDouble())
        assertFalse(b.hasRemaining())
        return b.array()
    }
    private fun inspect(bytes: ByteArray): VatObjectGraphReview.Report {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return VatObjectGraphReview.inspect(start.toLong(), (start + bytes.size).toLong(),
            { start.toLong() + b.position() }, { b.int.toLong() and 0xffffffffL },
            { pointer -> strings[pointer]?.let(VatObjectGraphReview::classify) }, {})
    }
    @Test fun resolvesTypedGraphAndSelectionWithoutClaimingVehicleSupport() {
        val r = inspect(fixture())
        assertEquals(3, r.objects)
        assertEquals(12, r.objectFields)
        assertEquals(2, r.arrays)
        assertEquals(2, r.arrayValues)
        assertEquals(1, r.moduleRows)
        assertEquals(VatObjectGraphReview.ModuleCount(1,0), r.topics.getValue(VatStringTableReview.Topic.ODOMETER))
        assertEquals(1, r.lfxT43Links)
        assertEquals(0, r.lfxFpcmLinks)
        assertEquals(0, r.typedArrayMismatches)
        assertEquals(1, r.parentAudit?.distinctParents)
        assertEquals(VatObjectGraphReview.ParentCount(1,1,0,0),
            r.parentAudit?.topics?.get(VatStringTableReview.Topic.ODOMETER))
        assertFalse(r.vehicleApplicabilityVerified)
        assertFalse(r.permitsProgramming)
    }
    @Test fun distinguishesTypeMismatchFromAnInvalidBoundary() {
        assertEquals(1, inspect(fixture(mismatch=true)).typedArrayMismatches)
        try { inspect(fixture(badArray=true)); fail("Invalid array accepted") }
        catch (_: IllegalArgumentException) {}
    }
}
