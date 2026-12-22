package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun accountChecksAreIndependentOfPhysicalControls() {
        val local = source.indexOf("OutlinedButton(onClick = { accountChecks = onRunAccountChecks() }")
        assertTrue(local > 0 && local < source.indexOf("if (showDetailedTests) {"))
        assertTrue(source.contains("functional_account_checks_hint"))
        assertTrue(source.contains("var accountChecks by remember"))
    }

    @Test fun individualReadTestsAppearBeforeExpertSettings() {
        val direct = source.indexOf("onClick = { onRunProtocol(protocol, null) }")
        val expert = source.indexOf("if (showDetailedTests) {")
        assertTrue(direct >= 0 && direct < expert)
        assertTrue(source.contains("it.implemented && it.isJ1979Recipe"))
        assertTrue(source.contains("protocol.expectedLegacyElmProtocol == liveProtocol"))
        assertTrue(source.contains("val compatible = standardReadAvailable &&"))
        assertTrue(source.contains("functional_connect_compatible"))
        assertTrue(source.contains("enabled = !state.running && compatible"))
        assertTrue(source.contains("if (showOfflineEvidence) {"))
        assertTrue(source.contains("var showDetailedTests by remember { mutableStateOf(true) }"))
        assertTrue(source.contains("if (showPhysicalDetails) {"))
    }

    @Test fun resultsHaveDirectNavigationAndFailureFirstFiltering() {
        assertTrue(source.contains("functional_results_open"))
        assertTrue(source.contains("listState.scrollToItem(1)"))
        assertTrue(source.contains("item(key = \"functional-results\")"))
        assertTrue(source.contains("items(visibleChecks, key = { it.key })"))
        assertTrue(source.contains("FunctionalTestOutcome.FAILED -> 0"))
        assertTrue(source.contains("FunctionalTestOutcome.NOT_TESTED -> 1"))
        assertTrue(source.contains("LaunchedEffect(state.startedAtMillis)"))
    }

    @Test fun allVehicleMutationsKeepTheirIndividualConsentFlows() {
        assertTrue(source.contains("EcuWriteConsentFlow.approvalForContext"))
        assertTrue(source.contains("onRunClear(it, epoch, profile)"))
        assertTrue(source.contains("onRunEvap(it, epoch, profile)"))
        assertTrue(source.contains("legacyPending"))
    }
    @Test fun firstWriteBenchHasItsOwnEntryAndNeverRunsWithRunAll() {
        val dedicated = source.indexOf("firstWriteBenchInfo = true")
        val runAll = source.indexOf("Button(onClick = onRunAll")
        assertTrue("Dedicated emulator write entry must exist", dedicated >= 0)
        assertTrue("Dedicated entry must be rendered before the general campaign", dedicated < runAll)
        assertTrue(source.contains("functional_first_write_bench_button"))
        assertTrue(source.contains("functional_first_write_bench_description"))
        assertTrue(source.contains("FlexFuelWriteSandbox.Value.ENABLED"))
        assertTrue(source.contains("FlexFuelWriteSandbox.Value.DISABLED"))
        assertTrue(source.contains("This control is deliberately isolated from Run All"))
        val dedicatedCard = source.substring(source.indexOf("This control is deliberately isolated from Run All"), runAll)
        assertFalse("Dedicated entry must not be disabled by the campaign state", dedicatedCard.contains("enabled = !state.running"))
        assertTrue(source.contains("FlexFuelWriteSandbox.Session.create()"))
        assertTrue(source.contains("firstWriteSandbox.apply("))
        assertTrue(source.contains("firstWriteSandbox.restore("))
        assertTrue(source.contains("firstWriteSandboxSnapshot.writeCount"))
        assertEquals("The dedicated entry must not add another Run All callback", 1,
            Regex("Button\\(onClick = onRunAll").findAll(source).count())
    }

}
