package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class J2534StandardObdTest {
    private fun bytes(vararg v: Int) = v.map { it.toByte() }.toByteArray()
    @Test fun odometerVinRequiresTwoMatchingPhysicalMode09Records() {
        val vin = "WF0TK3SS7PMA00001"
        val reply = bytes(0x49, 2, 1) + vin.toByteArray(Charsets.US_ASCII)
        assertEquals(vin, J2534StandardObd.vinData(reply))
        assertNull(J2534StandardObd.vinData(reply.copyOf(19)))
        assertNull(J2534StandardObd.vinData(reply + byteArrayOf(0)))
        assertNull(J2534StandardObd.vinData(bytes(0x7F, 9, 0x12)))
        assertNull(J2534StandardObd.vinData(bytes(0x49, 4, 1) + vin.toByteArray()))
        assertEquals(vin, J2534StandardObd.stableOdometerVin(vin, vin))
        assertNull(J2534StandardObd.stableOdometerVin(vin, null))
        assertNull(J2534StandardObd.stableOdometerVin(null, vin))
        assertThrows(IllegalStateException::class.java) {
            J2534StandardObd.stableOdometerVin(vin, vin.dropLast(1) + "2")
        }
    }

    @Test fun odometerEvidenceKeepsTerminalRefusalSeparateFromMalformedOrPendingReply() {
        for (pid in listOf(0xA6, 0xD3)) {
            J2534StandardObd.validateOdometerPidEvidence(pid, bytes(0x41, pid, 1, 2, 3, 4))
            for (nrc in listOf(0x11, 0x12, 0x22, 0x31)) {
                val refused = bytes(0x7F, 1, nrc)
                J2534StandardObd.validateOdometerPidEvidence(pid, refused)
                assertThrows(IllegalArgumentException::class.java) {
                    J2534StandardObd.pidData(pid, refused)
                }
            }
            for (bad in listOf(bytes(0x7F, 1, 0x78), bytes(0x7F, 1, 0),
                bytes(0x7F, 9, 0x12), bytes(0x7F, 1, 0x22, 0),
                bytes(0x41, pid, 1, 2, 3), bytes(0x41, 0x0C, 1, 2))) {
                assertThrows(IllegalArgumentException::class.java) {
                    J2534StandardObd.validateOdometerPidEvidence(pid, bad)
                }
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.validateOdometerPidEvidence(0x31, bytes(0x41, 0x31, 0, 1))
        }
    }

    @Test fun identityMustBelongToNegotiatedPhysicalResponder() {
        val vin = "1G1FA1RXXR0123456"
        fun identity(response: String = "7E8", expected: String = "7E8",
            id: String? = vin, cvn: String = "1234ABCD") =
            J2534StandardObd.validateIdentity(id,listOf("12664221"),listOf(cvn),
                listOf("ECM E39"),response,expected)
        assertEquals(vin,identity().vin)
        assertEquals(listOf("7E8"),identity().respondingEcuAddresses)
        assertEquals(listOf("18DAF110"),identity("18DAF110","18DAF110").respondingEcuAddresses)
        assertThrows(IllegalArgumentException::class.java) { identity("7E9") }
        for(address in listOf("000","7DF","7E0","800","18DB33F1","18DA10F1",
            "18DAF1F1","18DAF1FE","18DAF1FF","1FFFFFFF"))
            assertThrows(IllegalArgumentException::class.java) { identity(address,address) }
        for(address in listOf("7E8","7EF","18DAF110","18DAF1FD"))
            assertEquals(listOf(address),identity(address,address).respondingEcuAddresses)
        val oversized=List(256) { "CALID" }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.validateIdentity(vin,oversized,emptyList(),emptyList(),"7E8","7E8")
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.validateIdentity(vin,emptyList(),List(256){"1234ABCD"},emptyList(),"7E8","7E8")
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.validateIdentity(vin,emptyList(),emptyList(),listOf("ECM","TCM"),"7E8","7E8")
        }
        assertThrows(IllegalArgumentException::class.java) { identity("20000000","20000000") }
        assertThrows(IllegalArgumentException::class.java) { identity(id = "INVALID") }
        assertThrows(IllegalArgumentException::class.java) { identity(cvn = "1234") }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.validateIdentity(null,emptyList(),emptyList(),emptyList(),"7E8","7E8")
        }
    }

    @Test fun supportDiscoveryStopsOnScopeChangeWithoutIssuingNextPage() = kotlinx.coroutines.runBlocking {
        var current = true
        val requests = mutableListOf<Int>()
        try {
            J2534StandardObd.discoverSupportedPids({ check(current) }) { base ->
                requests += base
                current = false
                bytes(0x41, base, 0x80, 0, 0, 1)
            }
            fail("Stale response accepted")
        } catch (_: IllegalStateException) {
            assertEquals(listOf(0), requests)
        }
        requests.clear()
        current = true
        val supported = J2534StandardObd.discoverSupportedPids({ check(current) }) { base ->
            requests += base
            bytes(0x41, base, 0x80, 0, 0, if (base == 0) 1 else 0)
        }
        assertEquals(listOf(0, 0x20), requests)
        assertEquals(setOf(1, 0x21), supported)
    }

    @Test fun odometerInventoryKeepsAdvertisedA6WhenLaterContinuationIsRefused()=kotlinx.coroutines.runBlocking{
        val requests=mutableListOf<Int>()
        val report=J2534StandardObd.discoverOdometerSupport({}){base->
            requests+=base
            if(base==0xC0)bytes(0x7F,1,0x31)
            else bytes(0x41,base,if(base==0xA0)0x04 else 0,0,0,1)
        }
        assertEquals((0..0xC0 step 32).toList(),requests)
        assertEquals(setOf(0xA6),report.supported)
        assertEquals(0xC0,report.firstUnresolvedPid)
        assertFalse(report.inventoryComplete)
        val complete=J2534StandardObd.discoverOdometerSupport({}){base->bytes(0x41,base,0,0,0,0)}
        assertTrue(complete.inventoryComplete)
        assertTrue(complete.supported.isEmpty())
    }

    @Test fun odometerInventoryNeverSwallowsTransportLossOrChangedScope()=kotlinx.coroutines.runBlocking{
        try{
            J2534StandardObd.discoverOdometerSupport({}){throw java.io.IOException("lost")}
            fail("Transport error accepted")
        }catch(e:java.io.IOException){assertEquals("lost",e.message)}
        var current=true
        try{
            J2534StandardObd.discoverOdometerSupport({check(current)}){base->
                current=false;bytes(0x41,base,0,0,0,0)
            }
            fail("Stale response accepted")
        }catch(_:IllegalStateException){}
    }

    @Test fun canDtcCountIsNotPartOfFirstCode() {
        assertEquals(listOf(ObdDtc("P0300","confirmed"), ObdDtc("U0121","confirmed")),
            J2534StandardObd.dtcs(3,bytes(0x43,2,3,0,0xC1,0x21)))
        assertTrue(J2534StandardObd.dtcs(7,bytes(0x47,0)).isEmpty())
        assertEquals(listOf(ObdDtc("P0420","permanent")),
            J2534StandardObd.dtcs(10,bytes(0x4A,1,4,0x20)))
    }
    @Test fun neverConvertsInvalidOrNegativeResponseToAnEmptySuccessfulScan() {
        for (bad in listOf(bytes(0x43), bytes(0x43,2,3,0), bytes(0x43,0,0,0),
            bytes(0x43,1,0,0), bytes(0x47,0), bytes(0x7F,3,0x22))) {
            assertThrows(IllegalArgumentException::class.java) { J2534StandardObd.dtcs(3,bad) }
        }
    }
    @Test fun bitmapAndPidEchoAreExact() {
        assertEquals(setOf(1,12,31) to true,
            J2534StandardObd.supportPage(0,bytes(0x41,0,0x80,0x10,0,3)))
        assertArrayEquals(bytes(0x1A,0xF8),J2534StandardObd.pidData(0x0C,bytes(0x41,0x0C,0x1A,0xF8)))
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.supportPage(0,bytes(0x41,0,1,2,3,4,5))
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.pidData(0x0C,bytes(0x41,0x0D,0))
        }
    }
    @Test fun knownMeasurementWidthsAndFinalPageAreStrict() {
        val one = listOf(0x13, 0x1D, 0x2C, 0x2D, 0x2E, 0x2F, 0x30, 0x33, 0x5A, 0x5C, 0x61, 0x62)
        val two = listOf(0x21, 0x22, 0x23, 0x31, 0x32, 0x3C, 0x3D, 0x3E, 0x3F,
            0x4D, 0x4E, 0x53, 0x54, 0x59, 0x5D, 0x5E, 0x63)
        for ((width, pids) in listOf(1 to one, 2 to two, 4 to listOf(0xA6))) {
            for (pid in pids) {
                val valid = bytes(0x41, pid) + ByteArray(width)
                assertEquals(width, J2534StandardObd.pidData(pid, valid).size)
                assertThrows(IllegalArgumentException::class.java) {
                    J2534StandardObd.pidData(pid, valid.copyOf(valid.size - 1))
                }
                assertThrows(IllegalArgumentException::class.java) {
                    J2534StandardObd.pidData(pid, valid + byteArrayOf(0))
                }
            }
        }
        assertEquals(setOf(225) to false, J2534StandardObd.supportPage(0xE0, bytes(0x41, 0xE0, 0x80, 0, 0, 0)))
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.supportPage(0xE0, bytes(0x41, 0xE0, 0, 0, 0, 1))
        }
    }

    @Test fun physicalMode01RetainsBothTrimBytesAndUsesExtendedCatalogueWidths() {
        for(pid in (0x06..0x09)+(0x55..0x58)){
            assertArrayEquals(bytes(128),J2534StandardObd.pidData(pid,bytes(0x41,pid,128)))
            assertArrayEquals(bytes(128,130),J2534StandardObd.pidData(pid,bytes(0x41,pid,128,130)))
            assertThrows(IllegalArgumentException::class.java){
                J2534StandardObd.pidData(pid,bytes(0x41,pid,128,130,0))
            }
        }
        for((pid,width) in listOf(0x41 to 4,0x64 to 5,0x65 to 2,0x66 to 5,0x67 to 3,0x68 to 7,0xA6 to 4)){
            val reply=bytes(0x41,pid)+ByteArray(width)
            assertEquals(width,J2534StandardObd.pidData(pid,reply).size)
            assertThrows(IllegalArgumentException::class.java){
                J2534StandardObd.pidData(pid,reply.copyOf(reply.size-1))
            }
            assertThrows(IllegalArgumentException::class.java){
                J2534StandardObd.pidData(pid,reply+byteArrayOf(0))
            }
        }
        assertArrayEquals(bytes(1,2,3,4),J2534StandardObd.pidData(0xD3,bytes(0x41,0xD3,1,2,3,4)))
        assertThrows(IllegalArgumentException::class.java){
            J2534StandardObd.pidData(0xD3,bytes(0x41,0xD3,1,2,3))
        }
    }

    @Test fun onlyExplicitUnsupportedNrcMayBeIdentifiedAsSuch() {
        assertTrue(J2534StandardObd.isExplicitlyUnsupported(7,bytes(0x7F,7,0x11)))
        assertFalse(J2534StandardObd.isExplicitlyUnsupported(7,bytes(0x7F,7,0x22)))
        assertFalse(J2534StandardObd.isExplicitlyUnsupported(7,bytes(0x7F,3,0x11)))
    }
    @Test fun unavailableOptionalModesAreNotEmptyPositiveResponses() {
        assertNull(J2534StandardObd.optionalDtcs(7,bytes(0x7F,7,0x11)))
        assertEquals(emptyList<ObdDtc>(),J2534StandardObd.optionalDtcs(7,bytes(0x47,0)))
        assertNull(J2534StandardObd.optionalDtcs(10,bytes(0x7F,10,0x12)))
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.optionalDtcs(3,bytes(0x7F,3,0x11))
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.optionalDtcs(10,bytes(0x7F,10,0x22))
        }
        val snapshot = PhysicalObdDtcSnapshot(listOf(ObdDtc("P0300","confirmed")),null,emptyList())
        assertEquals(setOf(7),snapshot.unavailableModes)
        assertEquals(listOf(ObdDtc("P0300","confirmed")),snapshot.records)
    }
    @Test fun inventoryRetainsOtherModesWhenMode03IsRefused() {
        assertNull(J2534StandardObd.evidenceDtcs(3, bytes(0x7F, 3, 0x11)))
        val pending = J2534StandardObd.evidenceDtcs(7, bytes(0x47, 1, 0x01, 0x00))
        val snapshot = PhysicalObdDtcSnapshot(null, pending, emptyList())
        assertEquals(setOf(3), snapshot.unavailableModes)
        assertEquals(mapOf(3 to null, 7 to 1, 10 to 0), snapshot.modeCounts)
        assertEquals(listOf(ObdDtc("P0100", "pending")), snapshot.records)
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.evidenceDtcs(3, bytes(0x43, 1, 0x01))
        }
    }

    @Test fun fuelAndEthanolTelemetryRejectsShortOrPaddedPayloads() {
        assertArrayEquals(bytes(0),J2534StandardObd.pidData(0x52,bytes(0x41,0x52,0)))
        assertArrayEquals(bytes(255),J2534StandardObd.pidData(0x52,bytes(0x41,0x52,255)))
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.pidData(0x52,bytes(0x41,0x52,128,0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.pidData(0x0C,bytes(0x41,0x0C,0x1A))
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.pidData(0x44,bytes(0x41,0x44,0x80,0,0))
        }
        assertArrayEquals(bytes(0x80,0,0,0),
            J2534StandardObd.pidData(0x34,bytes(0x41,0x34,0x80,0,0,0)))
    }

    @Test fun secondaryPhysicalPairsAreAcceptedWithoutAuthorizingPrimaryOnlyOperations() {
        for (protocol in listOf(33,35)) for (id in 0x7E0..0x7E7) {
            assertTrue(J2534StandardObd.supportsChannel(id,id+8,protocol))
            assertEquals(id == 0x7E0, J2534StandardObd.supportsPrimaryChannel(id,id+8,protocol))
            assertFalse(J2534StandardObd.supportsChannel(id,id+9,protocol))
        }
        for (protocol in listOf(34,36)) {
            assertTrue(J2534StandardObd.supportsChannel(0x18DA11F1,0x18DAF111,protocol))
            assertFalse(J2534StandardObd.supportsPrimaryChannel(0x18DA11F1,0x18DAF111,protocol))
            assertFalse(J2534StandardObd.supportsChannel(0x18DA11F1,0x18DAF110,protocol))
            assertFalse(J2534StandardObd.supportsChannel(0x18DB33F1,0x18DAF110,protocol))
            assertFalse(J2534StandardObd.supportsChannel(0x18DAF1F1,0x18DAF1F1,protocol))
        }
    }

    @Test fun extendedPidAndBitmapLengthsRemainExact() {
        assertArrayEquals(bytes(0x80), J2534StandardObd.pidData(0x5B, bytes(0x41,0x5B,0x80)))
        assertTrue(runCatching { J2534StandardObd.pidData(0x5B, bytes(0x41,0x5B,0x80,0)) }.isFailure)
        assertTrue(runCatching { J2534StandardObd.pidData(0xE0, bytes(0x41,0xE0,0)) }.isFailure)
    }

    @Test fun noFunctionalOrSwCanChannel() {
        assertTrue(J2534StandardObd.supportsChannel(0x7E0,0x7E8,33))
        assertTrue(J2534StandardObd.supportsChannel(0x18DA10F1,0x18DAF110,34))
        assertFalse(J2534StandardObd.supportsChannel(0x7DF,0x7E8,33))
        assertFalse(J2534StandardObd.supportsChannel(0x7E0,0x7E8,63))
    }
    @Test fun j2534EthanolSupportBitIsDiscoveredOnPid40Page() {
        val (pids, continuation) = J2534StandardObd.supportPage(
            0x40, bytes(0x41, 0x40, 0x00, 0x00, 0x40, 0x00)
        )
        assertEquals(setOf(0x52), pids)
        assertFalse(continuation)
        assertArrayEquals(bytes(0x80), J2534StandardObd.pidData(
            0x52, bytes(0x41, 0x52, 0x80)))
        assertThrows(IllegalArgumentException::class.java) {
            J2534StandardObd.pidData(0x52, bytes(0x41, 0x53, 0x80))
        }
    }

    @Test fun j2534ConsoleValidatesImplementedMode01SemanticsWithoutLosingRawData() {
        val cases = listOf(
            Triple(0x65, bytes(0,0), bytes(0,16)),
            Triple(0xB1, bytes(0,0,0,0,0,0), bytes(64,0,0,0,0,0)),
            Triple(0xC3, bytes(3,0,255), bytes(4,0,255)),
            Triple(0x50, bytes(255,0,0,0), bytes(255,0,1,0)),
            Triple(0xE0, bytes(128,0,0,0), bytes(128,0,0,1)),
            Triple(0x41, bytes(0,0,0,0), bytes(1,0,0,0)),
            Triple(0x41, bytes(0,8,0,0), bytes(0,8,4,0)),
            Triple(0x01, bytes(255,0,0,0), bytes(255,128,0,0)),
            Triple(0x01, bytes(255,8,0,0), bytes(255,8,4,0))
        )
        for ((pid, valid, invalid) in cases) {
            val command = requireNotNull(SafeObdRequestPolicy.parse("01%02X".format(pid)))
            val positive = bytes(0x41,pid) + valid
            val malformed = bytes(0x41,pid) + invalid
            J2534BridgeTransport.validateReadOnlyConsoleReply(command, positive)
            assertTrue(SafeObdRequestPolicy.hasPositiveResponse(command,
                positive.joinToString("") { "%02X".format(it.toInt() and 0xFF) }))
            assertFalse(SafeObdRequestPolicy.hasPositiveResponse(command,
                malformed.joinToString("") { "%02X".format(it.toInt() and 0xFF) }))
            assertThrows(IllegalArgumentException::class.java) {
                J2534BridgeTransport.validateReadOnlyConsoleReply(command, malformed)
            }
            // Raw evidence remains available even when decoding is inadmissible.
            assertArrayEquals(invalid, J2534StandardObd.pidData(pid, malformed))
        }
    }

    @Test fun j2534ConsoleReadOnlyResponsesMustMatchRequestedServiceAndPid() {
        val ethanol = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        J2534BridgeTransport.validateReadOnlyConsoleReply(ethanol,
            bytes(0x41, 0x52, 0x80))
        for (invalid in listOf(
            bytes(0x7F, 0x01, 0x11),
            bytes(0x41, 0x53, 0x80),
            bytes(0x41, 0x52),
            bytes(0x41, 0x52, 0x80, 0x00)
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                J2534BridgeTransport.validateReadOnlyConsoleReply(ethanol, invalid)
            }
        }
        val vehicleInfo = requireNotNull(SafeObdRequestPolicy.parse("0902"))
        J2534BridgeTransport.validateReadOnlyConsoleReply(vehicleInfo,
            bytes(0x49, 0x02, 0x01) + "1G1FA1RXXR0123456".toByteArray(Charsets.US_ASCII))
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.validateReadOnlyConsoleReply(vehicleInfo,
                bytes(0x49, 0x02, 0x01, 0x31))
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.validateReadOnlyConsoleReply(vehicleInfo,
                bytes(0x49, 0x04, 0x01, 0x31))
        }
        val pending = requireNotNull(SafeObdRequestPolicy.parse("07"))
        J2534BridgeTransport.validateReadOnlyConsoleReply(pending, bytes(0x47, 0))
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.validateReadOnlyConsoleReply(pending,
                bytes(0x7F, 0x07, 0x22))
        }
    }

    @Test fun fabricatedReadOnlyCommandObjectCannotAuthorizeBridgeTraffic() {
        val fake = SafeObdRequest(0x34, 0x00, "0152")
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.validateReadOnlyConsoleReply(fake,
                bytes(0x41, 0x52, 0x80))
        }
    }

    @Test fun j2534ConsoleValidatesEveryReadOnlyDtcModeIndependently() {
        for ((command, positive, negative) in listOf(
            Triple("03", bytes(0x43, 0), bytes(0x43, 1, 3)),
            Triple("07", bytes(0x47, 0), bytes(0x7F, 7, 0x11)),
            Triple("0A", bytes(0x4A, 0), bytes(0x7F, 0x0A, 0x22))
        )) {
            val request = requireNotNull(SafeObdRequestPolicy.parse(command))
            J2534BridgeTransport.validateReadOnlyConsoleReply(request, positive)
            assertThrows(IllegalArgumentException::class.java) {
                J2534BridgeTransport.validateReadOnlyConsoleReply(request, negative)
            }
        }
    }

    @Test fun j2534ConsoleSupportBitmapCannotBeAcceptedWhenTruncated() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0100"))
        J2534BridgeTransport.validateReadOnlyConsoleReply(request,
            bytes(0x41, 0x00, 0, 0, 0, 0))
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.validateReadOnlyConsoleReply(request,
                bytes(0x41, 0x00, 0, 0, 0))
        }
    }

    @Test fun j2534NegativeReadIsPreservedAsFailedEcuRxOnlyWhenExact() {
        val ethanol = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        assertTrue(J2534BridgeTransport.isMatchingNegativeConsoleReply(
            ethanol, bytes(0x7F, 0x01, 0x11)))
        for (bad in listOf(
            bytes(0x7F, 0x09, 0x11),
            bytes(0x7F, 0x01),
            bytes(0x7F, 0x01, 0x11, 0),
            bytes(0x7F, 0x01, 0),
            bytes(0x7F, 0x01, 0x78),
            bytes(0x41, 0x52, 0x80)
        )) {
            assertFalse(J2534BridgeTransport.isMatchingNegativeConsoleReply(ethanol, bad))
        }
        val forged = SafeObdRequest(0x34, 0, "0152")
        assertFalse(J2534BridgeTransport.isMatchingNegativeConsoleReply(
            forged, bytes(0x7F, 0x34, 0x11)))
    }

    @Test fun j2534NegativeVehicleIdentificationIsReportedWithoutFakeVin() {
        val readVin = requireNotNull(SafeObdRequestPolicy.parse("0902"))
        assertTrue(J2534BridgeTransport.isMatchingNegativeConsoleReply(
            readVin, bytes(0x7F, 0x09, 0x12)))
        assertFalse(J2534BridgeTransport.isMatchingNegativeConsoleReply(
            readVin, bytes(0x7F, 0x01, 0x12)))
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.validateReadOnlyConsoleReply(
                readVin, bytes(0x7F, 0x09, 0x12))
        }
    }

    @Test fun physicalBridgeRejectsShortOrPaddedObdPidsAllowedByConsole() {
        val lengths = mapOf(
            0x00 to 4, 0x01 to 4, 0x0C to 2, 0x10 to 2,
            0x1F to 2, 0x42 to 2, 0x43 to 2, 0x44 to 2,
            0x45 to 1, 0x46 to 1, 0x4C to 1, 0x52 to 1,
            0x20 to 4, 0x40 to 4, 0x60 to 4
        )
        for ((pid, expectedSize) in lengths) {
            val valid = bytes(0x41, pid) + ByteArray(expectedSize)
            assertEquals(expectedSize, J2534StandardObd.pidData(pid, valid).size)
            for (wrong in listOf(expectedSize - 1, expectedSize + 1)) {
                assertThrows(IllegalArgumentException::class.java) {
                    J2534StandardObd.pidData(pid, bytes(0x41, pid) + ByteArray(wrong))
                }
            }
        }
    }

    @Test fun j2534ConsoleCanReadEcuNameViaStandardMode09Pid0A() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("090A"))
        J2534BridgeTransport.validateReadOnlyConsoleReply(request,
            bytes(0x49, 0x0A, 0x01) +
                "ECM -ENGINE".padEnd(20, ' ').toByteArray(Charsets.US_ASCII))
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.validateReadOnlyConsoleReply(request,
                bytes(0x49, 0x0A, 0x01, 0x45, 0x43, 0x4D))
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.validateReadOnlyConsoleReply(request,
                bytes(0x49, 0x04, 0x01, 0x45))
        }
        assertEquals("090A", request.elmCommand)
    }

    @Test fun j2534ConsoleCalibrationAndCvnRequireCompleteMode09Records() {
        val cal = requireNotNull(SafeObdRequestPolicy.parse("0904"))
        val cvn = requireNotNull(SafeObdRequestPolicy.parse("0906"))
        J2534BridgeTransport.validateReadOnlyConsoleReply(cal,
            bytes(0x49, 0x04, 0x01) +
                "12612345".padEnd(16, ' ').toByteArray(Charsets.US_ASCII))
        J2534BridgeTransport.validateReadOnlyConsoleReply(cvn,
            bytes(0x49, 0x06, 0x01, 0x12, 0x34, 0xAB, 0xCD))
        for ((request, data) in listOf(
            cal to bytes(0x49, 0x04, 0x01, 0x31),
            cvn to bytes(0x49, 0x06, 0x01, 0x12, 0x34),
            cvn to bytes(0x49, 0x06, 0x00),
            cvn to bytes(0x49, 0x06, 0x02, 0x12, 0x34, 0xAB, 0xCD)
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                J2534BridgeTransport.validateReadOnlyConsoleReply(request, data)
            }
        }
    }

    @Test fun consolePhysicalPayloadIsExactlyTheWhitelistedRequest() {
        val examples = mapOf(
            "010C" to bytes(0x01, 0x0C),
            "0152" to bytes(0x01, 0x52),
            "0902" to bytes(0x09, 0x02),
            "090A" to bytes(0x09, 0x0A),
            "03" to bytes(0x03),
            "07" to bytes(0x07),
            "0A" to bytes(0x0A)
        )
        for ((input, expected) in examples) {
            val parsed = requireNotNull(SafeObdRequestPolicy.parse(input))
            assertArrayEquals(expected, J2534BridgeTransport.readOnlyConsolePayload(parsed))
        }
        for (command in listOf("04", "2E F190", "27 01", "34 00", "36 00")) {
            assertNull(SafeObdRequestPolicy.parse(command))
        }
        assertThrows(IllegalArgumentException::class.java) {
            J2534BridgeTransport.readOnlyConsolePayload(
                SafeObdRequest(0x34, 0x00, "0152"))
        }
    }


    @Test fun fuelSurveyPreservesValidatedLowerPagesAfterARefusedContinuation() = kotlinx.coroutines.runBlocking {
        val vin = "2G1FA1XX0C0000001"
        for (refusedBase in listOf(0x20, 0x60)) {
            val requests = mutableListOf<Int>()
            val support = J2534StandardObd.discoverOdometerSupport({}) { base ->
                requests += base
                when (base) {
                    refusedBase -> bytes(0x7F, 1, 0x31)
                    0 -> bytes(0x41, base, 0x04, 0, 0, 1) // PID 06
                    0x40 -> bytes(0x41, base, 0, 0, 0x40, 1) // PID 52
                    else -> bytes(0x41, base, 0, 0, 0, 1)
                }
            }
            assertEquals((0..refusedBase step 32).toList(), requests)
            val replies = Lfx2012FuelReadOnly.PIDS.associateWith { pid ->
                if (pid in support.supported) "41%02X80".format(pid) else null
            }
            val survey = Lfx2012FuelReadOnly.Survey(
                Lfx2012FuelReadOnly.Source.J2534, support.supported, replies,
                firstUnresolvedPid = support.firstUnresolvedPid?.plus(1),
                verifiedVin = vin, verifiedResponder = "7E8",
                verifiedBytes = replies.filterValues { it != null }.mapValues { 128 }
            )
            val snapshot = Lfx2012FuelReadOnly.inspectVerified(survey, vin, 1L)
            assertEquals(Lfx2012FuelReadOnly.Availability.REPORTED, snapshot.reading(6).availability)
            assertEquals(Lfx2012FuelReadOnly.Availability.UNSUPPORTED, snapshot.reading(7).availability)
            if (refusedBase == 0x20) {
                assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE, snapshot.reading(0x52).availability)
                assertNull(snapshot.ethanolPercent)
            } else {
                assertEquals(Lfx2012FuelReadOnly.Availability.REPORTED, snapshot.reading(0x52).availability)
                assertEquals(128 * 100.0 / 255.0, snapshot.ethanolPercent!!, 1e-9)
            }
        }
    }

    @Test fun boundedFuelSupportNeverRequestsAnUnrelatedContinuation() = kotlinx.coroutines.runBlocking {
        for (continuation in listOf(false,true)) {
            val requests=mutableListOf<Int>()
            val support=J2534StandardObd.discoverPartialSupport(0x40,{}) { base ->
                requests += base
                when(base){
                    0 -> bytes(0x41,base,0x04,0,0,1)
                    0x20 -> bytes(0x41,base,0,0,0,1)
                    0x40 -> bytes(0x41,base,0,0,0xC0,if(continuation)1 else 0)
                    else -> error("Unnecessary page: $base")
                }
            }
            assertEquals(listOf(0,0x20,0x40),requests)
            assertEquals(setOf(6,0x51,0x52),support.supported)
            assertEquals(if(continuation)0x60 else null,support.firstUnresolvedPid)
        }
    }
}
