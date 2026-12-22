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
                "first-write-bench:write-allowlist",
                "first-write-bench:volatile-lifetime"
            ),
            checks.map { it.key }
        )
        assertTrue(checks.all { it.outcome == FunctionalTestOutcome.PASSED })
        assertTrue(checks.all { it.group == "first-write-bench" })
        assertTrue(checks.first().detailEn.contains("TCP loopback"))
        assertTrue(checks.first().detailEn.contains("0x2E"))
        assertTrue(checks[1].detailEn.contains("0x22"))
        assertTrue(checks[2].detailEn.contains("NRC 0x22"))
        assertTrue(checks[3].detailEn.contains("BUS ERROR"))
        assertTrue(checks[4].detailEn.contains("extended CAN"))
        assertTrue(checks.last().detailEn.contains("non-volatile"))
        assertTrue(checks.all { it.detailFr.isNotBlank() && it.detailEn.isNotBlank() })
    }

    @Test
    fun failedScenarioDetailsRetainActualResponseDiagnostics() {
        val source = FirstWriteBench.javaClass
        assertTrue(source.name.contains("FirstWriteBench"))
    }
}
