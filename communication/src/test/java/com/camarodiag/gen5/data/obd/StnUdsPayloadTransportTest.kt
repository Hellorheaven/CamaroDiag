package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StnUdsPayloadTransportTest {
    private val vin = "1G1FA1RXXR0123456"

    @Test fun configuresVerifiedMxPlusAndExchangesCompleteUdsPayload() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") -> "7E8 62 F1 90 " + vin.toByteArray().joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
                else -> "OK"
            }
        }

        val response = transport.exchange(byteArrayOf(0x22, 0xF1.toByte(), 0x90.toByte()), 3000)

        assertArrayEquals(byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte()) + vin.toByteArray(), response)
        assertTrue(commands.contains("STP 33"))
        assertTrue(commands.contains("STCSEGR 1"))
        assertTrue(commands.contains("STCSEGT 1"))
        assertTrue(commands.contains("STCFCPA 7E0, 7E8"))
        assertTrue(commands.any { it.startsWith("STPX h:7E0, d:22F190") })
    }

    @Test fun collectsFinalUdsResponseAfterResponsePending() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") -> "7E8 7F 22 78"
                command == "STMA 1" -> "7E8 62 12 34 AB"
                else -> "OK"
            }
        }

        assertArrayEquals(
            byteArrayOf(0x62, 0x12, 0x34, 0xAB.toByte()),
            transport.exchange(byteArrayOf(0x22, 0x12, 0x34), 1000)
        )
        assertTrue(commands.contains("STMA 1"))
    }

    @Test fun rejectsNonMxPlusHardwareBeforeSendingAnyUdsRequest() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when (command) {
                "STI" -> "STN2255 v5.10.3"
                "STDI" -> "Generic STN adapter"
                else -> "OK"
            }
        }

        assertTrue(runCatching { transport.exchange(byteArrayOf(0x22, 0x12, 0x34), 1000) }.isFailure)
        assertFalse(commands.any { it.startsWith("STPX") })
    }

    @Test fun sendOnlyRejectsAnyPayloadOtherThanSuppressedTesterPresentBeforeAdapterIo() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when (command) {
                "STI" -> "STN2255 v5.10.3"
                "STDI" -> "OBDLink MX+ r3.2.1"
                else -> "OK"
            }
        }
        for (payload in listOf(
            byteArrayOf(0x2E, 0x12, 0x34, 0x56),
            byteArrayOf(0x3B, 0x01, 0x00),
            byteArrayOf(0x36, 0x01, 0xAA),
            byteArrayOf()
        )) {
            assertTrue(runCatching { transport.sendOnly(payload, 1000) }.isFailure)
        }
        assertTrue("Rejected send-only payload must not configure or transmit through the adapter", commands.isEmpty())
    }

    @Test fun genericExchangeRejectsStateChangingServicesBeforeAdapterIo() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when (command) {
                "STI" -> "STN2255 v5.10.3"
                "STDI" -> "OBDLink MX+ r3.2.1"
                else -> "OK"
            }
        }
        for (payload in listOf(
            byteArrayOf(0x2E, 0x12, 0x34, 0x56),
            byteArrayOf(0x3B, 0x01, 0x00),
            byteArrayOf(0x14, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()),
            byteArrayOf(0x31, 0x01, 0x12, 0x34)
        )) assertTrue(runCatching { transport.exchange(payload, 1000) }.isFailure)
        assertTrue("Rejected generic UDS writes must not configure or use the adapter", commands.isEmpty())
    }

    @Test fun operatorExchangeRunsLiveGuardAfterConfigurationAndBeforeStpx() = runBlocking {
        val events = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            events += "send:$command"
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") -> "7E8 6E 12 34"
                else -> "OK"
            }
        }
        val approval = EcuWriteConsentFlow.approval(
            EcuWriteConsentFlow.Step.CONFIRMATION, true, true
        )!!
        assertTrue(approval.claimForOperation())
        transport.exchangeOperator(byteArrayOf(0x2E, 0x12, 0x34, 0x56), 1000, approval) {
            events += "guard"
            true
        }
        val guard = events.indexOf("guard")
        val stpx = events.indexOfFirst { it.startsWith("send:STPX") }
        val lastSetup = events.indexOfLast { it.startsWith("send:") && !it.startsWith("send:STPX") }
        assertTrue(lastSetup >= 0 && guard > lastSetup && guard < stpx)
    }

    @Test fun operatorExchangeGuardFailurePreventsAnyEcuPayload() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when (command) {
                "STI" -> "STN2255 v5.10.3"
                "STDI" -> "OBDLink MX+ r3.2.1"
                else -> "OK"
            }
        }
        assertTrue(runCatching {
            val approval = EcuWriteConsentFlow.approval(
                EcuWriteConsentFlow.Step.CONFIRMATION, true, true
            )!!
            assertTrue(approval.claimForOperation())
            transport.exchangeOperator(byteArrayOf(0x2E, 0x12, 0x34, 0x56), 1000, approval) {
                error("operator context expired")
            }
        }.isFailure)
        assertFalse(commands.any { it.startsWith("STPX") })
    }

    @Test fun genericStnExchangeRejectsUnscopedMemoryReadBeforeAdapterIo() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            "OK"
        }
        val memoryRead = byteArrayOf(0x23, 0x24, 0, 0, 0x10, 0, 0, 0x20)
        assertTrue(runCatching { transport.exchange(memoryRead, 1000) }.isFailure)
        assertTrue("Unscoped memory reads must not configure or use the adapter", commands.isEmpty())
    }

    @Test fun sendsSuppressedTesterPresentWithoutWaitingForEcuReply() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                else -> "OK"
            }
        }

        transport.sendOnly(byteArrayOf(0x3E, 0x80.toByte()), 1000)

        assertTrue(commands.any { it.startsWith("STPX") && it.endsWith("r:0") })
    }

    @Test fun selectsSingleWireCanIso15765PresetWhenRequested() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 63) { command, _ ->
            commands += command
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") -> "7E8 62 F1 90 01"
                else -> "OK"
            }
        }

        assertArrayEquals(byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte(), 0x01), transport.exchange(
            byteArrayOf(0x22, 0xF1.toByte(), 0x90.toByte()), 1000
        ))
        assertTrue(commands.contains("STP 63"))
    }

    @Test fun documentedObdLinkModelsUseIsoTpForHsCanDiagnostics() = runBlocking {
        for (model in listOf("EX", "CX", "LX", "SX", "MX")) {
            val commands = mutableListOf<String>()
            val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
                commands += command
                when {
                    command == "STI" -> "STN2100 v5.10.3"
                    command == "STDI" -> "OBDLink $model r3.2.1"
                    command.startsWith("STPX") -> "7E8 62 12 34"
                    else -> "OK"
                }
            }
            assertArrayEquals(
                "HS-CAN UDS must work for OBDLink $model",
                byteArrayOf(0x62, 0x12, 0x34),
                transport.exchange(byteArrayOf(0x22, 0x12, 0x34), 1000)
            )
            assertTrue("Expected ISO-TP on $model", commands.contains("STP 33"))
            assertTrue("Expected actual UDS transaction on $model",
                commands.any { it.startsWith("STPX h:7E0, d:221234") })
        }
    }

    @Test fun swCanIsRejectedBeforeProtocolSelectionOnUnsupportedObdLinkModels() = runBlocking {
        for (model in listOf("EX", "CX", "LX", "SX")) {
            val commands = mutableListOf<String>()
            val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 63) { command, _ ->
                commands += command
                when (command) {
                    "STI" -> "STN2100 v5.10.3"
                    "STDI" -> "OBDLink $model r3.2.1"
                    else -> "OK"
                }
            }
            val result = runCatching {
                transport.exchange(byteArrayOf(0x22, 0x12, 0x34), 1000)
            }
            assertTrue("GM SW-CAN must fail on $model", result.isFailure)
            assertFalse("Unsupported SW-CAN must not be selected on $model",
                commands.any { it.startsWith("STP ") || it.startsWith("STPX") })
        }
    }

    @Test fun assemblesLongStpxPayloadFromMatchingResponderAndContinuationOnly() = runBlocking {
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") ->
                    "STPX h:7E0, d:22F190\n" +
                        "7E9 62 00 00\n" +
                        "7E8 62F190 31 47 31\n" +
                        "32 33 34 35 36\n" +
                        "7E9 DE AD BE EF\n" +
                        "7E8 37 38 39\n" +
                        ">"
                else -> "OK"
            }
        }
        assertArrayEquals(
            byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte()) +
                "1G123456789".toByteArray(Charsets.US_ASCII),
            transport.exchange(byteArrayOf(0x22, 0xF1.toByte(), 0x90.toByte()), 1500)
        )
    }

    @Test fun rejectsUnattributedStpxTextInsteadOfTreatingItAsEcuBytes() = runBlocking {
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") -> "62 F1 90 01\n7E9 62 F1 90 02\nOK"
                else -> "OK"
            }
        }
        assertTrue(runCatching {
            transport.exchange(byteArrayOf(0x22, 0xF1.toByte(), 0x90.toByte()), 1000)
        }.isFailure)
    }

    @Test fun parsesExtendedCanResponderWithCompactHexPayload() = runBlocking {
        val transport = StnUdsPayloadTransport(0x18DA10F1, 0x18DAF110, 34) { command, _ ->
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") ->
                    "18DAF111 62F190AAAA\n18DAF110 621234AB\n>"
                else -> "OK"
            }
        }
        assertArrayEquals(
            byteArrayOf(0x62, 0x12, 0x34, 0xAB.toByte()),
            transport.exchange(byteArrayOf(0x22, 0x12, 0x34), 1000)
        )
    }

    @Test fun rejectsAResponseForAnotherUdsServiceOnTheCorrectCanId() = runBlocking {
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") -> "7E8 59 02 FF"
                else -> "OK"
            }
        }
        assertTrue(runCatching {
            transport.exchange(byteArrayOf(0x22, 0xF1.toByte(), 0x90.toByte()), 1000)
        }.isFailure)
    }

    @Test fun rejectsResponsePendingThatBelongsToAnotherService() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") -> "7E8 7F 19 78"
                else -> "OK"
            }
        }
        assertTrue(runCatching {
            transport.exchange(byteArrayOf(0x22, 0x12, 0x34), 1000)
        }.isFailure)
        assertFalse(commands.contains("STMA 1"))
    }

    @Test fun ignoresFalseOkSubstringsDuringStnConfiguration() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when (command) {
                "STI" -> "STN2255 v5.10.3"
                "STDI" -> "OBDLink MX+ r3.2.1"
                "STP 33" -> "NOT OK"
                else -> "OK"
            }
        }
        assertTrue(runCatching {
            transport.exchange(byteArrayOf(0x22, 0x12, 0x34), 1000)
        }.isFailure)
        assertFalse("Configuration must fail before a UDS transmission",
            commands.any { it.startsWith("STPX") })
    }

    @Test fun rejectsMixedPositiveAndErrorAcknowledgements() = runBlocking {
        for (reply in listOf("OK\r?", "OK\rCAN ERROR", "OK\rBUFFER FULL")) {
            for (duringSetup in listOf(true, false)) {
                val commands = mutableListOf<String>()
                val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
                    commands += command
                    when {
                        command == "STI" -> "STN2255"
                        command == "STDI" -> "OBDLink MX+"
                        duringSetup && command == "STP 33" -> reply
                        command.startsWith("STPX") -> reply
                        else -> "OK"
                    }
                }
                assertTrue(runCatching {
                    transport.sendOnly(byteArrayOf(0x3E, 0x80.toByte()), 1000)
                }.isFailure)
                assertEquals(!duringSetup, commands.any { it.startsWith("STPX") })
            }
        }
    }

    @Test fun malformedNegativeResponseCannotStartPendingMonitor() = runBlocking {
        for (reply in listOf("7E8 7F 22 78 00", "7E8 7F 22 31 00")) {
            val commands = mutableListOf<String>()
            val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
                commands += command
                when {
                    command == "STI" -> "STN2255"
                    command == "STDI" -> "OBDLink MX+"
                    command.startsWith("STPX") -> reply
                    else -> "OK"
                }
            }
            assertTrue(runCatching {
                transport.exchange(byteArrayOf(0x22, 0x12, 0x34), 1000)
            }.isFailure)
            assertFalse(commands.contains("STMA 1"))
        }
    }

    @Test fun requiresAdapterAckForSuppressedTesterPresent() = runBlocking {
        val transport = StnUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            when {
                command == "STI" -> "STN2255 v5.10.3"
                command == "STDI" -> "OBDLink MX+ r3.2.1"
                command.startsWith("STPX") -> "NO DATA"
                else -> "OK"
            }
        }
        assertTrue(runCatching {
            transport.sendOnly(byteArrayOf(0x3E, 0x80.toByte()), 1000)
        }.isFailure)
    }

    @Test fun compactContinuationUsesConfiguredCanHeaderWidth() = runBlocking {
        val transport=StnUdsPayloadTransport(0x7E0,0x7E8,33) { command,_ ->
            when {
                command=="STI" -> "STN2255"
                command=="STDI" -> "OBDLink MX+"
                command.startsWith("STPX") -> "7E8 62 12 34\n01020304\n>"
                else -> "OK"
            }
        }
        assertArrayEquals(byteArrayOf(0x62,0x12,0x34,1,2,3,4),
            transport.observeRead(byteArrayOf(0x22,0x12,0x34),1000))
    }

    @Test fun rejectsTerminalErrorsOrDataAfterPromptEvenWithPositivePrefix() = runBlocking {
        for (raw in listOf(
            "7E8 62 12 34 01\nBUFFER FULL",
            "7E8 62 12 34 01\nSTOPPED",
            "7E8 62 12 34 01\n?",
            "7E8 62 12 34 01>7E8 62 12 34 02",
            "7E8 62 12 34 01\nBAD CONTINUATION"
        )) {
            val transport=StnUdsPayloadTransport(0x7E0,0x7E8,33) { command,_ ->
                when {
                    command=="STI" -> "STN2255"
                    command=="STDI" -> "OBDLink MX+"
                    command.startsWith("STPX") -> raw
                    else -> "OK"
                }
            }
            val failure=runCatching { transport.observeRead(byteArrayOf(0x22,0x12,0x34),1000) }.exceptionOrNull()
            assertTrue(raw,failure is com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException)
            assertEquals(raw,(failure as com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException).evidence.text)
        }
    }

    @Test fun rejectsOutOfRangeExtendedCanHeaderEvenAfterValidPayload() = runBlocking {
        val raw="18DAF110 62 12 34 01\n20000000 62 12 34 02"
        val transport=StnUdsPayloadTransport(0x18DA10F1,0x18DAF110,34) { command,_ ->
            when {
                command=="STI" -> "STN2255"
                command=="STDI" -> "OBDLink MX+"
                command.startsWith("STPX") -> raw
                else -> "OK"
            }
        }
        val error=runCatching { transport.observeRead(byteArrayOf(0x22,0x12,0x34),1000) }.exceptionOrNull()
        assertTrue(error is com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException)
        assertEquals(raw,(error as com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException).evidence.text)
    }

    @Test fun rejectsCanIdentifierAndProtocolFormatMismatch() {
        assertTrue(runCatching { StnUdsPayloadTransport(0x7E0, 0x7E8, 34) { _, _ -> "OK" } }.isFailure)
        assertTrue(runCatching { StnUdsPayloadTransport(0x18DA10F1, 0x18DAF110, 34) { _, _ -> "OK" } }.isSuccess)
        assertTrue(runCatching { StnUdsPayloadTransport(0x7E0, 0x7E8, 63) { _, _ -> "OK" } }.isSuccess)
        assertTrue(runCatching { StnUdsPayloadTransport(0x18DA10F1, 0x18DAF110, 63) { _, _ -> "OK" } }.isFailure)
    }
}
