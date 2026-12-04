package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.ArrayDeque

class UdsClientTest {
    private class FakeTransport(frames: List<CanFrame>) : RawCanFrameTransport {
        val sent = mutableListOf<CanFrame>()
        private val incoming = ArrayDeque(frames)
        override suspend fun send(frame: CanFrame) { sent += frame }
        override suspend fun receive(timeoutMs: Long): CanFrame? =
            if (incoming.isEmpty()) null else incoming.removeFirst()
    }

    private fun response(vararg payload: Int) =
        CanFrame(0x7E8, byteArrayOf(payload.size.toByte()) + payload.map { it.toByte() }.toByteArray())

    private fun verifiedPolicy(
        writeDids: Set<Int> = emptySet(),
        sessions: Set<Int> = setOf(0x01, 0x02),
        memoryRegions: List<UdsMemoryRegion> = emptyList(),
        maxTransferBytes: Int = 0,
        requireSecurity: Boolean = true,
        allowClear: Boolean = false,
        ioDids: Set<Int> = emptySet()
    ): UdsAccessPolicy {
        val identity = UdsEcuIdentity("ECM", "HW-1", "OS-1", "CAL-1", "A1B2", "1G1FA1RXXR0123456")
        return UdsAccessPolicy.verified(
            vehicleVin = "1G1FA1RXXR0123456",
            identity = identity,
            expectedVin = identity.vin!!,
            expectedCalId = "CAL-1",
            expectedCvn = "A1B2",
            expectedControllerFamily = "ECM",
            expectedHardwarePartNumber = "HW-1",
            expectedOperatingSystemId = "OS-1",
            readDids = setOf(0xF190, 0x1234),
            writeDids = writeDids,
            allowedSessions = sessions,
            routineControlPermissions = emptyMap(),
            ioControlPermissions = ioDids.associateWith { setOf(0x03) },
            allowedSecurityLevels = setOf(0x01),
            allowedDtcGroups = if (allowClear) setOf(0xFFFFFF) else emptySet(),
            readableMemoryRegions = memoryRegions,
            writableMemoryRegions = emptyList(),
            maxTransferBytes = maxTransferBytes,
            requireSecurityAccess = requireSecurity,
            evidenceReference = "Synthetic unit-test policy"
        )
    }

    @Test fun mileageContextAdmitsOnlyDocumentedReadShapes()=runBlocking {
        fun b(vararg x:Int)=x.map(Int::toByte).toByteArray()
        for(q in listOf(b(0x1A,0x90),b(0x12,1),b(0x12,2,0,3,0,0),
            b(0x19,2,0xFF),b(0x19,3),b(0x19,4,3,0,0,1),b(0x19,6,3,0,0,1)))
            assertTrue(isMileageContextRead(q))
        for(q in listOf(b(0x12,1,1),b(0x12,2,1),b(0x1A,0x91),b(0x14,0xFF,0xFF,0xFF),
            b(0x27,1),b(0x2E,0x12,0x34,1),b(0x31,1,0,0),b(0x19,4),
            b(0x19,2),b(0x19,2,0),b(0x19,2,0xFF,0)))
            assertFalse(isMileageContextRead(q))
        val wire=FakeTransport(listOf(response(0x52,1,0)))
        val client=UdsClient(wire,0x7E0,0x7E8)
        assertTrue(runCatching { client.observeMileageContext(b(0x12,1,1),1000) }.isFailure)
        assertTrue(wire.sent.isEmpty())
        assertArrayEquals(b(0x52,1,0),client.observeMileageContext(b(0x12,1),1000))
        assertEquals(1,wire.sent.size)
    }

    @Test fun explorerRequiresExplicitReadAllowlistAndReturnsNegativeBytes()=runBlocking {
        val wire=FakeTransport(listOf(response(0x7F,0x22,0x31)))
        val client=UdsClient(wire,0x7E0,0x7E8,policy=UdsAccessPolicy.readOnly(setOf(0x1234)))
        assertTrue(runCatching { client.observeDataByIdentifier(0x1235,1000) }.isFailure)
        assertTrue(wire.sent.isEmpty())
        assertArrayEquals(byteArrayOf(0x7F,0x22,0x31),client.observeDataByIdentifier(0x1234,1000))
        assertEquals(1,wire.sent.size)
    }

