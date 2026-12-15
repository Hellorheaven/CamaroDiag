package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class DpsArchiveTemplateReviewTest {
    private fun template(rows: Int): ByteArray = ByteArray(2159).also { content ->
        content[0] = rows.toByte()
        fun write(offset: Int, label: String) {
            label.toByteArray(Charsets.ISO_8859_1).copyInto(content, offset)
        }
        write(119, "Utility File")
        if (rows >= 2) write(159, "Description of Cal")
        if (rows >= 3) write(199, "Description of Cal")
    }

    @Test fun threeProvidedTemplateLayoutsHaveOnlyDocumentaryEvidence() {
        for (i in 0..2) {
            val report = requireNotNull(DpsArchiveTemplateReview.inspect(
                "calfil0$i.DTM", template(i+1)))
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
        assertNull(DpsArchiveTemplateReview.inspect("calfil03.DTM", template(3)))
        val malformed=template(3)
        malformed[0]=4
        assertNull(DpsArchiveTemplateReview.inspect("calfil02.DTM", malformed))
    }
}
