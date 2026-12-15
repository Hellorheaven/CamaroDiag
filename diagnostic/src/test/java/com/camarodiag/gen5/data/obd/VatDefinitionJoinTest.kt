package com.camarodiag.gen5.data.obd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class VatDefinitionJoinTest {
    @Test fun exactKeyAndLabelDeduplicateSharedDefinitionsWithoutClaimingVehicleSupport() {
        val start = 1000
        val definitionSize = 108
        val rowSize = 60
        val arrayStart = start + definitionSize * 2 + rowSize * 3
        val b = ByteBuffer.allocate(arrayStart - start + 16).order(ByteOrder.LITTLE_ENDIAN)
        fun field(tag:Int, v:Double) { b.putInt(tag).putDouble(v) }
        fun definition(label:Int) {
            b.putInt(17297).putInt(42).putInt(8)
            field(5,100.0); field(6,arrayStart.toDouble()); field(6,arrayStart.toDouble())
            field(3,0.0); field(6,arrayStart.toDouble()); field(5,label.toDouble())
            field(5,0.0); field(5,0.0)
        }
        fun row(module:Int) {
            b.putInt(16924).putInt(42).putInt(4)
            field(3,0.0); field(5,100.0); field(5,module.toDouble()); field(5,160.0)
        }
        definition(160); definition(180)
        row(120); row(120); row(140)
        b.putInt(6).putInt(42).putInt(5).putInt(0)
        assertFalse(b.hasRemaining())
        b.flip()
        val strings=mapOf(100 to "100_001",120 to "Body Control Module",
            140 to "Instrument Cluster",160 to "Odometer",180 to "ECM Odometer")
        val report=VatObjectGraphReview.inspect(start.toLong(),(start+b.limit()).toLong(),
            { start.toLong()+b.position() },{ b.int.toLong() and 0xffffffffL },
            { pointer -> strings[pointer]?.let(VatObjectGraphReview::classify) },{})
        val audit=requireNotNull(report.definitionAudit)
        assertEquals(VatObjectGraphReview.DefinitionCount(2,1,1),
            audit.topics.getValue(VatObjectGraphReview.DefinitionTopic.BCM_ODOMETER))
        assertEquals(VatObjectGraphReview.DefinitionCount(1,1,1),
            audit.topics.getValue(VatObjectGraphReview.DefinitionTopic.IPC_ODOMETER))
        assertEquals(0,audit.topics.getValue(VatObjectGraphReview.DefinitionTopic.ECM_FREEZE_ODOMETER).matchingDefinitions)
        assertFalse(audit.vehicleApplicabilityVerified)
        assertFalse(audit.permitsProgramming)
    }
}
