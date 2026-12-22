package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstWriteBenchTest {
    @Test
    fun benchExercisesCompleteLoopbackWriteLifecycleAndFailureGuards() {
        val checks = FirstWriteBench.run()

        assertEquals(
            listOf(
                "first-write-bench:uds-write-readback",
                "first-write-bench:explicit-restore",
                "first-write-bench:default-deny",
                "first-write-bench:failure-isolation",
                "first-write-bench:silent-link",
                "first-write-bench:disconnect-link",
                "first-write-bench:late-ack-timeout",
                "first-write-bench:write-allowlist",
                "first-write-bench:volatile-lifetime"
            ),
            checks.map { it.key }
        )
        assertTrue(checks.all { it.outcome == FunctionalTestOutcome.PASSED })
        assertTrue(checks.all { it.group == "first-write-bench" })
        assertTrue(checks.first().detailEn.contains("TCP loopback"))
        assertTrue(checks.first().detailEn.contains("0x2E"))
        assertTrue(checks.first().detailEn.contains("requestResponseStreamCompleted=true"))
        assertTrue(checks[1].detailEn.contains("0x22"))
        assertTrue(checks[1].detailEn.contains("requestResponseStreamCompleted=true"))
        assertTrue(checks[2].detailEn.contains("NRC 0x22"))
        assertTrue(checks[2].detailEn.contains("denialAndReadbackStreamsCompleted=true"))
        assertTrue(checks[3].detailEn.contains("BUS ERROR"))
        assertTrue(checks[3].detailEn.contains("faultCaptureAndReadbackStreamCompleted=true"))
        assertTrue(checks[4].detailEn.contains("RX_DROPPED"))
        assertTrue(checks[4].detailEn.contains("timeout=SocketTimeoutException"))
        assertTrue(checks[5].detailEn.contains("disconnect"))
        assertTrue(checks[5].detailEn.contains("writeAckAbsent=true"))
        assertTrue(checks[6].detailEn.contains("clientTimeout=SocketTimeoutException"))
        assertTrue(checks[6].detailEn.contains("delayedAck=6EF200"))
        assertTrue(checks[6].detailEn.contains("readback=62F20001"))
        assertTrue(checks[6].detailEn.contains("ackStreamWritten=true"))
        assertTrue(checks[7].detailEn.contains("extended CAN"))
        assertTrue(checks.last().detailEn.contains("non-volatile"))
        assertTrue(checks.all { it.detailFr.isNotBlank() && it.detailEn.isNotBlank() })
    }

    @Test
    fun captureCorrelationRequiresExactRequestResponseAndCompletedStreamWrite() {
        val valid = capture(
            "RX_COMMAND", "3245463230303031",
            "TX_INTENT", "364546323030",
            "TX_STREAM_WRITTEN", ""
        )
        assertTrue(FirstWriteBench.hasCompletedResponse(
            valid, "3245463230303031", "364546323030"
        ))
    }

    @Test
    fun captureCorrelationRejectsMismatchedOrIncompleteEvidence() {
        val validPrefix = capture(
            "RX_COMMAND", "3245463230303031",
            "TX_INTENT", "364546323030",
            "TX_STREAM_WRITTEN", ""
        )
        assertEquals(false, FirstWriteBench.hasCompletedResponse(
            validPrefix, "3245463230303030", "364546323030"
        ))
        assertEquals(false, FirstWriteBench.hasCompletedResponse(
            validPrefix, "3245463230303031", "374632453232"
        ))

        val intentOnly = capture(
            "RX_COMMAND", "3245463230303031",
            "TX_INTENT", "364546323030"
        )
        assertEquals(false, FirstWriteBench.hasCompletedResponse(
            intentOnly, "3245463230303031", "364546323030"
        ))

        val streamBelongsToPreviousEvent = capture(
            "TX_STREAM_WRITTEN", "",
            "RX_COMMAND", "3245463230303031",
            "TX_INTENT", "364546323030"
        )
        assertEquals(false, FirstWriteBench.hasCompletedResponse(
            streamBelongsToPreviousEvent, "3245463230303031", "364546323030"
        ))

        val nextCommandBeforeStream = capture(
            "RX_COMMAND", "3245463230303031",
            "TX_INTENT", "364546323030",
            "RX_COMMAND", "323246323030",
            "TX_STREAM_WRITTEN", ""
        )
        assertEquals(false, FirstWriteBench.hasCompletedResponse(
            nextCommandBeforeStream, "3245463230303031", "364546323030"
        ))

        val secondResponseIntentBeforeStream = capture(
            "RX_COMMAND", "3245463230303031",
            "TX_INTENT", "364546323030",
            "TX_INTENT", "4F54484552",
            "TX_STREAM_WRITTEN", ""
        )
        assertEquals(false, FirstWriteBench.hasCompletedResponse(
            secondResponseIntentBeforeStream, "3245463230303031", "364546323030"
        ))
    }

    private fun capture(vararg events: String): String {
        val rows = events.toList().chunked(2).mapIndexed { index, pair ->
            val hex = if (pair[0] == "RX_COMMAND") pair[1] + "0D" else pair[1]
            "${index + 1}\t2026-12-22T00:00:00Z\t${index + 1}\t${pair[0]}\t$hex"
        }
        return "SYNTHETIC_LOOPBACK_ONLY\tSCHEMA=6\n" +
            "SEQUENCE\tUTC\tELAPSED_US\tDIRECTION\tHEX\n" +
            rows.joinToString("\n")
    }

}