    @Test fun mileageHistoryInventoryAndMalformedApplicationRepliesReachClassifier()=runBlocking {
        val wire=FakeTransport(listOf(response(0x59,2,0xFF),response(0x62,0x12),response(0x52)))
        val client=UdsClient(wire,0x7E0,0x7E8,policy=UdsAccessPolicy.readOnly(setOf(0x1234)))
        assertArrayEquals(byteArrayOf(0x59,2,0xFF.toByte()),
            client.observeMileageContext(byteArrayOf(0x19,2,0xFF.toByte()),1000))
        assertArrayEquals(byteArrayOf(0x62,0x12),client.observeDataByIdentifier(0x1234,1000))
        assertArrayEquals(byteArrayOf(0x52),client.observeMileageContext(byteArrayOf(0x12,1),1000))
        assertEquals(3,wire.sent.size)
    }

    @Test fun rawCanObservationRetainsPendingWithoutWaitingForOrSendingAnotherRequest() = runBlocking {
        val wire=FakeTransport(listOf(response(0x7F,0x22,0x78),response(0x62,0x12,0x34,1)))
        val client=UdsClient(wire,0x7E0,0x7E8,policy=UdsAccessPolicy.readOnly(setOf(0x1234)))
        assertArrayEquals(byteArrayOf(0x7F,0x22,0x78),client.observeDataByIdentifier(0x1234,1000))
        assertEquals(1,wire.sent.size)
        // The second PDU was not consumed by an implicit pending continuation.
        assertArrayEquals(byteArrayOf(4,0x62,0x12,0x34,1),wire.receive(1000)?.data)
    }

    @Test fun rawCanObservationUsesOneDeadlineAcrossConsecutiveFrames() = runBlocking {
        var now=0L
        val timeouts=mutableListOf<Long>()
        val frames=ArrayDeque(listOf(
            CanFrame(0x7E8,byteArrayOf(0x10,0x0A,0x62,0x12,0x34,1,2,3)),
            CanFrame(0x7E8,byteArrayOf(0x21,4,5,6,7))
        ))
        val transport=object:RawCanFrameTransport {
            override suspend fun send(frame:CanFrame) {}
            override suspend fun receive(timeoutMs:Long):CanFrame? {
                timeouts+=timeoutMs
                now+=if(timeouts.size==1)600_000_000L else 500_000_000L
                return frames.pollFirst()
            }
        }
        val channel=IsoTpChannel(transport,0x7E0,0x7E8,clock={now})
        val failure=runCatching { channel.observeRead(byteArrayOf(0x22,0x12,0x34),1000) }.exceptionOrNull()
        assertTrue(failure is com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException)
        val evidence=(failure as com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException).evidence
        assertEquals(listOf(1000L,400L),timeouts)
        assertEquals("CAN_ISOTP",evidence.transport)
        assertEquals("7E8 10 0A 62 12 34 01 02 03\n7E8 21 04 05 06 07",evidence.text)
    }

    @Test fun rawCanObservationRetainsOnlySelectedResponderWhenFramingFails() = runBlocking {
        val wire=FakeTransport(listOf(
            CanFrame(0x7E9,byteArrayOf(0x04,0x62,0x12,0x34,0x55)),
            CanFrame(0x7E8,byteArrayOf(0x04,0x62,0x12))
        ))
        val client=UdsClient(wire,0x7E0,0x7E8,policy=UdsAccessPolicy.readOnly(setOf(0x1234)))
        val failure=runCatching { client.observeDataByIdentifier(0x1234,1000) }.exceptionOrNull()
        assertTrue(failure is com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException)
        assertEquals("7E8 04 62 12",
            (failure as com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException).evidence.text)
        assertEquals(1,wire.sent.size)
    }

    @Test fun callerCannotExpandVerifiedWritePermissionsOrSessionsAfterAdmission() = runBlocking {
        val writes = mutableSetOf(0x1234)
        val sessions = mutableSetOf(0x01, 0x02)
        val policy = verifiedPolicy(writeDids = writes, sessions = sessions)
        writes.add(0x5678)
        sessions.add(0x03)
        assertEquals(setOf(0x1234), policy.writeDids)
        assertEquals(setOf(0x01, 0x02), policy.allowedSessions)
        assertTrue(runCatching {
            (policy.writeDids as MutableSet<Int>).add(0x5678)
        }.isFailure)
        val transport = FakeTransport(emptyList())
        val client = UdsClient(transport, 0x7E0, 0x7E8, policy = policy)
        assertTrue(runCatching {
            client.writeDataByIdentifier(0x5678, byteArrayOf(0x01))
        }.isFailure)
        assertTrue(runCatching { client.diagnosticSessionControl(0x03) }.isFailure)
        assertTrue(transport.sent.isEmpty())
    }

