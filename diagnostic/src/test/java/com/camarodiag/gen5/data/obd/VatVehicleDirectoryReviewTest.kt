package com.camarodiag.gen5.data.obd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class VatVehicleDirectoryReviewTest {
    private val start=1000
    private val recordStart=start+44
    private val propertyStart=recordStart+6*44
    private val childStart=propertyStart+8
    private val end=childStart+3*16
    private val strings=mapOf(
        100 to "2012 Chevrolet Camaro (Global)", 120 to "Engine Identifier",
        140 to "Transmission Type", 160 to "3.6L (LFX)", 180 to "Automatic",
        200 to "Manual", 220 to "OptionDescription"
    )
    private fun fixture(): ByteArray {
        val b=ByteBuffer.allocate(end-start).order(ByteOrder.LITTLE_ENDIAN)
        val root=intArrayOf(0,0,0,0,0,end,0,0,1,propertyStart,childStart)
        root.forEach{b.putInt(it)}
        fun row(name:Int,child:Int) {
            b.putInt(42).putInt(name)
            repeat(6){b.putInt(0)}
            b.putInt(1).putInt(propertyStart).putInt(child)
        }
        row(100,childStart)
        row(0,childStart+16)
        row(0,childStart+32)
        row(160,0)
        row(180,0)
        row(200,0)
        b.putInt(220).putInt(100)
        b.putInt(0).putInt(0).putInt(2).putInt(recordStart+44)
        b.putInt(120).putInt(0).putInt(1).putInt(recordStart+132)
        b.putInt(140).putInt(0).putInt(2).putInt(recordStart+176)
        return b.array()
    }
    private fun inspect(bytes:ByteArray):VatVehicleDirectoryReview.Report {
        val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return VatVehicleDirectoryReview.inspect(start.toLong(),end.toLong(),
            { start.toLong()+b.position() },{ b.int.toLong() and 0xffffffffL },
            { pointer -> strings[pointer]?.let(VatVehicleDirectoryReview::classify) },{})
    }
    @Test fun resolvesMarketAndChoicesDespiteRepeatedIdentifiers() {
        val d=inspect(fixture())
        assertEquals(6,d.rows)
        assertEquals(4,d.namedRows)
        assertEquals(3,d.childGroups)
        val o=d.camaro2012.single()
        assertEquals(VatVehicleDirectoryReview.Market.GLOBAL,o.market)
        assertEquals(setOf(VatVehicleDirectoryReview.Engine.LFX),o.engines)
        assertEquals(2,o.transmissionChoices)
        assertTrue(o.automatic && o.manual)
    }
    @Test fun retainsExactDirectoryOffsetsRatherThanRepeatedIds() {
        val positions = requireNotNull(inspect(fixture()).localPositions)
        assertFalse(positions.truncated)
        val vehicle = positions.vehicles.single()
        assertEquals(recordStart, vehicle.rowPosition)
        assertEquals(childStart, vehicle.rootGroupPosition)
        val engine = vehicle.questions[0]
        assertEquals(childStart + 16, engine.groupPosition)
        assertEquals(listOf(recordStart + 44), engine.carrierRowPositions)
        assertEquals(listOf(VatVehicleDirectoryReview.ChoicePosition("LFX", recordStart + 132)), engine.choices)
        val transmission = vehicle.questions[1]
        assertEquals(childStart + 32, transmission.groupPosition)
        assertEquals(listOf(recordStart + 88), transmission.carrierRowPositions)
        assertEquals(listOf(
            VatVehicleDirectoryReview.ChoicePosition("Automatic", recordStart + 176),
            VatVehicleDirectoryReview.ChoicePosition("Manual", recordStart + 220)
        ), transmission.choices)
    }
    @Test fun rejectsMisalignedChildRange() {
        val bytes=fixture()
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(childStart-start+12,recordStart+45)
        try { inspect(bytes); fail("Invalid child range accepted") }
        catch (_:IllegalArgumentException) {}
    }
}
