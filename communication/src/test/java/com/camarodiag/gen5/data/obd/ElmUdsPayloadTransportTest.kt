package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ElmUdsPayloadTransportTest {
    @Test fun adapterObservationDeadlineNeverRestartsForConfigurationCommands() {
        var now=0L
        val deadline=DiagnosticReadDeadline(1000){now}
        assertEquals(1000L,deadline.remainingMs())
        now=600_000_000L
        assertEquals(400L,deadline.remainingMs())
        now=999_999_999L
        assertEquals(1L,deadline.remainingMs())
        now=1_000_000_000L
        assertTrue(runCatching { deadline.remainingMs() }.exceptionOrNull() is java.util.concurrent.TimeoutException)
    }

    @Test fun gmIdentityReadsVinC1C9ButRejectsUnqualifiedHistoryBeforeTx() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = ElmUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            when (command) {
                "ATDPN" -> "6"
                "021AC1" -> "7E8 06 5A C1 00 C1 02 2B"
                "021AC9" -> "7E8 06 5A C9 00 C1 02 2B"
                "021A90" -> {
                    // GM VIN is a multi-frame ISO-TP application response.
                    val vin = "1G1FA1RXXR0123456".toByteArray(Charsets.US_ASCII)
                    val payload = byteArrayOf(0x5A,0x90.toByte()) + vin
                    val frame1 = "7E8 10 13 " + payload.take(6).joinToString(" ") { "%02X".format(it.toInt() and 255) }
                    val rest = payload.drop(6).chunked(7).mapIndexed { i, part ->
                        "7E8 %02X ".format(0x21 + i) + part.joinToString(" ") { "%02X".format(it.toInt() and 255) }
                    }
                    (listOf(frame1) + rest).joinToString("\r")
                }
                else -> "OK"
            }
        }
        // None of these unqualified requests may change adapter configuration.
        for (invalid in listOf(
            byteArrayOf(0x1A,0x29), byteArrayOf(0x1A,0x91.toByte()),
            byteArrayOf(0x1A,0xC1.toByte(),1), byteArrayOf(0xAE.toByte(),1)
        )) {
            assertTrue(runCatching { transport.exchange(invalid,3000) }.isFailure)
            assertTrue(commands.isEmpty())
        }
        assertArrayEquals(byteArrayOf(0,0xC1.toByte(),2,0x2B),
            UdsClient(transport).readGmlanIdentityIdentifier(0xC1))
        assertArrayEquals(byteArrayOf(0,0xC1.toByte(),2,0x2B),
            UdsClient(transport).readGmlanIdentityIdentifier(0xC9))
        assertEquals("1G1FA1RXXR0123456",
            UdsClient(transport).readGmlanIdentityIdentifier(0x90)!!.toString(Charsets.US_ASCII))
        assertEquals(1,commands.count { it == "ATDPN" })
        assertEquals(listOf("021AC1","021AC9","021A90"),
            commands.filter { it.startsWith("021A") })
    }

    @Test fun nativeGmReadIsSupportedBySelectedStnIsoTpWithoutGds2() = runBlocking {
        val commands = mutableListOf<String>()
        val vin = "1G1FA1RXXR0123456"
        val vinHex = (byteArrayOf(0x5A,0x90.toByte()) +
            vin.toByteArray(Charsets.US_ASCII))
            .joinToString(" ") { "%02X".format(it.toInt() and 255) }
        val stn = StnUdsPayloadTransport(0x7E0,0x7E8,33) { command,_ ->
            commands += command
            when {
                command=="STI" -> "STN1170"
                command=="STDI" -> "OBDLink MX+"
                command.startsWith("STPX ") && command.contains("d:1A90") ->
                    "7E9 5A 90 41\r7E8 $vinHex"
                command.startsWith("STPX ") && command.contains("d:1AC1") ->
                    "7E8 5A C1 00 C1 02 2B"
                command.startsWith("STPX ") && command.contains("d:1AC9") ->
                    "7E8 7F 1A 31"
                else -> "OK"
            }
        }
        val client = UdsClient(stn)
        assertEquals(vin,client.readGmlanIdentityIdentifier(0x90)!!.toString(Charsets.US_ASCII))
        assertArrayEquals(byteArrayOf(0,0xC1.toByte(),2,0x2B),
            client.readGmlanIdentityIdentifier(0xC1))
        assertNull(client.readGmlanIdentityIdentifier(0xC9))
        assertTrue(commands.any { it.startsWith("STPX ") && it.contains("d:1A90") })
        assertEquals(3,commands.count { it.startsWith("STPX ") })
        assertFalse(commands.any { it.startsWith("STMA ") })
    }

    @Test fun physicalReadOn250kReassemblesOnlySelectedResponder() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = ElmUdsPayloadTransport(0x7E0, 0x7E8, 35) { command, _ ->
            commands += command
            if (command == "03221234")
                "7E9 04 62 12 34 FF\r7E8 10 0A 62 12 34 01 02 03\r7E8 21 04 05 06 07"
            else if (command == "ATDPN") "8" else "OK"
        }
        assertArrayEquals(byteArrayOf(0x62,0x12,0x34,1,2,3,4,5,6,7),
            transport.exchange(byteArrayOf(0x22,0x12,0x34), 3000))
        assertTrue(commands.containsAll(listOf("ATSP8", "ATSH 7E0", "ATCRA 7E8", "ATFCSH 7E0", "ATCFC1")))
    }

    @Test fun wrongOrUnconfirmedNetworkPreventsAnyAddressedRead() = runBlocking {
        for (reply in listOf("8", "?", "OK", "6\r8", "NO DATA")) {
            val commands = mutableListOf<String>()
            val transport = ElmUdsPayloadTransport(0x241, 0x641, 33) { command, _ ->
                commands += command
                if (command == "ATDPN") reply else "OK"
            }
            assertTrue(runCatching {
                transport.exchange(byteArrayOf(0x22, 0xF1.toByte(), 0x90.toByte()), 3000)
            }.isFailure)
            assertTrue(commands.contains("ATDPN"))
            assertFalse(commands.any { !it.startsWith("AT") })
        }
    }

    @Test fun supportsSplitAndCompact29BitHeaders() {
        val expected = byteArrayOf(0x62,0x12,0x34,0x55)
        for (header in listOf("18 DA F1 10", "18DAF110")) {
            assertArrayEquals(expected, ElmUdsPayloadTransport.decode(
                "$header 04 62 12 34 55", 0x18DAF110, true))
        }
    }

    @Test fun compactElmFramesRetainAddressAndIsoTpSequence() {
        val expected = byteArrayOf(0x62,0x12,0x34,1,2,3,4,5,6,7)
        for ((header, responder, extended) in listOf(
            Triple("7E8", 0x7E8, false),
            Triple("18DAF110", 0x18DAF110, true)
        )) {
            for (separator in listOf("", " ")) {
                val frames = "$header${separator}100A621234010203\r$header${separator}2104050607"
                assertArrayEquals(expected, ElmUdsPayloadTransport.decode(frames, responder, extended))
            }
            for (bad in listOf(
                "${header}100A621234010203\r${header}2204050607",
                "${header}0462123",
                "${header}04621234GG",
                "${header}0462123455\r${header}0462123455",
                "${header}100A621234010203"
            )) {
                assertTrue(bad, runCatching {
                    ElmUdsPayloadTransport.decode(bad, responder, extended)
                }.isFailure)
            }
        }
        assertTrue(runCatching {
            ElmUdsPayloadTransport.decode("7E90462123455", 0x7E8, false)
        }.isFailure)
    }

    @Test fun rejectsMissingWrongSequenceDuplicateOrWrongResponder() {
        for (input in listOf(
            "7E9 04 62 12 34 55",
            "7E8 10 0A 62 12 34 01 02 03",
            "7E8 10 0A 62 12 34 01 02 03\n7E8 22 04 05 06 07",
            "7E8 04 62 12 34 55\n7E8 04 62 12 34 55",
            "7E8 04 62 12",
            "7E8 04 62 12 34 55\nBUFFER FULL"
        )) assertTrue(input, runCatching {
            ElmUdsPayloadTransport.decode(input, 0x7E8, false)
        }.isFailure)
    }

    @Test fun terminalPromptDoesNotPermitFurtherFramesOrErrors() {
        val valid = "7E8 04 62 12 34 55"
        val expected = byteArrayOf(0x62, 0x12, 0x34, 0x55)
        assertArrayEquals(expected, ElmUdsPayloadTransport.decode("$valid\r>", 0x7E8, false))
        for (suffix in listOf(
            "\rRX ERROR", "\rDATA ERROR", "\rLV RESET", "\rFB ERROR",
            "\rFC: ERROR", ">?", ">7E9 04 62 12 34 56"
        )) {
            assertTrue(suffix, runCatching {
                ElmUdsPayloadTransport.decode(valid + suffix, 0x7E8, false)
            }.isFailure)
        }
    }

    @Test fun observationPreservesCompleteWrongServiceAndPendingButNotInvalidFraming() = runBlocking {
        for ((wire, expected) in listOf(
            "7E8 02 52 01" to byteArrayOf(0x52,1),
            "7E8 03 7F 22 78" to byteArrayOf(0x7F,0x22,0x78)
        )) {
            var requests=0
            val transport=ElmUdsPayloadTransport(0x7E0,0x7E8,33) { command,_ ->
                if(command=="03221234"){requests++;wire}else if(command=="ATDPN")"6" else "OK"
            }
            val q=byteArrayOf(0x22,0x12,0x34)
            assertArrayEquals(expected,transport.observeRead(q,1000))
            assertEquals(1,requests)
            assertTrue(runCatching { transport.exchange(q,1000) }.isFailure)
            assertTrue(runCatching { transport.observeRead(byteArrayOf(0x2E,0x12,0x34,1),1000) }.isFailure)
            assertEquals(2,requests)
        }
        val invalid=ElmUdsPayloadTransport(0x7E0,0x7E8,33) { command,_ ->
            if(command=="03221234")"7E8 04 62 12" else if(command=="ATDPN")"6" else "OK"
        }
        val failure=runCatching { invalid.observeRead(byteArrayOf(0x22,0x12,0x34),1000) }.exceptionOrNull()
        assertTrue(failure is com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException)
        val evidence=(failure as com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException).evidence
        assertEquals("ELM",evidence.transport)
        assertEquals("7E8 04 62 12",evidence.text)
        assertFalse(evidence.truncated)
    }

    @Test fun stnObservationPreservesPendingWithoutStartingMonitor() = runBlocking {
        val commands=mutableListOf<String>()
        val transport=StnUdsPayloadTransport(0x7E0,0x7E8,33) { command,_ ->
            commands+=command
            when {
                command=="STI" -> "STN1170"
                command=="STDI" -> "OBDLink MX+"
                command.startsWith("STPX ") -> "7E8 7F 22 78"
                command.startsWith("STMA ") -> error("unexpected monitor")
                else -> "OK"
            }
        }
        assertArrayEquals(byteArrayOf(0x7F,0x22,0x78),
            transport.observeRead(byteArrayOf(0x22,0x12,0x34),1000))
        assertEquals(1,commands.count { it.startsWith("STPX ") })
        assertFalse(commands.any { it.startsWith("STMA ") })
        assertTrue(runCatching { transport.observeRead(byteArrayOf(0x14,0xFF.toByte(),0xFF.toByte(),0xFF.toByte()),1000) }.isFailure)
        assertEquals(1,commands.count { it.startsWith("STPX ") })
    }

    @Test fun genericExchangeRejectsAllStateChangingUdsServicesBeforeAdapterConfiguration() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = ElmUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            "OK"
        }
        val mutatingOrAmbiguous = listOf(
            byteArrayOf(0x10, 0x02), byteArrayOf(0x10, 0x03),
            byteArrayOf(0x11, 0x01), byteArrayOf(0x14, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()),
            byteArrayOf(0x27, 0x01), byteArrayOf(0x28, 0x01, 0x03),
            byteArrayOf(0x2E, 0x12, 0x34, 0x56), byteArrayOf(0x2F, 0x12, 0x34, 0x03),
            byteArrayOf(0x31, 0x01, 0x12, 0x34), byteArrayOf(0x34, 0x00, 0x44),
            byteArrayOf(0x36, 0x01, 0x00), byteArrayOf(0x37),
            byteArrayOf(0x3B, 0x01, 0x00), byteArrayOf(0x3D, 0x24, 0x00, 0x10, 0x00, 0x20),
            byteArrayOf(0x85, 0x01), byteArrayOf()
        )
        for (payload in mutatingOrAmbiguous) {
            assertTrue(payload.joinToString("") { "%02X".format(it.toInt() and 0xFF) },
                runCatching { transport.exchange(payload, 1000) }.isFailure)
        }
        assertTrue("Rejected ELM requests must not configure the adapter or send an ECU payload", commands.isEmpty())
    }

    @Test fun elmSendOnlyNeverTransmitsAnEcuPayload() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = ElmUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            "OK"
        }
        assertTrue(runCatching {
            transport.sendOnly(byteArrayOf(0x3E, 0x80.toByte()), 1000)
        }.isFailure)
        assertTrue(runCatching {
            transport.sendOnly(byteArrayOf(0x2E, 0x12, 0x34, 0x56), 1000)
        }.isFailure)
        assertTrue(commands.isEmpty())
    }

    @Test fun configurationFailureAndMutatingRequestsNeverSendEcuPayload() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = ElmUdsPayloadTransport(0x7E0, 0x7E8, 33) { command, _ ->
            commands += command
            if (command == "ATCRA 7E8") "?" else "OK"
        }
        assertTrue(runCatching { transport.exchange(byteArrayOf(0x2E,0x12,0x34,0x55), 1000) }.isFailure)
        assertTrue(commands.isEmpty())
        assertTrue(runCatching { transport.exchange(byteArrayOf(0x22,0x12,0x34), 1000) }.isFailure)
        assertFalse(commands.any { it == "03221234" })
    }
}
