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
}
