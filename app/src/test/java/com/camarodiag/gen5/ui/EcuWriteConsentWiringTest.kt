package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class EcuWriteConsentWiringTest {
    @Test fun j2534BridgeMutationBoundariesRejectUnclaimedApproval() {
        val bridge = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt").readText()
        val entries = listOf(
            "suspend fun clearStandardObdDtcs(",
            "suspend fun exchangeOperatorUds(",
            "suspend fun sendOperatorUdsOnly("
        )
        for (entry in entries) {
            val start = bridge.indexOf(entry)
            assertTrue("Missing bridge mutation entry point: $entry", start >= 0)
            val end = bridge.indexOf("\n    private fun request(", start)
                .takeIf { it >= 0 } ?: bridge.length
            val body = bridge.substring(start, end)
            val callback = body.indexOf("beforeTransmit()")
            val gate = body.indexOf("EcuWriteConsentFlow.requireCurrentForTransmit(approval) { true }")
            assertTrue("Missing final single-use consent gate at $entry", callback >= 0 && gate > callback)
        }
    }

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
        val body = viewModel.substring(start)
        val claim = body.indexOf("claimForOperation()")
        val launch = body.indexOf("launchEnhancedUdsRead")
        assertTrue("DoIP write consent must be claimed before network work", claim >= 0 && launch > claim)
        assertTrue(body.contains("operation == DoIpDirectRead.Operation.EXCHANGE"))
    }
}
