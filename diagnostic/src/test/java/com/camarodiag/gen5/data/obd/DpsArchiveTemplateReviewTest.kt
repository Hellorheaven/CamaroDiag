package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class DpsArchiveTemplateReviewTest {
    private fun template(rows: Int): ByteArray = ByteArray(2159).also { content ->
        content[0] = rows.toByte()
        for (i in 0 until rows - 1) content[19 + 2 * i] = (i + 1).toByte()
        fun write(offset: Int, label: String) {
            label.toByteArray(Charsets.ISO_8859_1).copyInto(content, offset)
        }
        write(119, "Utility File")
        for (i in 0 until rows - 1) write(159 + 40 * i, "Description of Cal")
    }

    @Test fun allFiftyOneSpatTemplateLayoutsHaveOnlyDocumentaryEvidence() {
        for (i in 0..50) {
            val report = requireNotNull(DpsArchiveTemplateReview.inspect(
                "calfil${i.toString().padStart(2, '0')}.DTM", template(i+1)))
            assertEquals(2159, report.fileSizeBytes)
            assertEquals(i+1, report.declaredArchiveEntries)
            assertEquals(1, report.utilityFileDescriptionCount)
            assertEquals(i, report.calibrationDescriptionCount)
            assertFalse(report.templateApplicabilityVerified)
            assertFalse(report.permitsProgramming)
            assertFalse(report.containsVerifiedFirmware)
        }
    }

    @Test fun corruptedUnknownOrUnlabelledTemplatesStayOpaque() {
        assertNull(DpsArchiveTemplateReview.inspect("firmware.bin", template(1)))
        assertNull(DpsArchiveTemplateReview.inspect("calfil00.DTM", byteArrayOf(1)))
        assertNull(DpsArchiveTemplateReview.inspect("calfil00.DTM", ByteArray(2159)))
        assertNull(DpsArchiveTemplateReview.inspect("calfil01.DTM", template(1)))
        assertNull(DpsArchiveTemplateReview.inspect("calfil51.DTM", template(51)))
        val malformed=template(3)
        malformed[0]=4
        assertNull(DpsArchiveTemplateReview.inspect("calfil02.DTM", malformed))
        val modified=template(51)
        modified[1900]=1
        assertNull(DpsArchiveTemplateReview.inspect("calfil50.DTM", modified))
        val mismatched=template(51)
        mismatched[19]=99
        assertNull(DpsArchiveTemplateReview.inspect("calfil50.DTM", mismatched))
    }
}
