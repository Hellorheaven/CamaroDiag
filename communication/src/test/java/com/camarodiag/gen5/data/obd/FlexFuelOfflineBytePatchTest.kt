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

    @Test fun sha256HelperRetainsStandardDigestOutput() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            FlexFuelOfflineBytePatch.sha256(byteArrayOf())
        )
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

    @Test fun validatesAllFieldsBeforeConstructingAnOutputAndKeepsSourceUntouched() {
        val hash = FlexFuelOfflineBytePatch.sha256(source)
        val before = source.copyOf()
        rejected {
            FlexFuelOfflineBytePatch.prepare(source, hash, listOf(
                change(0, 0x10, 0x11),
                change(4, 0x00, 0x51)
            ))
        }
        assertArrayEquals(before, source)
        val preview = FlexFuelOfflineBytePatch.prepare(source, hash, listOf(
            change(4, 0x50, 0x51),
            change(0, 0x10, 0x11)
        ))
        assertEquals(listOf(0, 4), preview.differences.map { it.offset })
        assertArrayEquals(byteArrayOf(0x11, 0x20, 0x30, 0x40, 0x51), preview.result)
        assertArrayEquals(before, source)
    }

    @Test fun callerOwnedEditBuffersDoNotAliasPreparedEvidence() {
        val expected = byteArrayOf(0x20, 0x30)
        val replacement = byteArrayOf(0x21, 0x31)
        val checksum = FlexFuelOfflineBytePatch.sha256(source)
        val preview = FlexFuelOfflineBytePatch.prepare(source, checksum,
            listOf(FlexFuelOfflineBytePatch.Change("candidate", 1, expected, replacement)))
        // Internal working copies are wiped; caller-owned arrays remain caller-owned.
        assertArrayEquals(byteArrayOf(0x20, 0x30), expected)
        assertArrayEquals(byteArrayOf(0x21, 0x31), replacement)
        expected.fill(0)
        replacement.fill(0)
        assertEquals("2030", preview.differences.single().beforeHex)
        assertEquals("2131", preview.differences.single().afterHex)
        assertArrayEquals(byteArrayOf(0x10,0x21,0x31,0x40,0x50),preview.verifiedResultCopy())
        assertEquals(checksum, FlexFuelOfflineBytePatch.sha256(source))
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

    @Test fun refusesLargeOrExcessiveFieldLists() {
        val hash = FlexFuelOfflineBytePatch.sha256(source)
        rejected {
            FlexFuelOfflineBytePatch.prepare(source, hash,
                listOf(FlexFuelOfflineBytePatch.Change("whole_image", 0,
                    ByteArray(FlexFuelOfflineBytePatch.MAX_PATCH_BYTES + 1),
                    ByteArray(FlexFuelOfflineBytePatch.MAX_PATCH_BYTES + 1) { 1 })))
        }
        rejected {
            FlexFuelOfflineBytePatch.prepare(source, hash,
                List(FlexFuelOfflineBytePatch.MAX_FIELDS + 1) {
                    change(0, 0x10, 0x11)
                })
        }
        val larger = ByteArray(300)
        rejected {
            FlexFuelOfflineBytePatch.prepare(larger, FlexFuelOfflineBytePatch.sha256(larger),
                listOf(
                    FlexFuelOfflineBytePatch.Change("a",0,ByteArray(140),ByteArray(140){1}),
                    FlexFuelOfflineBytePatch.Change("b",140,ByteArray(140),ByteArray(140){1})
                ))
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
