package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class EcuWriteConsentWiringTest {
    private fun functionBody(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue("Missing function: $signature", start >= 0)
        val parameters = source.indexOf('(', start)
        assertTrue("Missing function parameters: $signature", parameters >= 0)
        var parameterDepth = 0
        var closeParameters = -1
        for (index in parameters until source.length) {
            when (source[index]) {
                '(' -> parameterDepth++
                ')' -> {
                    parameterDepth--
                    if (parameterDepth == 0) {
                        closeParameters = index
                        break
                    }
                }
            }
        }
        assertTrue("Unclosed function parameters: $signature", closeParameters >= 0)
        val open = source.indexOf('{', closeParameters + 1)
        assertTrue("Missing function body: $signature", open >= 0)
        var depth = 0
        for (index in open until source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(start, index + 1)
                }
            }
        }
        throw AssertionError("Unbalanced function body: $signature")
    }

    @Test fun genericJ2534UdsMethodsAreReadOnlyAndSendOnlyIsTesterPresent() {
        val bridge = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt").readText()
        val exchange = functionBody(bridge, "override suspend fun exchange(")
        val sendOnly = functionBody(bridge, "override suspend fun sendOnly(")
        assertTrue(exchange.indexOf("ReadOnlyUdsPayloadPolicy.allowsExchange(payload)") >= 0)
        assertTrue(sendOnly.indexOf("ReadOnlyUdsPayloadPolicy.allowsSendOnly(payload)") >= 0)
    }

    @Test fun j2534BridgeMutationBoundariesRejectUnclaimedApproval() {
        val bridge = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt").readText()
        val entries = listOf(
            "suspend fun clearStandardObdDtcs(",
            "suspend fun exchangeOperatorUds(",
            "suspend fun sendOperatorUdsOnly("
        )
        for (entry in entries) {
            val body = functionBody(bridge, entry)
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
            val body = functionBody(manager, entry)
            assertTrue("Approval can be replayed at $entry", body.contains("claimForOperation()"))
        }
    }

    @Test fun genericFlashWriterRequiresSingleUseConsentAtEveryEraseAndWrite() {
        val transaction = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/EcuWriteTransaction.kt").readText()
        val entry = functionBody(transaction,
            "suspend fun execute(\n        request: Request,\n        journalFile:")
        assertTrue(entry.contains("approval.claimForOperation()"))
        assertTrue(entry.contains("EcuWriteConsentFlow.requireCurrentForTransmit(approval, isOperatorContextCurrent)"))
        assertTrue(entry.contains("beforeDestructiveCommand"))
        val engine = transaction.substring(transaction.indexOf("internal class EcuWriteExecutionEngine"))
        assertTrue(functionBody(engine, "private suspend fun eraseSector(").contains("beforeDestructiveCommand()"))
        assertTrue(functionBody(engine, "private suspend fun writeUnit(").contains("beforeDestructiveCommand()"))
    }

    @Test fun genericStnExchangeIsReadOnlyAndOperatorWritesUseGuardedInternalRoute() {
        val stn = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/StnUdsPayloadTransport.kt").readText()
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val read = functionBody(stn, "override suspend fun exchange(")
        val operator = functionBody(stn, "internal suspend fun exchangeOperator(")
        assertTrue(read.contains("ReadOnlyUdsPayloadPolicy.allowsExchange(payload)"))
        assertTrue(operator.contains("approval: EcuWriteConsentFlow.Approval"))
        assertTrue(operator.contains("EcuWriteConsentFlow.requireCurrentForTransmit(approval, isOperatorContextCurrent)"))
        assertTrue(functionBody(manager, "suspend fun executeQualifiedGmlanControl(").contains(".exchangeOperator(request"))
        assertTrue(functionBody(manager, "suspend fun executeQualifiedFlexFuelParameter(").contains(".exchangeOperator(payload"))
    }

    @Test fun publicAtCommandHelperRejectsRawEcuPayloadBeforeTransport() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val body = functionBody(manager, "suspend fun sendAtCommand(")
        val policy = body.indexOf("AdapterAtCommandPolicy.validate(command)")
        val transport = body.indexOf("sendAtCommandInternal(")
        assertTrue("Public adapter helper must enforce AT-only policy before transport", policy >= 0 && transport > policy)
    }

    @Test fun elmMutationSessionRevalidatesContextAtCommandAndReadbackBoundaries() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val body = functionBody(manager, "private suspend fun <T> withPrimaryObdMutationSession(")
        assertTrue(body.contains("check(approval.claimForOperation())"))
        assertTrue(body.contains("EcuWriteConsentFlow.requireCurrentForTransmit(approval, isCurrent)"))
        assertTrue(body.contains("guard()"))
        assertTrue(body.contains("for (command in listOf("))
    }

    @Test fun directDoIpMutationBatchClaimsConsentBeforeLaunchingNetworkWork() {
        val viewModel = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val body = functionBody(viewModel, "fun readDirectDoIp(")
        val claim = body.indexOf("claimForOperation()")
        val launch = body.indexOf("launchEnhancedUdsRead")
        assertTrue("DoIP write consent must be claimed before network work", claim >= 0 && launch > claim)
        assertTrue(body.contains("operation == DoIpDirectRead.Operation.EXCHANGE"))
    }
}
