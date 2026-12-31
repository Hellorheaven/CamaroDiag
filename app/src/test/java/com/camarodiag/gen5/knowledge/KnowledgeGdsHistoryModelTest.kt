package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview
import org.junit.Assert.*
import org.junit.Test

class KnowledgeGdsHistoryModelTest {
    private val layout = GdsCalibrationHistoryPreview.Layout.PER_SLOT_COUNTER
    private val order = GdsCalibrationHistoryPreview.ByteOrder.BIG_ENDIAN

    @Test fun packetContainsOnlyCountsNeverCapturedRawOrCalibrationIdentifiers() {
        val first = ByteArray(92)
        val second = first.copyOf()
        // Distinct values are intentionally never included in the AI packet.
        first[2] = 0x5A
        first[3] = 0x21
        second[2] = 0x6B
        second[6] = 0x4C
        val before = GdsCalibrationHistoryPreview.decode(first,layout,order)!!
        val after = GdsCalibrationHistoryPreview.decode(second,layout,order)!!
        val packet = KnowledgeScanModel.prepareGdsHistoryComparison(before,after)!!
        assertTrue(packet.gdsHistory)
        assertTrue(packet.payload.contains("camarodiag-local-gds-history-review-v1"))
        assertTrue(packet.payload.contains("programmingEventVerified"))
        val metadata=org.json.JSONObject(packet.payload)
        assertEquals(1,metadata.getInt("changedSlotCount"))
        assertEquals(1,metadata.getInt("changedCalibrationPositions"))
        assertEquals(1,metadata.getInt("changedCvnPositions"))
        assertEquals(0,metadata.getInt("changedTrailingPositions"))
        assertFalse(metadata.getBoolean("programmingEventVerified"))
        assertFalse(packet.payload.contains(before.payloadSha256))
        assertFalse(packet.payload.contains(after.payloadSha256))
        assertFalse(packet.payload.contains("0x5A21"))
        assertFalse(packet.payload.contains(before.slots.first().rawBytesHex))
        assertEquals(
            listOf(KnowledgeScanModel.Check.DOCUMENTATION,
                KnowledgeScanModel.Check.MISSING_MEASUREMENTS,
                KnowledgeScanModel.Check.COMPARE_CONDITIONS),
            packet.checks
        )
        assertFalse(packet.prompt().contains(before.slots.first().rawBytesHex))
    }

    @Test fun sharedCalSignalForLocalAiIsCountsOnlyNeverRawCalOrCvn() {
        val first = ByteArray(92)
        val second = ByteArray(92)
        // Same raw candidate CAL across different slots; CVN values differ.
        byteArrayOf(0,0,0,42, 0,0,0,7, 0).copyInto(first,2)
        byteArrayOf(0,0,0,42, 0,0,0,9, 0).copyInto(second,11)
        val a = GdsCalibrationHistoryPreview.decode(first,layout,order)!!
        val b = GdsCalibrationHistoryPreview.decode(second,layout,order)!!
        val packet = KnowledgeScanModel.prepareGdsHistoryComparison(a,b)!!
        val metadata = org.json.JSONObject(packet.payload)
        assertEquals(1,metadata.getInt("sharedCandidateCalReferences"))
        assertEquals(1,metadata.getInt("sharedCandidateCalRawCvnDisagreements"))
        assertFalse(packet.payload.contains("calibrationNumber"))
        assertFalse(packet.payload.contains("rawBytesHex"))
        assertFalse(packet.payload.contains("firstRawCvns"))
        assertFalse(packet.payload.contains(a.slots.first().rawBytesHex))
        assertFalse(packet.payload.contains(b.slots[1].rawBytesHex))
        assertFalse(packet.payload.contains(a.payloadSha256))
        assertFalse(packet.payload.contains(b.payloadSha256))
        assertFalse(packet.prompt().contains(a.slots.first().rawBytesHex))
    }

    @Test fun noReviewOnIdenticalBuffersOrIncompatibleManualInterpretations() {
        val first = GdsCalibrationHistoryPreview.decode(ByteArray(92),layout,order)!!
        assertNull(KnowledgeScanModel.prepareGdsHistoryComparison(first,first))
        val other = GdsCalibrationHistoryPreview.decode(ByteArray(92),
            GdsCalibrationHistoryPreview.Layout.GLOBAL_EVENT_COUNT,order)!!
        assertNull(KnowledgeScanModel.prepareGdsHistoryComparison(first,other))
    }

    @Test fun localModelCannotUseUnverifiedOrTamperedGdsHistoryPreview() {
        val first = ByteArray(92)
        val second = first.copyOf().also { it[6] = 9 }
        val baseline=GdsCalibrationHistoryPreview.decode(first,layout,order)!!
        val change=GdsCalibrationHistoryPreview.decode(second,layout,order)!!
        assertNotNull(KnowledgeScanModel.prepareGdsHistoryComparison(baseline,change))
        assertNull(KnowledgeScanModel.prepareGdsHistoryComparison(
            baseline,change.copy(payloadSha256="0".repeat(64))))
        assertNull(KnowledgeScanModel.prepareGdsHistoryComparison(
            baseline,change.copy(slots=change.slots.toMutableList().also{
                it[1]=it[1].copy(index=1)
            })))
    }

    @Test fun responseMayOnlyReorderThePredefinedChecks() {
        val first = ByteArray(92)
        val second = first.copyOf()
        second[11] = 0x42
        val packet = KnowledgeScanModel.prepareGdsHistoryComparison(
            GdsCalibrationHistoryPreview.decode(first,layout,order)!!,
            GdsCalibrationHistoryPreview.decode(second,layout,order)!!
        )!!
        val response = """{"checks":["COMPARE_CONDITIONS","DOCUMENTATION","MISSING_MEASUREMENTS"]}"""
        assertEquals(3,KnowledgeScanModel.validate(response,packet).size)
        try {
            KnowledgeScanModel.validate(
                """{"checks":["CONFIRM_REFLASH","DOCUMENTATION","MISSING_MEASUREMENTS"]}""",packet
            )
            fail("Unrecognized model action accepted")
        } catch (_:Exception) {
            // Expected: the model cannot create a new command or conclusion.
        }
    }
}
