package com.camarodiag.gen5.data.obd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class VatDefinitionJoinTest {
    private fun inspect(extra2026Field: Boolean, unexpectedTailTag: Boolean = false,
        extensionArrayType: Int = 5, extensionArraySize: Int = 0):
        VatObjectGraphReview.Report {
        val start = 1000
        val definitionSize = if (extra2026Field) 120 else 108
        val rowSize = 60
        val arrayStart = start + definitionSize * 2 + rowSize * 3
        val b = ByteBuffer.allocate(arrayStart - start + 16 + extensionArraySize * 8)
            .order(ByteOrder.LITTLE_ENDIAN)
        fun field(tag: Int, v: Double) { b.putInt(tag).putDouble(v) }
        fun definition(label: Int) {
            b.putInt(17297).putInt(42).putInt(if (extra2026Field) 9 else 8)
            field(5, 100.0)
            field(6, arrayStart.toDouble())
            field(6, arrayStart.toDouble())
            field(3, 0.0)
            field(6, arrayStart.toDouble())
            field(5, label.toDouble())
            field(5, 0.0)
            field(5, 0.0)
            if (extra2026Field) {
                // New 2026 source has a ninth array reference of unknown
                // semantics; a different tail tag must not count as a match.
                field(if (unexpectedTailTag) 3 else 6, arrayStart.toDouble())
            }
        }
        fun row(module: Int) {
            b.putInt(16924).putInt(42).putInt(4)
            field(3, 0.0)
            field(5, 100.0)
            field(5, module.toDouble())
            field(5, 160.0)
        }
        definition(160)
        definition(180)
        row(120)
        row(120)
        row(140)
        b.putInt(6).putInt(42).putInt(extensionArrayType).putInt(extensionArraySize)
        repeat(extensionArraySize) { b.putDouble(0.0) }
        assertFalse(b.hasRemaining())
        b.flip()
        val strings = mapOf(100 to "100_001", 120 to "Body Control Module",
            140 to "Instrument Cluster", 160 to "Odometer", 180 to "ECM Odometer")
        return VatObjectGraphReview.inspect(start.toLong(), (start + b.limit()).toLong(),
            { start.toLong() + b.position() }, { b.int.toLong() and 0xffffffffL },
            { pointer -> strings[pointer]?.let(VatObjectGraphReview::classify) }, {})
    }

    @Test fun exactKeyAndLabelJoinBothObservedFormatsWithoutGrantingVehicleSupport() {
        for (new2026Shape in listOf(false, true)) {
            val report = inspect(new2026Shape)
            val audit = requireNotNull(report.definitionAudit)
            assertEquals(VatObjectGraphReview.DefinitionCount(2, 1, 1),
                audit.topics.getValue(VatObjectGraphReview.DefinitionTopic.BCM_ODOMETER))
            assertEquals(VatObjectGraphReview.DefinitionCount(1, 1, 1),
                audit.topics.getValue(VatObjectGraphReview.DefinitionTopic.IPC_ODOMETER))
            assertEquals(0,
                audit.topics.getValue(VatObjectGraphReview.DefinitionTopic.ECM_FREEZE_ODOMETER)
                    .matchingDefinitions)
            val overlap = requireNotNull(audit.odometerAliases)
            assertEquals(1, overlap.uniqueDefinitionPositions)
            assertEquals(1, overlap.sharedBcmIpc)
            assertEquals(0, overlap.sharedBcmEcm)
            assertEquals(0, overlap.sharedIpcEcm)
            assertEquals(0, overlap.sharedAllThree)
            assertFalse(overlap.independentVehicleStorageVerified)
            assertFalse(overlap.permitsOdometerRead)
            assertFalse(report.vehicleApplicabilityVerified)
            assertFalse(report.permitsProgramming)
        }
    }

    @Test fun nineFieldExtensionMustPointToAnEmptyTypeFiveArray() {
        for ((type, size) in listOf(3 to 0, 5 to 1, 17297 to 0)) {
            try {
                inspect(extra2026Field = true, extensionArrayType = type,
                    extensionArraySize = size)
                fail("Invalid extension array accepted: type $type size $size")
            } catch (_: IllegalArgumentException) {
                // Unexpected extension shape must not silently count as a
                // known ECU parameter or valid new diagnostic definition.
            }
        }
        // The extra field constraint must not block the earlier 8-field
        // definition; only the 9-field 2026 shape claims this association.
        assertEquals(1, inspect(extra2026Field = false).definitionAudit
            ?.topics?.get(VatObjectGraphReview.DefinitionTopic.BCM_ODOMETER)?.matchingDefinitions)
    }

    @Test fun nineFieldDefinitionsRejectUnknownTrailingTagWithoutLosingLabelRows() {
        val result = inspect(extra2026Field = true, unexpectedTailTag = true)
        val audit = requireNotNull(result.definitionAudit)
        val bcm = audit.topics.getValue(VatObjectGraphReview.DefinitionTopic.BCM_ODOMETER)
        val ipc = audit.topics.getValue(VatObjectGraphReview.DefinitionTopic.IPC_ODOMETER)
        assertEquals(2, bcm.labelRows)
        assertEquals(1, ipc.labelRows)
        assertEquals(0, bcm.matchingDefinitions)
        assertEquals(0, ipc.matchingDefinitions)
        assertFalse(result.permitsProgramming)
    }
}
