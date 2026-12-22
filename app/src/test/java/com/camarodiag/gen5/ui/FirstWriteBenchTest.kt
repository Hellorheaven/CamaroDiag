package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstWriteBenchTest {
    @Test
    fun benchExecutesApplyRestoreNoOpAndIsolationChecks() {
        val checks = FirstWriteBench.run()

        assertEquals(
            listOf(
                "first-write-bench:synthetic-apply",
                "first-write-bench:explicit-restore",
                "first-write-bench:same-value-noop",
                "first-write-bench:transport-isolation"
            ),
            checks.map { it.key }
        )
        assertTrue(checks.all { it.outcome == FunctionalTestOutcome.PASSED })
        assertTrue(checks.all { it.group == "first-write-bench" })
        assertTrue(checks.all { it.detailEn.contains("synthetic") || it.detailEn.contains("Sandbox") })
    }
}
