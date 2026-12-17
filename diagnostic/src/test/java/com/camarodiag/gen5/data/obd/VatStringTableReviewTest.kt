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
    private fun fixture(duplicateLanguage: Boolean = false,
        firstEnglish: String = "ECM Odometer"): ByteArray {
        val table = ByteArrayOutputStream()
        fun record(id: Int, flag: Int, text: String) {
            table.write(ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).putInt(id).putShort(flag.toShort()).array())
            table.write(text.toByteArray(Charsets.UTF_16LE))
            table.write(byteArrayOf(0, 0))
        }
        record(1, 0, firstEnglish)
        record(10, 0, "Compteur")
        val codeOffset = 458 + table.size()
        record(if (duplicateLanguage) 10 else 1, 1, "P0010")
        val bytes = table.toByteArray()
        val dtcStart = 458 + bytes.size
        val dtc = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        dtc.putInt(458).putInt(1).putInt(dtcStart + 12)
        dtc.putInt(dtcStart + 16)
        dtc.putInt(0x10).putInt(codeOffset)
        repeat(5) { dtc.putInt(458) }
        val catalogStart = dtcStart + dtc.capacity()
        val catalog = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        catalog.putInt(1).putInt(0).putInt(458)
        catalog.putInt(2).putInt(458).putInt(codeOffset)
        val header = ByteBuffer.allocate(458).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(0, 0x4ff)
        header.putInt(8, catalogStart + catalog.capacity())
        header.putInt(16, 2)
        header.putInt(24, 15)
        header.putInt(28, 96)
        header.putInt(32, 2)
        header.putInt(36, 458)
        header.putInt(40, 458 + bytes.size)
        header.putInt(56, 1)
        header.putInt(60, dtcStart)
        header.putInt(64, dtcStart + dtc.capacity())
        header.putInt(72, 2)
        header.putInt(76, catalogStart)
        header.putInt(80, catalogStart + catalog.capacity())
        return header.array() + bytes + dtc.array() + catalog.array() + ByteArray(20)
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
        assertEquals(VatStringTableReview.DtcReport(1,1,1,1,0,0,0,0,1), result.dtc)
        assertEquals(VatStringTableReview.FunctionCatalog(2,1,2,1), result.functions)
        assertNull(result.declaredEdition)
        assertFalse(result.vehicleApplicabilityVerified)
        assertFalse(result.permitsProgramming)
    }
    @Test fun declaredEditionIsStrictlyFirstGroupAndNeverAnAuthority() {
        val known = VatStringTableReview.inspect(ByteArrayInputStream(
            fixture(firstEnglish = "GM Global v2026.06.06")))
        assertEquals("GM Global v2026.06.06", known.declaredEdition)
        assertFalse(known.vehicleApplicabilityVerified)
        assertFalse(known.permitsProgramming)
        assertNull(VatStringTableReview.inspect(ByteArrayInputStream(
            fixture(firstEnglish = "GM Global v2026.06.06 additional text"))).declaredEdition)
        assertNull(VatStringTableReview.inspect(ByteArrayInputStream(
            fixture(firstEnglish = "GM Global v2026.06.06\\nVIN"))).declaredEdition)
        assertNull(VatStringTableReview.inspect(ByteArrayInputStream(
            fixture(firstEnglish = "Unknown vendor v2026.06.06"))).declaredEdition)
    }

    @Test fun rejectsTruncationTrailingBytesAndDuplicateLanguage() {
        val bytes = fixture()
        rejected(bytes.copyOf(bytes.size - 1))
        rejected(bytes + byteArrayOf(0))
        rejected(fixture(duplicateLanguage = true))
        rejected(bytes.copyOf().also { it[32] = 3 })
    }
    @Test fun rejectsInvalidDtcPointerButRetainsNumericMismatch() {
        val bytes = fixture()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val dtcStart = buffer.getInt(60)
        rejected(bytes.copyOf().also {
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(dtcStart + 12, dtcStart + 17)
        })
        rejected(bytes.copyOf().also {
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(dtcStart + 20, 459)
        })
        val mismatch = bytes.copyOf().also {
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(dtcStart + 16, 0x11)
        }
        assertEquals(1, VatStringTableReview.inspect(ByteArrayInputStream(mismatch)).dtc?.fiveCharMismatches)
    }
    @Test fun rejectsDuplicateCatalogIdAndInvalidNamePointer() {
        val bytes = fixture()
        val start = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(76)
        rejected(bytes.copyOf().also {
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(start + 12, 1)
        })
        rejected(bytes.copyOf().also {
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(start + 8, 459)
        })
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
        val zipped = VatStringTableReview.inspectPackage(ByteArrayInputStream(output.toByteArray()))
        val bytes = fixture()
        val raw = VatStringTableReview.inspect(ByteArrayInputStream(bytes))
        assertEquals(raw, VatStringTableReview.inspectInput(ByteArrayInputStream(bytes)))
        assertEquals(zipped, VatStringTableReview.inspectInput(ByteArrayInputStream(output.toByteArray())))
        try {
            VatStringTableReview.inspectInput(ByteArrayInputStream(byteArrayOf(1,2,3,4)))
            fail("Unknown input magic was accepted")
        } catch (_: IllegalArgumentException) { }

        assertEquals(2, zipped.groups)
        assertEquals(bytes.size.toLong(), raw.sourceVatBytes)
        assertEquals(raw.sourceVatBytes, zipped.sourceVatBytes)
        assertEquals(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }, raw.sourceVatSha256)
        assertEquals(raw.sourceVatSha256, zipped.sourceVatSha256)
        val changed = VatStringTableReview.inspect(ByteArrayInputStream(bytes.copyOf().also {
            it[it.lastIndex] = 1
        }))
        assertNotEquals(raw.sourceVatSha256, changed.sourceVatSha256)
    }
}
