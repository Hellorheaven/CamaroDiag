package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A low-cost regression guard for the one-tap read-only test workflow.
 * UI/runtime validation is still required on Android at the V48 gate.
 */
class FunctionalTestsQuickAccessTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/ui/FunctionalTestsScreen.kt").readText()
    }

    @Test fun runAllAppearsBeforeExpertProtocolSelection() {
        val quick = source.indexOf("Button(onClick = onRunAll")
        val advanced = source.indexOf("if (showDetailedTests) {")
        val protocolSelector = source.indexOf("selected.title")
        assertTrue("The safe quick action must be visible first", quick >= 0 && quick < advanced)
        assertTrue("Protocol selection belongs in advanced tools", advanced < protocolSelector)
        assertEquals("Only one Run All action is allowed", 1,
            Regex("Button\\(onClick = onRunAll").findAll(source).count())
    }

    @Test fun allVehicleMutationsKeepTheirIndividualConsentFlows() {
        assertTrue(source.contains("EcuWriteConsentFlow.approvalForContext"))
        assertTrue(source.contains("onRunClear(it, epoch, profile)"))
        assertTrue(source.contains("onRunEvap(it, epoch, profile)"))
        assertTrue(source.contains("legacyPending"))
    }
}
