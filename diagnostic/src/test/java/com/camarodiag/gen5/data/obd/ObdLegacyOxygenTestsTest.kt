package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ObdLegacyOxygenTestsTest {
    @Test fun historicalMode05ScalesDoNotInferVerdictsOrUnknownUnits() {
        val voltage = ObdMode05Result(1,1,listOf(90)).decoded
        assertEquals("V",voltage?.scaled?.unit)
        assertEquals(0.45,requireNotNull(voltage?.scaled).value,0.000001)
        val timing = requireNotNull(ObdMode05Result(5,2,listOf(40,50,100)).decoded?.scaled)
        assertEquals("s",timing.unit)
        assertEquals(0.16,timing.value,0.000001)
        assertEquals(0.2,requireNotNull(timing.minimum),0.000001)
        assertEquals("BELOW",timing.numericRelation)
        val manufacturer = requireNotNull(ObdMode05Result(0x21,1,listOf(40,50,100)).decoded?.scaled)
        assertEquals("manufacturer-test",manufacturer.name)
        assertEquals(.16,manufacturer.value,1e-9)
        val unknown = requireNotNull(ObdMode05Result(0x81,1,listOf(40,50,100)).decoded)
        assertNull(unknown.scaled)
        assertEquals("283264",unknown.encodedDataHex)
        assertNull(ObdMode05Result(5,3,listOf(40,50,100)).decoded)
        assertNull(ObdMode05Result(5,1,listOf(40,50)).decoded)
    }

    @Test fun exactProtocolNumberIsRequired() {
        assertEquals(3, ObdLegacyOxygenTests.protocolNumber("ATDPN\rA3\r>"))
        assertEquals(6, ObdLegacyOxygenTests.protocolNumber("6"))
        assertNull(ObdLegacyOxygenTests.protocolNumber("A0"))
        assertNull(ObdLegacyOxygenTests.protocolNumber("3\r6"))
        assertNull(ObdLegacyOxygenTests.protocolNumber("ISO 9141-2"))
    }

    @Test fun discoversOnlyAnnouncedSensorsAndTids() = runBlocking {
        val commands = mutableListOf<String>()
        val report = ObdLegacyOxygenTests.scan(3, { command, _ ->
            commands += command
            when (command) {
                "0100" -> "410000002000"
                "0113" -> "411301"
                "050001" -> "05 00 01\r45000188000000\r>"
                "050101" -> "4501015A"
                "050501" -> "450501283264"
                else -> error("Unexpected command: $command")
            }
        }, clockMs = { 0L })
        assertEquals(listOf("0100", "0113", "050001", "050101", "050501"), commands)
        assertEquals(setOf(1), report.sensorMasks)
        assertTrue(report.complete)
        assertTrue(report.hasTestResults)
        assertEquals(listOf(0x45, 5, 1, 0x28, 0x32, 0x64),
            report.reads.last().positiveRecords.single())
        assertEquals(mapOf(0x13 to setOf(1)), report.presenceByPid)
        val sensor = report.sensorInventories.single()
        assertTrue(sensor.complete)
        assertEquals(setOf(1,5), sensor.advertisedTids)
        assertEquals(setOf(1,5), sensor.queriedTids)
        assertEquals(listOf(ObdMode05Result(1,1,listOf(0x5A)),
            ObdMode05Result(5,1,listOf(0x28,0x32,0x64))), sensor.results)
        assertTrue(sensor.unresolvedTids.isEmpty())
    }

    @Test fun wrongSensorAndTruncatedRecordsAreNotEvidence() = runBlocking {
        val report = ObdLegacyOxygenTests.scan(5, { command, _ ->
            when (command) {
                "0100" -> "410000002000"
                "0113" -> "411301"
                "050001" -> "45000188000000"
                "050101" -> "4501025A"
                "050501" -> "4505012832"
                else -> error("Unexpected command: $command")
            }
        }, clockMs = { 0L })
        assertFalse(report.complete)
        assertFalse(report.hasTestResults)
        assertTrue(report.reads.takeLast(2).all { it.positiveRecords.isEmpty() })
        val sensor = report.sensorInventories.single()
        assertTrue(sensor.supportComplete)
        assertEquals(setOf(1,5), sensor.unresolvedTids)
        assertTrue(sensor.unqueriedTids.isEmpty())
        assertFalse(sensor.complete)
    }

    @Test fun budgetStopsRequestsWithoutInventingCompletion() = runBlocking {
        var clock = 0L
        val requests = mutableListOf<Pair<String, Long>>()
        val report = ObdLegacyOxygenTests.scan(1, { command, timeout ->
            requests += command to timeout
            clock += timeout
            "410000002000"
        }, budgetMs = 10, clockMs = { clock })
        assertEquals(listOf("0100" to 10L), requests)
        assertFalse(report.complete)
        assertFalse(report.hasTestResults)
    }

    @Test fun validRecordWithMalformedPeerIsNotCompleteSensorEvidence() = runBlocking {
        val report = ObdLegacyOxygenTests.scan(3, { command, _ ->
            when (command) {
                "0100" -> "410000002000"
                "0113" -> "411301"
                "050001" -> "45000180000000"
                "050101" -> "4501015A\n4501025B"
                else -> error("Unexpected command: $command")
            }
        }, clockMs = { 0L })
        val sensor = report.sensorInventories.single()
        assertTrue(sensor.supportComplete)
        assertEquals(listOf(ObdMode05Result(1,1,listOf(0x5A))), sensor.results)
        assertEquals(setOf(1), sensor.incompleteResponseTids)
        assertFalse(sensor.complete)
        assertFalse(report.complete)
    }

    @Test fun budgetDistinguishesUnqueriedTestsAndKeepsPresenceLayoutsSeparate() = runBlocking {
        var clock = 0L
        val report = ObdLegacyOxygenTests.scan(3, { command, _ ->
            when (command) {
                "0100" -> "410000002008"
                "0113" -> "411301"
                "011D" -> "411D02"
                "050001" -> "45000188000000"
                "050101" -> { clock = 20; "4501015A" }
                else -> error("Unexpected command: $command")
            }
        }, budgetMs = 20, clockMs = { clock })
        assertEquals(mapOf(0x13 to setOf(1),0x1D to setOf(2)), report.presenceByPid)
        val first = report.sensorInventories.first()
        assertEquals(setOf(1,5), first.advertisedTids)
        assertEquals(setOf(1), first.queriedTids)
        assertEquals(setOf(5), first.unqueriedTids)
        assertEquals(setOf(1,5), first.unresolvedTids)
        assertEquals(setOf(1),first.incompleteResponseTids)
        assertTrue(first.results.isEmpty())
        assertEquals("4501015A",report.reads.last().rawResponse)
        assertFalse(report.sensorInventories.last().supportComplete)
        assertFalse(report.complete)
    }

    @Test fun unsupportedOptionalBitmapDoesNotTriggerBlindProbing() = runBlocking {
        val commands = mutableListOf<String>()
        val report = ObdLegacyOxygenTests.scan(4, { command, _ ->
            commands += command
            when (command) {
                "0100" -> "410000002000"
                "0113" -> "411301"
                "050001" -> "NO DATA"
                else -> error("Unexpected command: $command")
            }
        }, clockMs = { 0L })
        assertEquals(listOf("0100", "0113", "050001"), commands)
        assertFalse(report.complete)
        assertFalse(report.hasTestResults)
    }

    @Test fun legacyMode06DecodesBothLimitTypesWithoutInventingMonitorPass() = runBlocking {
        val commands = mutableListOf<String>()
        val result = ObdLegacyOxygenTests.scanMode06({ command, _ ->
            commands += command
            when (command) {
                "0600" -> "4600FF40000001"
                "0620" -> "4620FF80000000"
                "0602" -> "46028400100000\r46021600320020"
                "0621" -> "46210100010002"
                else -> error("Unexpected command: $command")
            }
        }, clockMs = { 0L })
        assertEquals(listOf("0600", "0620", "0602", "0621"), commands)
        assertTrue(result?.contains("TID=02 CID=04 LIMIT_TYPE=MIN RAW=0010 LIMIT_RAW=0000") == true)
        assertTrue(result?.contains("TID=02 CID=16 LIMIT_TYPE=MAX RAW=0032 LIMIT_RAW=0020") == true)
        assertTrue(result?.contains("TID=21 CID=01 LIMIT_TYPE=MAX RAW=0001 LIMIT_RAW=0002") == true)
        assertFalse(result.orEmpty().contains("PARTIAL"))
        assertFalse(result.orEmpty().contains("PASS"))
    }

    @Test fun legacyMode06EvidencePreservesRawLimitAndUnqueriedTids() = runBlocking {
        var clock = 0L
        val report = ObdLegacyOxygenTests.scanMode06Evidence({ command, _ ->
            when (command) {
                "0600" -> "4600FFC0000000"
                "0601" -> { clock = 100; "46018400100020" }
                else -> error("Unexpected command: $command")
            }
        },budgetMs=100,clockMs={clock})
        assertEquals(setOf(1,2),report.supportedTids)
        assertTrue(report.supportComplete)
        assertFalse(report.complete)
        assertEquals(setOf(2),report.unqueriedTids)
        assertEquals("4600FFC0000000",report.pages.single().rawResponse)
        assertEquals("46018400100020",report.reads.first().rawResponse)
        assertTrue(report.reads.first().decoded.isEmpty())
        assertFalse(report.reads.first().complete)
        assertFalse(report.reads.last().queried)
        assertTrue(report.summary.orEmpty().contains("UNQUERIED_TIDS=02"))
    }

    @Test fun lateAndReversedLegacyDiscoveryCannotAdvertiseTests() = runBlocking {
        for (elapsed in listOf(10L,11L,-1L)) {
            var clock=0L
            val mode05=ObdLegacyOxygenTests.scan(3,{ _,_ ->
                clock+=elapsed
                "410000002000"
            },10L,{clock})
            assertFalse(mode05.complete)
            assertTrue(mode05.sensorMasks.isEmpty())
            assertTrue(mode05.reads.single().positiveRecords.isEmpty())
            clock=0
            val mode06=ObdLegacyOxygenTests.scanMode06Evidence({ _,_ ->
                clock+=elapsed
                "4600FF80000000"
            },10L,{clock})
            assertFalse(mode06.complete)
            assertTrue(mode06.supportedTids.isEmpty())
            assertEquals("4600FF80000000",mode06.pages.single().rawResponse)
            assertTrue(mode06.pages.single().positiveRecords.isEmpty())
        }
    }

    @Test fun legacyMode05MixedContinuationDoesNotInventSupportedTests() = runBlocking {
        suspend fun scan(first: String, continuation: String?): Pair<ObdMode05Report,List<String>> {
            val commands = mutableListOf<String>()
            val report = ObdLegacyOxygenTests.scan(3,{ command,_ ->
                commands += command
                when(command) {
                    "0100" -> "410000002000"
                    "0113" -> "411301"
                    "050001" -> first
                    "052001" -> requireNotNull(continuation)
                    "050101","050201" -> "45"+command.drop(2)+"5A"
                    else -> error("Unexpected $command")
                }
            },clockMs={0L})
            return report to commands
        }
        val (mixed,commands) = scan("45000180000001\n45000140000000",null)
        assertEquals(listOf("0100","0113","050001","050101","050201"),commands)
        assertEquals(setOf(1,2),mixed.sensorInventories.single().advertisedTids)
        assertFalse(mixed.sensorInventories.single().supportComplete)
        assertFalse(mixed.complete)

        val (later,laterCommands) = scan("45000180000001","45200180000000\n45200140000000")
        assertEquals(listOf("0100","0113","050001","052001","050101"),laterCommands)
        assertEquals(setOf(1),later.sensorInventories.single().advertisedTids)
        val rejected = later.reads.single { it.command == "052001" }
        assertEquals("45200180000000\n45200140000000",rejected.rawResponse)
        assertTrue(rejected.positiveRecords.isEmpty())
        assertFalse(later.complete)

        val (terminal,_) = scan("45000180000000\n45000140000000",null)
        assertTrue(terminal.complete)
    }

    @Test fun legacyMode06MixedContinuationRetainsOnlyAdmittedObservations() = runBlocking {
        suspend fun scan(first: String, continuation: String?): Pair<ObdLegacyMode06Report,List<String>> {
            val commands = mutableListOf<String>()
            val report = ObdLegacyOxygenTests.scanMode06Evidence({ command,_ ->
                commands += command
                when(command) {
                    "0600" -> first
                    "0620" -> requireNotNull(continuation)
                    "0601","0602" -> "46"+command.drop(2)+"0100010002"
                    else -> error("Unexpected $command")
                }
            },clockMs={0L})
            return report to commands
        }
        val (mixed,commands) = scan("4600FF80000001\n4600FF40000000",null)
        assertEquals(listOf("0600","0601","0602"),commands)
        assertEquals(setOf(1,2),mixed.supportedTids)
        assertFalse(mixed.pages.single().complete)
        assertFalse(mixed.supportComplete)

        val (later,laterCommands) = scan("4600FF80000001","4620FF80000000\n4620FF40000000")
        assertEquals(listOf("0600","0620","0601"),laterCommands)
        assertEquals(setOf(1),later.supportedTids)
        assertEquals("4620FF80000000\n4620FF40000000",later.pages.last().rawResponse)
        assertTrue(later.pages.last().positiveRecords.isEmpty())
        assertFalse(later.complete)

        val (terminal,_) = scan("4600FF80000000\n4600FF40000000",null)
        assertTrue(terminal.complete)
    }

    @Test fun legacyFinalDeadlinePreservesTimelySensorAndMonitorRecords() = runBlocking {
        for (regressed in listOf(false,true)) {
            val requests = mutableListOf<String>()
            var samples = 0
            val mode05 = ObdLegacyOxygenTests.scan(3, { command, _ ->
                requests += command
                when(command) {
                    "0100" -> "410000002000"
                    "0113" -> "411301"
                    "050001" -> "45000180000000"
                    "050101" -> "4501015A"
                    else -> error("Unexpected $command")
                }
            },budgetMs=100L,clockMs={ if(++samples>=10) (if(regressed) -1L else 100L) else 0L })
            assertEquals(listOf("0100","0113","050001","050101"),requests)
            assertEquals(10,samples)
            assertTrue(mode05.hasTestResults)
            assertTrue(mode05.sensorInventories.single().complete)
            assertFalse(mode05.complete)
            requests.clear()
            samples = 0
            val mode06 = ObdLegacyOxygenTests.scanMode06Evidence({ command, _ ->
                requests += command
                when(command) {
                    "0600" -> "4600FF80000000"
                    "0601" -> "46018400100020"
                    else -> error("Unexpected $command")
                }
            },budgetMs=100L,clockMs={ if(++samples>=6) (if(regressed) -1L else 100L) else 0L })
            assertEquals(listOf("0600","0601"),requests)
            assertEquals(6,samples)
            assertTrue(mode06.supportComplete)
            assertTrue(mode06.reads.single().complete)
            assertTrue(mode06.campaignDeadlineExpired)
            assertFalse(mode06.complete)
            assertTrue(mode06.summary.orEmpty().endsWith("PARTIAL"))
        }
    }

    @Test fun legacyMode06RejectsCanBitmapAndMarksTruncatedResultPartial() = runBlocking {
        assertNull(ObdLegacyOxygenTests.scanMode06({ _, _ -> "460080000000" }, clockMs = { 0L }))
        val result = ObdLegacyOxygenTests.scanMode06({ command, _ ->
            when (command) {
                "0600" -> "4600FF80000000"
                "0601" -> "46020100010002"
                else -> error("Unexpected command: $command")
            }
        }, clockMs = { 0L })
        assertEquals("TID=01: N/A\nPARTIAL", result)
    }
}