    @Test fun readOnlyDidAllowlistIsAnImmutableSnapshot() = runBlocking {
        val source = mutableSetOf(0xF190)
        val policy = UdsAccessPolicy.readOnly(source)
        source.add(0x1234)
        assertEquals(setOf(0xF190), policy.readDids)
        assertTrue(runCatching { (policy.readDids as MutableSet<Int>).add(0x1234) }.isFailure)
        val transport = FakeTransport(emptyList())
        val client = UdsClient(transport, 0x7E0, 0x7E8, policy = policy)
        assertTrue(runCatching { client.readDataByIdentifier(0x1234) }.isFailure)
        assertTrue(transport.sent.isEmpty())
    }

    @Test fun nestedRoutineAndIoPermissionsRemainFrozenAfterCallerMutation() {
        val allowedRoutineTypes = mutableSetOf(0x01)
        val allowedIoTypes = mutableSetOf(0x03)
        val routines = mutableMapOf<Int, Set<Int>>(0x9000 to allowedRoutineTypes)
        val ioControls = mutableMapOf<Int, Set<Int>>(0xF100 to allowedIoTypes)
        val identity = UdsEcuIdentity("ECM", "HW-1", "OS-1", "CAL-1",
            "A1B2", "1G1FA1RXXR0123456")
        val policy = UdsAccessPolicy.verified(
            vehicleVin = identity.vin!!, identity = identity,
            expectedVin = identity.vin!!, expectedCalId = "CAL-1",
            expectedCvn = "A1B2", expectedControllerFamily = "ECM",
            expectedHardwarePartNumber = "HW-1", expectedOperatingSystemId = "OS-1",
            readDids = emptySet(), writeDids = emptySet(),
            allowedSessions = setOf(0x01, 0x02),
            routineControlPermissions = routines, ioControlPermissions = ioControls,
            allowedSecurityLevels = setOf(0x01),
            readableMemoryRegions = emptyList(), writableMemoryRegions = emptyList(),
            maxTransferBytes = 0, requireSecurityAccess = true,
            evidenceReference = "Synthetic identity-bound policy test"
        )
        allowedRoutineTypes.add(0x02)
        allowedIoTypes.add(0x04)
        routines[0x9001] = setOf(0x01)
        ioControls[0xF101] = setOf(0x03)
        assertEquals(mapOf(0x9000 to setOf(0x01)), policy.routineControlPermissions)
        assertEquals(mapOf(0xF100 to setOf(0x03)), policy.ioControlPermissions)
        assertTrue(runCatching {
            (policy.ioControlPermissions[0xF100] as MutableSet<Int>).add(0x04)
        }.isFailure)
        assertTrue(runCatching {
            (policy.routineControlPermissions as MutableMap<Int, Set<Int>>)[0x9002] =
                setOf(0x01)
        }.isFailure)
    }

    @Test fun placeholderIdentityCannotCreateVerifiedProgrammingGrants() {
        val vin = "1G1FA1RXXR0123456"
        fun grant(cvn: String, hardware: String, os: String): UdsAccessPolicy {
            val identity = UdsEcuIdentity("ECM", hardware, os, "CAL-1", cvn, vin)
            return UdsAccessPolicy.verified(
                vehicleVin = vin, identity = identity, expectedVin = vin,
                expectedCalId = "CAL-1", expectedCvn = cvn,
                expectedControllerFamily = "ECM", expectedHardwarePartNumber = hardware,
                expectedOperatingSystemId = os,
                readDids = emptySet(), writeDids = setOf(0x1234),
                allowedSessions = setOf(0x01, 0x02),
                routineControlPermissions = emptyMap(),
                allowedSecurityLevels = setOf(0x01),
                readableMemoryRegions = emptyList(), writableMemoryRegions = emptyList(),
                maxTransferBytes = 0, requireSecurityAccess = true,
                evidenceReference = "Synthetic ECU identity fail-closed regression"
            )
        }
        for (placeholder in listOf(
                "UNKNOWN", "FFFFFFFF", "00000000", "PENDING", "N/A", "NO DATA",
                "TEST", "SIMULATED"
            )) {
            assertTrue("Rejected CVN: $placeholder", runCatching {
                grant(placeholder, "HW-1", "OS-1")
            }.isFailure)
        }
        assertTrue(runCatching { grant("A1B2", "00000000", "OS-1") }.isFailure)
        assertTrue(runCatching { grant("A1B2", "HW-1", "PENDING") }.isFailure)
        assertTrue(runCatching { grant("A1B2", "HW-É", "OS-1") }.isFailure)
        assertTrue(runCatching { grant("A1B2", "HW\n1", "OS-1") }.isFailure)
        assertTrue(runCatching { grant("A1B2", "HW-1", "OS-1") }.isSuccess)
    }

