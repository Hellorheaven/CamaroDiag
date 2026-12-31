package com.camarodiag.gen5.data.obd

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class DpsSpatTemplateBundleReviewTest {
    private fun template(index: Int): ByteArray = ByteArray(2159).also { content ->
        content[0] = (index + 1).toByte()
        for (i in 0 until index) content[19 + 2 * i] = (i + 1).toByte()
        fun write(offset: Int, label: String) {
            label.toByteArray(Charsets.ISO_8859_1).copyInto(content, offset)
        }
        write(119, "Utility File")
        for (i in 0 until index) write(159 + 40 * i, "Description of Cal")
    }

    private fun packageData(
        omitLast: Boolean = false,
        duplicateFirst: Boolean = false,
        unexpectedMember: Boolean = false,
        tamperTemplate: Boolean = false,
        zipComment: String? = null
    ): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            if (zipComment != null) zip.setComment(zipComment)
            fun add(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("SPAT/"))
            zip.closeEntry()
            for (index in 0..(if (omitLast) 49 else 50)) {
                val data = template(index)
                if (tamperTemplate && index == 50) data[2040] = 77
                add("SPAT/calfil%02d.DTM".format(index), data)
            }
            // The ZIP writer rejects exact duplicate names itself. A
            // case-variant name represents the SAME source template index,
            // so the documentary parser must reject it explicitly.
            if (duplicateFirst) add("SPAT/calfil00.dtm", template(0))
            if (unexpectedMember) add("SPAT/firmware.bin", byteArrayOf(1, 2, 3))
        }
    }.toByteArray()

    private fun rejects(bytes: ByteArray) {
        try {
            DpsSpatTemplateBundleReview.inspectPackage(ByteArrayInputStream(bytes))
            fail("Unknown or incomplete SPAT bundle was admitted")
        } catch (_: IllegalArgumentException) {
            // Expected: no archive is executed, no ECU services are exported.
        }
    }

    @Test fun exactFiftyOneTemplatesYieldOnlyBoundedDocumentaryCounts() {
        val report = DpsSpatTemplateBundleReview.inspectPackage(packageData())
        assertEquals(51, report.templates)
        // The generated ZIP has correct member structure but is NOT bytewise
        // identical to the privately supplied SPAT.zip source.
        assertFalse(report.matchesSuppliedOriginalZipBytes)
        val sameEntriesDifferentMetadata = DpsSpatTemplateBundleReview.inspectPackage(
            packageData(zipComment = "new archive metadata"))
        assertEquals(51, sameEntriesDifferentMetadata.templates)
        assertFalse(sameEntriesDifferentMetadata.matchesSuppliedOriginalZipBytes)
        assertEquals(1, report.minimumDeclaredItems)
        assertEquals(51, report.maximumDeclaredItems)
        assertEquals(1326, report.totalDeclaredItems)
        assertEquals(1275, report.totalCalibrationDescriptions)
        assertEquals(110109L, report.totalUncompressedBytes)
        assertFalse(report.permitsProgramming)
        assertFalse(report.containsVerifiedFirmware)
        assertFalse(report.targetVehicleVerified)
    }

    @Test fun rejectsMissingDuplicateUnknownAndModifiedSpatMembers() {
        rejects(packageData(omitLast = true))
        rejects(packageData(duplicateFirst = true))
        rejects(packageData(unexpectedMember = true))
        rejects(packageData(tamperTemplate = true))
    }
}
