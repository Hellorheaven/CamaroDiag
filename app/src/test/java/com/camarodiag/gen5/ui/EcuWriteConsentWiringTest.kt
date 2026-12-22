package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class EcuWriteConsentWiringTest {
    @Test fun everyPhysicalMutationEntryPointClaimsOneFreshApproval() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val entries = listOf(
            "suspend fun clearJ2534StandardDtcs(",
            "suspend fun clearElmStandardDtcs(",
            "private suspend fun <T> withPrimaryObdMutationSession(",
            "suspend fun runElmLegacyMutation(",
            "suspend fun sendRawCanFrameWithStatus(",
            "suspend fun executeQualifiedGmlanControl(",
            "suspend fun executeQualifiedFlexFuelParameter(",
            "suspend fun exchangeJ2534OperatorUds(",
            "suspend fun sendJ2534OperatorUdsOnly("
        )
        for (entry in entries) {
            val start = manager.indexOf(entry)
            assertTrue("Missing mutation entry point: $entry", start >= 0)
            val next = manager.indexOf("\n    /**", start + entry.length)
                .takeIf { it >= 0 } ?: manager.length
            val body = manager.substring(start, next)
            assertTrue("Approval can be replayed at $entry", body.contains("claimForOperation()"))
        }
    }

    @Test fun directDoIpMutationBatchClaimsConsentBeforeLaunchingNetworkWork() {
        val viewModel = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val start = viewModel.indexOf("fun readDirectDoIp(")
        assertTrue(start >= 0)
        val body = viewModel.substring(start).substringBefore("fun ")
        val claim = body.indexOf("claimForOperation()")
        val launch = body.indexOf("launchEnhancedUdsRead")
        assertTrue("DoIP write consent must be claimed before network work", claim >= 0 && launch > claim)
        assertTrue(body.contains("operation == DoIpDirectRead.Operation.EXCHANGE"))
    }
}
