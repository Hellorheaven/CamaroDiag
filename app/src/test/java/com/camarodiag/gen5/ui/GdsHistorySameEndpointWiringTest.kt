package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class GdsHistorySameEndpointWiringTest {
    private val trace = File("src/main/java/com/camarodiag/gen5/ui/GmlanTraceReviewPanel.kt").readText()
    private val history = File("src/main/java/com/camarodiag/gen5/ui/GdsCalibrationHistoryPanel.kt").readText()

    @Test fun comparisonCompanionIsExplicitAndBoundToOneTrace() {
        assertTrue(trace.contains("GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(observations, index)"))
        assertTrue(trace.contains("if (companion != null)"))
        assertTrue(trace.contains("var useCompanion by remember(index) { mutableStateOf(false) }"))
        assertTrue(trace.contains("onClick = { useCompanion = !useCompanion }"))
        assertTrue(trace.contains("initialComparisonHex = if (useCompanion)"))
        // A prefilled buffer is only data. The layout and byte order still
        // require an explicit operator choice before any local comparison.
        assertTrue(history.contains("initialComparisonHex: String? = null"))
        assertTrue(history.contains("remember(initialHex, initialComparisonHex)"))
        assertTrue(history.contains("layout != null && order != null && hex.isNotBlank()"))
        assertTrue(history.contains("GdsCalibrationHistoryPreview.compare(result, it)"))
        assertFalse(trace.contains("transmitHistory"))
    }

    @Test fun observedEnvelopeCountsDoNotClaimEcuCapabilities() {
        assertTrue(trace.contains("observations.groupingBy { it.kind }.eachCount()"))
        assertTrue(trace.contains("GmlanTraceReview.Kind.entries.forEach"))
        assertTrue(trace.contains("if (count > 0) Text("))
        for (locale in listOf("values", "values-fr")) {
            val resources = File("src/main/res/$locale/gm_trace_strings.xml").readText()
            assertTrue(resources.contains("name=\"gm_trace_observed_kinds_title\""))
            assertTrue(resources.contains("name=\"gm_trace_observed_kind_row\""))
        }
        assertFalse(trace.contains("enableDetectedGdsService"))
    }

    @Test fun osIdDoesNotAutomaticallySelectGdsHistoryLayoutOrByteOrder() {
        assertTrue(history.contains("var layout by remember(initialHex)"))
        assertTrue(history.contains("var order by remember(initialHex)"))
        assertTrue(history.contains("GdsCalibrationHistoryPreview.Layout.entries.forEach"))
        assertTrue(history.contains("GdsCalibrationHistoryPreview.ByteOrder.entries.forEach"))
        assertFalse(history.contains("layout = if (os"))
        assertFalse(history.contains("order = if (os"))
        assertFalse(history.contains("12648907"))
        assertFalse(history.contains("12644447"))
        assertFalse(history.contains("12654753"))
    }

    @Test fun comparisonControlsAreLocalizedWithoutAdditionalWorkflow() {
        for (locale in listOf("values", "values-fr")) {
            val resources = File("src/main/res/$locale/gm_trace_strings.xml").readText()
            assertTrue(resources.contains("name=\"gm_trace_prefill_same_endpoint\""))
        }
        assertTrue(trace.contains("R.string.gm_trace_prefill_same_endpoint"))
        assertTrue(history.contains("R.string.gds_history_compare_warning"))
    }
}
