package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstWriteBenchTest {
    @Test
    fun benchExercisesSimulatorUdsWriteReadbackRestoreAndGuards() {
        val checks = FirstWriteBench.run()

        assertEquals(
            listOf(
                "first-write-bench:uds-write-readback",
                "first-write-bench:explicit-restore",
                "first-write-bench:volatile-lifetime",
                "first-write-bench:write-allowlist"
            ),
            checks.map { it.key }
        )
        assertTrue(checks.all { it.outcome == FunctionalTestOutcome.PASSED })
        assertTrue(checks.all { it.group == "first-write-bench" })
        assertTrue(checks.first().detailEn.contains("simulator"))
        assertTrue(checks[2].detailEn.contains("non-volatile"))
    }
}