    @Test fun stateChangingGrantsRequireSeedKeyOnlyWhenEcuProtocolSpecifiesIt() {
        assertTrue(runCatching {
            verifiedPolicy(writeDids = setOf(0x1234), requireSecurity = false)
        }.isSuccess)
        val vin = "1G1FA1RXXR0123456"
        val id = UdsEcuIdentity("ECM", "HW-1", "OS-1", "CAL-1", "A1B2", vin)
        assertTrue(runCatching {
            UdsAccessPolicy.verified(
                vehicleVin = vin, identity = id, expectedVin = vin,
                expectedCalId = "CAL-1", expectedCvn = "A1B2",
                expectedControllerFamily = "ECM",
                expectedHardwarePartNumber = "HW-1", expectedOperatingSystemId = "OS-1",
                readDids = emptySet(), writeDids = setOf(0x1234),
                allowedSessions = setOf(0x01, 0x02), routineControlPermissions = emptyMap(),
                allowedSecurityLevels = emptySet(),
                readableMemoryRegions = emptyList(), writableMemoryRegions = emptyList(),
                maxTransferBytes = 0, requireSecurityAccess = true,
                evidenceReference = "Synthetic negative programming security test"
            )
        }.isFailure)
        // Read-only memory inspection may remain usable without unlocking
        // security since it grants no state-changing capability.
        assertTrue(runCatching {
            verifiedPolicy(memoryRegions = listOf(UdsMemoryRegion(0x1000, 0x100)),
                maxTransferBytes = 0x100, requireSecurity = false)
        }.isSuccess)
    }

    @Test fun emptyNonProtocolEvidenceLabelIsNotAProgrammingLock() {
        val vin = "1G1FA1RXXR0123456"
        val id = UdsEcuIdentity("ECM", "HW-1", "OS-1", "CAL-1", "A1B2", vin)
        val policy = UdsAccessPolicy.verified(
            vehicleVin = vin, identity = id, expectedVin = vin,
            expectedCalId = "CAL-1", expectedCvn = "A1B2",
            expectedControllerFamily = "ECM",
            expectedHardwarePartNumber = "HW-1", expectedOperatingSystemId = "OS-1",
            readDids = emptySet(), writeDids = setOf(0x1234),
            allowedSessions = setOf(0x01), routineControlPermissions = emptyMap(),
            allowedSecurityLevels = emptySet(),
            readableMemoryRegions = emptyList(), writableMemoryRegions = emptyList(),
            maxTransferBytes = 0, requireSecurityAccess = false,
            evidenceReference = ""
        )
        assertEquals(setOf(0x1234), policy.writeDids)
        assertFalse(policy.requireSecurityAccess)
    }

    @Test fun ecuWithoutSeedKeyOrExtendedSessionCanAcknowledgeAuthorizedDidWrite() = runBlocking {
        val transport = FakeTransport(listOf(response(0x6E, 0x12, 0x34)))
        val client = UdsClient(
            transport, 0x7E0, 0x7E8,
            policy = verifiedPolicy(writeDids = setOf(0x1234),
                sessions = setOf(0x01), requireSecurity = false)
        )
        client.writeDataByIdentifier(0x1234, byteArrayOf(0x55))
        assertFalse(client.isSecurityUnlocked())
        assertEquals(1, transport.sent.size)
        assertArrayEquals(byteArrayOf(0x04, 0x2E, 0x12, 0x34, 0x55),
            transport.sent[0].data.copyOf(5))
    }

