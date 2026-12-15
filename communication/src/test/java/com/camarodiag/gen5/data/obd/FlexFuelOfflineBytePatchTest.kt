package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class FlexFuelOfflineBytePatchTest {
    private val source = byteArrayOf(0x10, 0x20, 0x30, 0x40, 0x50)

    private fun change(offset: Int, expected: Byte, replacement: Byte) =
        FlexFuelOfflineBytePatch.Change("candidate", offset, byteArrayOf(expected),
            byteArrayOf(replacement))

    private fun rejected(block: () -> Unit) {
        try {
            block()
            fail("Expected fail-closed validation")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test fun producesOnlyTheRequestedOfflineByteDifference() {
        val checksum = FlexFuelOfflineBytePatch.sha256(source)
        val preview = FlexFuelOfflineBytePatch.prepare(source, checksum,
            listOf(change(2, 0x30, 0x31)))
        assertArrayEquals(byteArrayOf(0x10, 0x20, 0x30, 0x40, 0x50), source)
        assertArrayEquals(byteArrayOf(0x10, 0x20, 0x31, 0x40, 0x50), preview.result)
        assertEquals(2, preview.differences.single().offset)
        assertEquals("30", preview.differences.single().beforeHex)
        assertEquals("31", preview.differences.single().afterHex)
        assertNotEquals(preview.sourceSha256, preview.resultSha256)
    }

    @Test fun rejectsMutationAfterPreviewAndAlwaysReturnsIndependentCopy() {
        val hash = FlexFuelOfflineBytePatch.sha256(source)
        val preview = FlexFuelOfflineBytePatch.prepare(source, hash,
            listOf(change(2, 0x30, 0x31)))
        val independent = preview.verifiedResultCopy()
        independent[2] = 0x42
        assertEquals(0x31, preview.result[2].toInt() and 0xff)
        preview.result[2] = 0x42
        rejected { preview.verifiedResultCopy() }
    }

    @Test fun refusesWrongSourceAndOriginalBytes() {
        rejected {
            FlexFuelOfflineBytePatch.prepare(source, "0".repeat(64),
                listOf(change(2, 0x30, 0x31)))
        }
        rejected {
            FlexFuelOfflineBytePatch.prepare(source, FlexFuelOfflineBytePatch.sha256(source),
                listOf(change(2, 0x35, 0x31)))
        }
    }

    @Test fun refusesOverlapOverflowLengthChangeAndNoOp() {
        val hash = FlexFuelOfflineBytePatch.sha256(source)
        rejected { FlexFuelOfflineBytePatch.prepare(source, hash,
            listOf(change(1, 0x20, 0x21), change(1, 0x20, 0x22))) }
        rejected { FlexFuelOfflineBytePatch.prepare(source, hash,
            listOf(change(5, 0x20, 0x21))) }
        rejected { FlexFuelOfflineBytePatch.prepare(source, hash,
            listOf(FlexFuelOfflineBytePatch.Change("f", 0,
                byteArrayOf(0x10), byteArrayOf(0x11, 0x12)))) }
        rejected { FlexFuelOfflineBytePatch.prepare(source, hash,
            listOf(change(0, 0x10, 0x10))) }
    }
}
