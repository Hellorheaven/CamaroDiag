package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VatStringTableReviewTest {
    private fun fixture(duplicateLanguage: Boolean = false): ByteArray {
        val table = ByteArrayOutputStream()
        fun record(id: Int, flag: Int, text: String) {
            table.write(ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).putInt(id).putShort(flag.toShort()).array())
            table.write(text.toByteArray(Charsets.UTF_16LE))
            table.write(byteArrayOf(0, 0))
        }
        record(1, 0, "ECM Odometer")
        record(10, 0, "Compteur")
        record(if (duplicateLanguage) 10 else 1, 1, "Unrelated")
        val bytes = table.toByteArray()
        val header = ByteBuffer.allocate(458).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(0, 0x4ff)
        header.putInt(8, 458 + bytes.size)
        header.putInt(16, 2)
        header.putInt(24, 15)
        header.putInt(28, 96)
        header.putInt(32, 2)
        header.putInt(36, 458)
        header.putInt(40, 458 + bytes.size)
        return header.array() + bytes + ByteArray(20)
    }
    private fun rejected(bytes: ByteArray) {
        try {
            VatStringTableReview.inspect(ByteArrayInputStream(bytes))
            fail("Invalid VAT was accepted")
        } catch (_: IllegalArgumentException) { }
    }
    @Test fun countsGroupsWithoutGrantingApplicability() {
        val result = VatStringTableReview.inspect(ByteArrayInputStream(fixture()))
        assertEquals(2, result.groups)
        assertEquals(3, result.records)
        assertEquals(VatStringTableReview.Count(1, 1), result.topics.getValue(VatStringTableReview.Topic.ODOMETER))
        assertFalse(result.vehicleApplicabilityVerified)
        assertFalse(result.permitsProgramming)
    }
    @Test fun rejectsTruncationTrailingBytesAndDuplicateLanguage() {
        val bytes = fixture()
        rejected(bytes.copyOf(bytes.size - 1))
        rejected(bytes + byteArrayOf(0))
        rejected(fixture(duplicateLanguage = true))
        rejected(bytes.copyOf().also { it[32] = 3 })
    }
    @Test fun readsLocalPackage() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use {
            it.putNextEntry(ZipEntry("BinaryFile/vatbin.bin"))
            it.write(fixture())
            it.closeEntry()
            it.putNextEntry(ZipEntry("deliverable.xml"))
            it.write(byteArrayOf(1, 2))
            it.closeEntry()
        }
        assertEquals(2, VatStringTableReview.inspectPackage(ByteArrayInputStream(output.toByteArray())).groups)
    }
}