    @Test fun sessionControlAndTesterPresentValidatePositiveResponses() = runBlocking {
        val transport = FakeTransport(listOf(
            response(0x50, 0x02, 0x00, 0x32, 0x01, 0xF4),
            response(0x7E, 0x00)
        ))
        val client = UdsClient(transport, 0x7E0, 0x7E8, policy = verifiedPolicy())

        val timing = client.diagnosticSessionControl(0x02)
        client.testerPresent()

        assertArrayEquals(byteArrayOf(0x00, 0x32, 0x01, 0xF4.toByte()), timing)
        assertEquals(0x02, client.activeDiagnosticSession())
        assertEquals(0x10, transport.sent[0].data[1].toInt() and 0xFF)
        assertEquals(0x3E, transport.sent[1].data[1].toInt() and 0xFF)
    }

    @Test fun invalidSessionAcknowledgementCannotEnterProgrammingState() = runBlocking {
        for (ack in listOf(
                response(0x50),
                response(0x50, 0x02, 0x00),
                response(0x50, 0x02, 0x00, 0x32),
                response(0x50, 0x02, 0x00, 0x32, 0x01, 0xF4, 0x00),
                response(0x50, 0x82)
            )) {
            val transport = FakeTransport(listOf(ack))
            val client = UdsClient(transport, 0x7E0, 0x7E8,
                policy = verifiedPolicy(writeDids = setOf(0x1234)))
            assertTrue(runCatching { client.diagnosticSessionControl(0x02) }.isFailure)
            assertEquals(0x01, client.activeDiagnosticSession())
            assertFalse(client.isSecurityUnlocked())
            assertTrue(runCatching {
                client.writeDataByIdentifier(0x1234, byteArrayOf(0x01))
            }.isFailure)
            assertEquals(1, transport.sent.size)
        }
    }

    @Test fun invalidUdsClientDeadlineIsRejectedBeforeAnyAdapterAccess() {
        for (timeout in listOf(-1L, 0L, 30_001L, Long.MAX_VALUE)) {
            val transport = FakeTransport(emptyList())
            assertTrue(runCatching {
                UdsClient(transport, 0x7E0, 0x7E8, timeoutMs = timeout)
            }.isFailure)
            assertTrue(transport.sent.isEmpty())
        }
    }

    @Test fun suppressPositiveResponseTesterPresentDoesNotWaitForAResponse() = runBlocking {
        val transport = FakeTransport(emptyList())
        val client = UdsClient(transport, 0x7E0, 0x7E8)

        client.testerPresent(suppressPositiveResponse = true)

        assertArrayEquals(byteArrayOf(0x02.toByte(), 0x3E.toByte(), 0x80.toByte()), transport.sent.single().data.copyOf(3))
    }

    @Test fun waitsForResponsePendingBeforeReturningFinalPositiveResponse() = runBlocking {
        val transport = FakeTransport(listOf(
            response(0x7F, 0x22, 0x78),
            response(0x62, 0x12, 0x34, 0x55)
        ))
        val client = UdsClient(transport, 0x7E0, 0x7E8)

        assertArrayEquals(byteArrayOf(0x55), client.readDataByIdentifier(0x1234))
        assertEquals(1, transport.sent.size)
    }

