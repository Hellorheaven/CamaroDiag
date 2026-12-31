package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class ElmObdSessionProfileTest {
    @Test fun passiveCaptureUsesVerifiedCanWhenTrialCommandWasRejected() {
        assertEquals(setOf(6), ElmObdSessionProfile.fromObservation(6, true)
            .passiveMonitorProfiles(emptySet()))
        assertEquals(setOf(6, 7, 61), ElmObdSessionProfile.fromObservation(6, true)
            .passiveMonitorProfiles(setOf(7, 61)))
        for (number in listOf(1, 2, 3, 4, 5, 10))
            assertTrue(ElmObdSessionProfile.fromObservation(number, true)
                .passiveMonitorProfiles(emptySet()).isEmpty())
        assertTrue(ElmObdSessionProfile.fromObservation(6, false)
            .passiveMonitorProfiles(emptySet()).isEmpty())
    }

    @Test fun addressedReadCanReuseObservedClassicalCanWithoutRevokingTxRestrictions() {
        for (protocol in 6..9) {
            assertEquals(setOf(protocol), ElmObdSessionProfile.fromObservation(protocol, true)
                .addressedReadProfiles(emptySet()))
            assertTrue(ElmObdSessionProfile.fromObservation(protocol, false)
                .addressedReadProfiles(emptySet()).isEmpty())
        }
        assertEquals(setOf(6, 8), ElmObdSessionProfile.fromObservation(6, true)
            .addressedReadProfiles(setOf(8, 61, 62)))
        for (protocol in listOf(1, 2, 3, 4, 5, 10))
            assertTrue(ElmObdSessionProfile.fromObservation(protocol, true)
                .addressedReadProfiles(emptySet()).isEmpty())
        val manager = java.io.File("src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val raw = manager.substringAfter("fun availableRawCanProfiles()")
            .substringBefore("fun availableMonitorCanProfiles()")
        assertFalse(raw.contains("addressedReadProfiles"))
        assertTrue(manager.substringAfter("fun availableUdsReadProfiles(")
            .substringBefore("val isEnhancedUdsReadAvailable").contains("standardElmProfile.addressedReadProfiles"))
    }

    @Test fun realElmUnknownCommandRefusalIsNotABusTimeoutOrObdFailure() {
        for (profile in 6..9) {
            assertTrue("ATSP$profile accepted does not prove ATMA support",
                ElmObdSessionProfile.monitorCommandExplicitlyRejected("?\r>", "ATMA"))
        }
        assertTrue(ElmObdSessionProfile.monitorCommandExplicitlyRejected("ATMA\r?\r>", "ATMA"))
        assertTrue(ElmObdSessionProfile.monitorCommandExplicitlyRejected("STM\r?\r>", "STM"))
        for (reply in listOf("", "NO DATA", "STOPPED", "CAN ERROR", "BUFFER FULL",
            "?\r7E8 8 03 41 0D 00 00 00 00 00", "OK\r?")) {
            assertFalse(reply, ElmObdSessionProfile.monitorCommandExplicitlyRejected(reply, "ATMA"))
        }
        val manager = java.io.File("src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val raw = manager.substringAfter("fun availableRawCanProfiles()")
            .substringBefore("fun availableMonitorCanProfiles()")
        val passive = manager.substringAfter("fun availableMonitorCanProfiles()")
            .substringBefore("fun availableUdsReadProfiles(")
        assertFalse(raw.contains("passiveMonitorRefused"))
        assertTrue(passive.contains("passiveMonitorRefused"))
        assertTrue(manager.contains("if (transportSessionEpoch.isCurrent(requestedEpoch)) passiveMonitorRefused = true"))
        assertTrue(manager.contains("passiveMonitorRefused = false\n            standardElmProfile"))
    }

    @Test fun monitorRefusalRequiresOneCorrelatedReplyWithoutResidualPrompts() {
        for (command in listOf("ATMA", "STM")) {
            assertTrue(ElmObdSessionProfile.monitorCommandExplicitlyRejected("?", command))
            assertTrue(ElmObdSessionProfile.monitorCommandExplicitlyRejected("$command\r?\r>", command))
            for (reply in listOf("?\r$command", "$command\r$command\r?", ">\r?",
                "$command>\r?", "?>>", "?>\r7E8 03 41 0C 1A")) {
                assertFalse(reply, ElmObdSessionProfile.monitorCommandExplicitlyRejected(reply, command))
            }
            val other = if (command == "ATMA") "STM" else "ATMA"
            assertFalse(ElmObdSessionProfile.monitorCommandExplicitlyRejected("$other\r?", command))
        }
        assertFalse(ElmObdSessionProfile.monitorCommandExplicitlyRejected("?", "ATSP6"))
    }

    @Test fun protocolNumberMustBeAnUnambiguousAdapterReply() {
        for ((raw, expected) in listOf("A7" to 7, "8" to 8, "ATDPN\rA9\r>" to 9,
            "AA" to 10, "3" to 3, "A" to 10)) {
            assertEquals(expected, ElmObdSessionProfile.parseProtocolNumber(raw))
        }
        for (raw in listOf("0", "A0", "NO DATA", "OK", "A7\rA6", "SEARCHING...\rA7", "B", "?"))
            assertNull(raw, ElmObdSessionProfile.parseProtocolNumber(raw))
    }

    @Test fun allConsoleAndUdsCleanupPreservesExtendedOrSlowCanBaseline() = runBlocking {
        for (protocol in 6..9) {
            val expectedHeader = if (protocol in setOf(7,9)) "ATSH 18DB33F1" else "ATSH 7DF"
            val commands = listOf(CanMonitorProtocolPolicy.restoreCommands(false, protocol),
                CanMonitorProtocolPolicy.restoreCommands(true, protocol),
                ElmUdsPayloadTransport.restoreCommandsFor(protocol),
                StnUdsAdapterRestoration.commandsFor(protocol))
            for (sequence in commands) {
                assertEquals(listOf("ATSP$protocol"), sequence.filter { it.startsWith("ATSP") })
                assertEquals(listOf(expectedHeader), sequence.filter { it.startsWith("ATSH") })
                assertTrue(sequence.contains("ATCAF1"))
            }
            val observed = mutableListOf<String>()
            assertTrue(StnUdsAdapterRestoration.restore(protocol) { observed += it; "OK" }.succeeded)
            assertEquals(commands.last(), observed)
        }
    }

    @Test fun physicallyObservedLegacyProtocolsSurviveCleanupWithoutCanHeader() {
        for (protocol in listOf(1, 2, 3, 4, 5, 10)) {
            val profile = ElmObdSessionProfile.fromObservation(protocol, true)
            assertEquals(protocol, profile.protocol)
            val commands = profile.restoreCommands()
            assertTrue(commands.contains("ATD"))
            assertTrue(commands.contains(
                "ATSP" + protocol.toString(16).uppercase(java.util.Locale.ROOT)))
            assertTrue(commands.containsAll(listOf("ATE0", "ATL0", "ATH1", "ATS0")))
            assertFalse("No invented CAN address for protocol $protocol",
                commands.any { it.startsWith("ATSH") })
            assertFalse("Legacy profiles never force CAN autoframing",
                commands.any { it == "ATCAF1" })
            assertEquals(0, ElmObdSessionProfile.fromObservation(protocol, false).protocol)
        }
    }

    @Test fun rawCanPhysicalCommandsVerifyTheActualProtocolBeforeBusTraffic() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt")
            .readText()
        val monitor = source.substringAfter("suspend fun captureCanMonitor(")
            .substringBefore("suspend fun sendRawCanFrameWithStatus(")
        val tx = source.substringAfter("suspend fun sendRawCanFrameWithStatus(")
            .substringBefore("private suspend fun sendAtCommandInternal(")
        assertTrue(monitor.contains("boundCommand(\"ATDPN\", 1_500L)"))
        assertTrue(monitor.contains("CanMonitorProtocolPolicy.verifiedElmProtocol(expected, selected)"))
        assertTrue(monitor.indexOf("verifiedElmProtocol(expected, selected)") <
            monitor.indexOf("boundCommand(monitorCommand"))
        assertTrue(monitor.contains("onDiagnostic(\"< ATDPN:"))
        assertTrue(tx.contains("boundCommand(\"ATDPN\", 1_500L)"))
        assertTrue(tx.contains("CanMonitorProtocolPolicy.verifiedElmProtocol(protocol.toInt(), observedProtocol)"))
        assertTrue(tx.indexOf("verifiedElmProtocol(protocol.toInt(), observedProtocol)") <
            tx.indexOf("val payload = frame.data.joinToString("))
    }

    @Test fun rawMonitorAndPhysicalTransmitAgreeOnDlcPresentation() {
        assertEquals("ATD1", CanConsoleDlcPolicy.SHOW)
        assertEquals("ATD0", CanConsoleDlcPolicy.HIDE)
        for (extended in listOf(false, true)) {
            val commands = CanMonitorProtocolPolicy.setupCommands(extended, false)
            assertTrue(commands.indexOf(CanConsoleDlcPolicy.SHOW) > commands.indexOf("ATH1"))
            assertTrue(commands.indexOf(CanConsoleDlcPolicy.SHOW) < commands.indexOf("ATCAF0"))
            assertTrue(CanMonitorProtocolPolicy.restoreCommands(false).contains(CanConsoleDlcPolicy.HIDE))
        }
        // Confirm that raw TX uses the same policy. Its response is interpreted
        // by the same strict DLC parser as passive CAN monitoring.
        val manager = java.io.File("src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt")
            .readText().substringAfter("suspend fun sendRawCanFrameWithStatus(")
        assertTrue(manager.contains("boundCommand(CanConsoleDlcPolicy.SHOW, 1_000L)"))
        assertTrue(manager.contains("CanConsoleAdapterRestorationPolicy.accepted(dlcResponse)"))
        assertTrue(manager.contains("CanConsoleDlcPolicy.HIDE,"))
    }

    @Test fun missingOrInvalidActualProtocolNeverBecomesABaseline() {
        assertEquals(0, ElmObdSessionProfile.fromObservation(null, true).protocol)
        assertEquals(0, ElmObdSessionProfile.fromObservation(0, true).protocol)
        assertEquals(0, ElmObdSessionProfile.fromObservation(11, true).protocol)
        assertEquals(0, ElmObdSessionProfile.fromObservation(1, false).protocol)
    }

    @Test fun unconfirmedProtocolRestoresAutomaticWithoutInventingCanAddress() {
        val auto = ElmObdSessionProfile.fromObservation(7, false)
        assertEquals(0, auto.protocol)
        assertEquals(3, ElmObdSessionProfile.fromObservation(3, true).protocol)
        assertEquals(9, ElmObdSessionProfile.fromObservation(9, true).protocol)
        assertTrue(auto.restoreCommands().containsAll(listOf("ATD", "ATSP0")))
        assertFalse(auto.restoreCommands().any { it.startsWith("ATSH") })
    }

    @Test fun addressedSessionsVerifyRestoredBusAndRetireOnlyTheirOwnEpoch() {
        val manager=java.io.File("src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val elm=manager.substringAfter("private suspend fun <T> withElmUdsReadSession(")
            .substringBefore("suspend fun <T> withJ2534BridgeUdsSession(")
        val stn=manager.substringAfter("private suspend fun <T> withStnUdsSessionAtEpoch(")
            .substringBefore("fun createStnUdsClient(")
        for (session in listOf(elm,stn)) {
            assertTrue(session.contains("sendAtCommandInternal(\"ATDPN\",1_500L"))
            assertTrue(session.contains("CanMonitorProtocolPolicy.verifiedElmProtocol(originalProfile.protocol,observed)"))
            assertTrue(session.contains("if (!restored) failUnrestorableSession("))
        }
        val failure=manager.substringAfter("private fun failUnrestorableSession(")
            .substringBefore("private val supportedMode01PidsMutex")
        assertTrue(failure.contains("synchronized(adapterLifecycleLock)"))
        assertTrue(failure.indexOf("transportSessionEpoch.isCurrent(expectedEpoch)") <
            failure.indexOf("disconnect()"))
        assertTrue(failure.contains("throw CanAdapterRestorationException(kind)"))
    }
}
