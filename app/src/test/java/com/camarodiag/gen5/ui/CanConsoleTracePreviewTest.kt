package com.camarodiag.gen5.ui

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
}