    @Test fun refusesWriteWithDefaultReadOnlyPolicyBeforeSendingAnything() = runBlocking {
        val transport = FakeTransport(emptyList())
        val client = UdsClient(transport, 0x7E0, 0x7E8)

        val error = runCatching { client.writeDataByIdentifier(0x1234, byteArrayOf(0x01)) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(transport.sent.isEmpty())
    }

    @Test fun writeDidRequiresSessionSecurityAndAllowlistedDid() = runBlocking {
        val transport = FakeTransport(listOf(
            response(0x50, 0x02),
            response(0x67, 0x01, 0x12, 0x34),
            response(0x67, 0x02),
            response(0x6E, 0x12, 0x34)
        ))
        val client = UdsClient(transport, 0x7E0, 0x7E8, policy = verifiedPolicy(writeDids = setOf(0x1234)))

        assertTrue(runCatching { client.writeDataByIdentifier(0x1234, byteArrayOf(0x01)) }.isFailure)
        client.diagnosticSessionControl(0x02)
        assertArrayEquals(byteArrayOf(0x12, 0x34), client.requestSecuritySeed(0x01))
        client.submitSecurityKey(0x02, byteArrayOf(0xCA.toByte(), 0xFE.toByte()))
        client.writeDataByIdentifier(0x1234, byteArrayOf(0x55))

        assertTrue(client.isSecurityUnlocked())
        assertEquals(4, transport.sent.size)
        assertArrayEquals(byteArrayOf(0x04, 0x2E, 0x12, 0x34, 0x55), transport.sent.last().data.copyOf(5))
    }

    @Test fun refusesDtcClearUnlessExplicitlyAllowed() = runBlocking {
        val transport = FakeTransport(emptyList())
        val client = UdsClient(transport, 0x7E0, 0x7E8)

        assertTrue(runCatching { client.clearDiagnosticInformation() }.isFailure)
        assertTrue(transport.sent.isEmpty())
    }

    @Test fun parsesDtcRecordsUsingAvailabilityMaskAndFourByteRecords() = runBlocking {
        val transport = FakeTransport(listOf(
            CanFrame(0x7E8, byteArrayOf(0x07, 0x59, 0x02, 0x0F, 0x12, 0x34, 0x56, 0x09))
        ))
        val client = UdsClient(transport, 0x7E0, 0x7E8)
        val dtcs = client.readDtcByStatusMask()
        assertEquals(1, dtcs.size)
        assertEquals(0x123456, dtcs.single().dtc)
        assertEquals(0x09, dtcs.single().status)
        assertArrayEquals(byteArrayOf(0x0F, 0x12, 0x34, 0x56, 0x09), dtcs.single().raw)
    }

    @Test fun preservesRawDtcWhenNoFormatWasObserved() = runBlocking {
        val transport = FakeTransport(listOf(
            CanFrame(0x7E8, byteArrayOf(0x07, 0x59, 0x02, 0xFF.toByte(), 0x01, 0x01, 0x01, 0x08))
        ))
        val report = UdsClient(transport, 0x7E0, 0x7E8).readDtcReport()
        assertEquals(0xFF, report.statusAvailabilityMask)
        assertNull(report.formatIdentifier)
        assertNull(report.format)
        assertEquals("0x010101", report.records.single().code)
        assertTrue(report.records.single().status.confirmed)
    }

    @Test fun memoryAccessMustStayInsideVerifiedRegion() = runBlocking {
        val transport = FakeTransport(emptyList())
        val policy = verifiedPolicy(memoryRegions = listOf(UdsMemoryRegion(0x1000, 0x100)), maxTransferBytes = 0x100, requireSecurity = false)
        val client = UdsClient(transport, 0x7E0, 0x7E8, policy = policy)

        assertTrue(runCatching { client.readMemoryByAddressAndLength(0x0FFF, 4) }.isFailure)
        assertTrue(runCatching { client.readMemoryByAddressAndLength(0x10F0, 0x20) }.isFailure)
        assertTrue(runCatching { client.writeMemoryByAddressAndLength(0x1000, byteArrayOf(0x01)) }.isFailure)
        assertTrue(transport.sent.isEmpty())
    }

    @Test fun inputOutputControlRequiresAnExplicitDidAllowlist() = runBlocking {
        val transport = FakeTransport(emptyList())
        val client = UdsClient(transport, 0x7E0, 0x7E8)

        assertTrue(runCatching { client.inputOutputControlByIdentifier(0xF100, 0x03) }.isFailure)
        assertTrue(transport.sent.isEmpty())
    }

    @Test fun rejectsInvalidMemoryRegionAndUnverifiedGrant() {
        assertTrue(runCatching { UdsMemoryRegion(-1, 4) }.isFailure)
        val identity = UdsEcuIdentity("ECM", "HW-1", "OS-1", "CAL-1", "A1B2", "1G1FA1RXXR0123456")
        assertTrue(runCatching {
            UdsAccessPolicy.verified(
                vehicleVin = "1G1FA1RXXR0123456",
                identity = identity,
                expectedVin = "1G1FA1RXXR0123456",
                expectedCalId = "CAL-1",
                expectedCvn = "FFFF",
                expectedControllerFamily = "ECM",
                expectedHardwarePartNumber = "HW-1",
                expectedOperatingSystemId = "OS-1",
                readDids = emptySet(),
                writeDids = setOf(0x1234),
                allowedSessions = setOf(1),
                routineControlPermissions = emptyMap(),
                readableMemoryRegions = emptyList(),
                writableMemoryRegions = emptyList(),
                maxTransferBytes = 0,
                requireSecurityAccess = true,
                evidenceReference = "synthetic"
            )
        }.isFailure)
    }
}
