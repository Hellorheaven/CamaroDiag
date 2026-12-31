package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CanTraceAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CanConsoleTracePreviewTest {
    @Test fun smallCapturePreservesFirstAndFinalRecords() {
        assertEquals("7E8 03 41 0C 1A\n7E9 01 00",
            CanConsoleTracePreview.analysisText("7E8 03 41 0C 1A\r\n7E9 01 00"))
    }

    @Test fun clippedFirstLineCannotBecomeAFrame() {
        val raw = "prefix 7E8 01 00\n7E9 01 01"
        assertEquals("7E9 01 01",
            CanConsoleTracePreview.analysisText(raw, 18))
    }

    @Test fun fullTailWithoutDelimiterIsNotEvidence() {
        assertEquals("", CanConsoleTracePreview.analysisText("7E8 01 00", 9))
    }

    @Test fun oversizedLineIsNotTruncatedIntoAFrame() {
        val raw = "X".repeat(4097) + "7E8 01 00\r7E9 01 01\n"
        val result = CanConsoleTracePreview.analysisText(raw)
        assertFalse(result.contains("7E8"))
        assertEquals("7E9 01 01\n", result)
    }

    @Test fun splitCrLfDoesNotLoseNextRecord() {
        assertEquals("7E9 01 01\n",
            CanConsoleTracePreview.analysisText("X\r\n7E9 01 01\r", 13))
    }

    @Test fun liveAnalysisAcceptsCompactAndSplitExtendedHeaders() {
        val raw = "7E84010A0B0C\r\n18 DA F1 10 3 62 F1 90\r\n7E9 0\r\n"
        val report = CanTraceAnalyzer.analyze(CanConsoleTracePreview.canonicalText(raw),
            "live-can-monitor.txt")
        assertEquals(listOf(0x7E8, 0x18DAF110, 0x7E9), report.frames.map { it.canId })
        assertEquals(listOf(false, true, false), report.frames.map { it.extendedId })
        assertEquals(listOf(0x01, 0x0A, 0x0B, 0x0C), report.frames.first().data)
        assertEquals(emptyList<Int>(), report.frames.last().data)
    }

    @Test fun liveAnalysisRejectsMalformedDlcAndUntrustedIdentifierWidths() {
        val raw = "7E8 03 41 0C\nFFF 01 00\n1234 01 00\n7E9 01 00\n"
        val report = CanTraceAnalyzer.analyze(CanConsoleTracePreview.canonicalText(raw),
            "live-can-monitor.txt")
        assertEquals(listOf(0x7E9), report.frames.map { it.canId })
    }
}
