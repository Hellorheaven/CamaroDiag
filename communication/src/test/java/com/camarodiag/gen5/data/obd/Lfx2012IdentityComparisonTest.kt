package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class Lfx2012IdentityComparisonTest {
    private val vin = "2G1FA1E3XC0000001"
    private val cal = "12612345"
    private val cvn = "1234ABCD"
    private fun record(vararg entries: Pair<String, List<String>>) =
        ObdMode09IdentityEvidence(recordsByResponder = mapOf(*entries))
    private fun identity(responder: String = "7E8") = ObdEcuIdentification(
        vin, listOf(cal), listOf(cvn), listOf("ECM"), listOf(responder),
        mapOf(2 to record(responder to listOf(vin)),
            4 to record(responder to listOf(cal)),
            6 to record(responder to listOf(cvn)),
            10 to record(responder to listOf("ECM")))
    )
    private fun capture(identity: ObdEcuIdentification = identity(), time: Long = 1L,
        source: Lfx2012IdentityComparison.Source = Lfx2012IdentityComparison.Source.ELM,
        simulated: Boolean = false) =
        Lfx2012IdentityComparison.capture(identity, vin, source, simulated, time)

    @Test fun independentlyBracketedFingerprintRejectsMissingOrChangedVinAndResponder() {
        val candidate = requireNotNull(capture())
        assertEquals(candidate, Lfx2012IdentityComparison.confirmStableCapture(candidate,
            vin, "7E8", vin, "7E8"))
        assertNull(Lfx2012IdentityComparison.confirmStableCapture(candidate, null, null, vin, "7E8"))
        assertNull(Lfx2012IdentityComparison.confirmStableCapture(candidate, vin, "7E8", null, null))
        assertNull(Lfx2012IdentityComparison.confirmStableCapture(candidate, vin, "7E8", vin.dropLast(1) + "2", "7E8"))
        assertNull(Lfx2012IdentityComparison.confirmStableCapture(candidate, vin, "7E8", vin, "18DAF110"))
        assertNull(Lfx2012IdentityComparison.confirmStableCapture(candidate, vin, "18DAF110", vin, "18DAF110"))
        assertNull(Lfx2012IdentityComparison.confirmStableCapture(null, vin, "7E8", vin, "7E8"))
    }

    @Test fun operatingSystemComparisonRequiresSameVinResponderDidAndChronology() {
        fun os(id: Long = 12664221, time: Long = 1L, did: Int = 0xC1,
            responder: String = "7E8", target: String = vin,
            connection: Long = 4L, acquisition: Long = time,
            transport: Lfx2012IdentityComparison.OperatingSystemTransport =
                if (responder == "18DAF110") Lfx2012IdentityComparison.OperatingSystemTransport.J2534_BRIDGE
                else Lfx2012IdentityComparison.OperatingSystemTransport.BLUETOOTH_OBD,
            routeMetadata: GmlanIdentityRouteMetadata = if (
                transport == Lfx2012IdentityComparison.OperatingSystemTransport.J2534_BRIDGE ||
                responder == "18DAF110"
            ) {
                val extended = responder == "18DAF110"
                GmlanIdentityRouteMetadata("J2534_BRIDGE", "J2534_BRIDGE", null,
                    connection, if (extended) 34 else 33,
                    if (extended) 0x18DA10F1 else 0x7E0,
                    if (extended) 0x18DAF110 else 0x7E8, extended)
            } else {
                GmlanIdentityRouteMetadata("BLUETOOTH", "ELM_COMPATIBLE", "ELM-TEST",
                    connection, 33, 0x7E0, 0x7E8, false)
            }) =
            Lfx2012IdentityComparison.captureOperatingSystem(
                GmlanIdentityEvidence.validate(target, id, did, responder, responder, true, true, false),
                vin, time, connection, acquisition, transport, routeMetadata)
        val before = requireNotNull(os())
        assertEquals(Lfx2012IdentityComparison.Status.MATCHED_IDENTIFIERS,
            Lfx2012IdentityComparison.compareOperatingSystem(before, requireNotNull(os(time = 2L))))
        assertEquals(Lfx2012IdentityComparison.Status.DIFFERENT_IDENTIFIERS,
            Lfx2012IdentityComparison.compareOperatingSystem(before, requireNotNull(os(id = 12664222, time = 2L))))
        for (other in listOf(before, requireNotNull(os(time = 2L, did = 0xC9)),
            requireNotNull(os(time = 2L, responder = "18DAF110"))))
            assertEquals(Lfx2012IdentityComparison.Status.INCOMPARABLE,
                Lfx2012IdentityComparison.compareOperatingSystem(before, other))
        assertNull(os(time = 0L))
        assertNull(os(responder = "7E9"))
        assertNull(os(target = vin.dropLast(1) + "2"))
        assertNull(os(connection = -1L))
        assertNull(os(acquisition = 0L))
        assertNull(os(routeMetadata = GmlanIdentityRouteMetadata(
            "BLUETOOTH", "ELM_COMPATIBLE", "ELM-TEST", 4L, 33, 0x7E0, 0x7E9, false
        )))
        val bridge = requireNotNull(os(time = 3L, connection = 5L, acquisition = 3L,
            transport = Lfx2012IdentityComparison.OperatingSystemTransport.J2534_BRIDGE))
        assertEquals(4L, before.connectionGeneration)
        assertEquals(5L, bridge.connectionGeneration)
        assertEquals(1L, before.acquisitionGeneration)
        assertEquals(Lfx2012IdentityComparison.OperatingSystemTransport.BLUETOOTH_OBD, before.transport)
        assertEquals(Lfx2012IdentityComparison.OperatingSystemTransport.J2534_BRIDGE, bridge.transport)
        assertEquals(33, before.routeMetadata.protocolNumber)
        assertEquals(0x7E0, before.routeMetadata.requestCanId)
        assertEquals(0x7E8, before.routeMetadata.responseCanId)
        assertEquals(4L, before.routeMetadata.transportSessionEpoch)
        assertEquals("ELM-TEST", before.routeMetadata.adapterHardwareId)
        assertEquals(33, bridge.routeMetadata.protocolNumber)
        assertFalse(bridge.routeMetadata.extendedCanId)
        assertEquals(0x7E8, bridge.routeMetadata.responseCanId)
        assertEquals(Lfx2012IdentityComparison.Status.MATCHED_IDENTIFIERS,
            Lfx2012IdentityComparison.compareOperatingSystem(before, bridge))
        assertFalse(before.identity.flashQualified)
    }

    @Test fun rejectsOtherVehicleEvenWithConsistentPhysicalIdentity() {
        val otherVin = "1HGFA1E3XC0000001"
        val original = identity().copy(vin = otherVin, mode09IdentityEvidence =
            identity().mode09IdentityEvidence + (2 to record("7E8" to listOf(otherVin))))
        for (source in Lfx2012IdentityComparison.Source.values()) {
            assertNull(Lfx2012IdentityComparison.capture(original, otherVin, source, false, 1L))
        }
    }

    @Test fun matchingPhysicalIdentifiersAreNotProofOfActivationOrFlash() {
        val first = requireNotNull(capture())
        val second = requireNotNull(capture(time = 2L))
        val report = Lfx2012IdentityComparison.compare(first, second)
        assertEquals(Lfx2012IdentityComparison.Status.MATCHED_IDENTIFIERS,report.status)
        assertEquals(false,report.calibrationIdsChanged)
        assertEquals(false,report.cvnsChanged)
        assertFalse(report.flexFuelActivationVerified)
        assertFalse(report.physicalProgrammingVerified)
    }

    @Test fun usesOnlyRecordsAttributedToVinResponderNotFlattenedFields() {
        val original = identity()
        val mixed = original.copy(
            calibrationIds = listOf("FOREIGN",cal),
            calibrationVerificationNumbers = listOf("FFFF1234",cvn),
            respondingEcuAddresses = listOf("7E9","7E8"),
            mode09IdentityEvidence = original.mode09IdentityEvidence +
                (4 to record("7E8" to listOf(cal), "7E9" to listOf("FOREIGN"))) +
                (6 to record("7E8" to listOf(cvn), "7E9" to listOf("FFFF1234")))
        )
        val observation = requireNotNull(capture(mixed))
        assertEquals(listOf(cal),observation.calibrationIds)
        assertEquals(listOf(cvn),observation.cvns)
        val foreign = mixed.copy(mode09IdentityEvidence = mixed.mode09IdentityEvidence +
            (4 to record("7E9" to listOf(cal))))
        assertNull(capture(foreign))
        assertNull(capture(original.copy(mode09IdentityEvidence = emptyMap())))
        assertNull(capture(original.copy(mode09IdentityEvidence = original.mode09IdentityEvidence +
            (6 to record("7E8" to listOf(cvn)).copy(unresolvedResponders = setOf("7E9"))))))
        assertNull(capture(original.copy(mode09IdentityEvidence = original.mode09IdentityEvidence +
            (6 to record("7E8" to listOf(cvn)).copy(headerlessValues = listOf("FFFF1234"))))))
    }

    @Test fun changedCvnOrCalibrationIdIsReportedButNeverClassifiedAsE85() {
        val first = requireNotNull(capture())
        for ((type, value) in listOf(4 to "12612346", 6 to "1234ABCE")) {
            val original = identity()
            val changed = original.copy(mode09IdentityEvidence = original.mode09IdentityEvidence +
                (type to record("7E8" to listOf(value))))
            val report = Lfx2012IdentityComparison.compare(first, requireNotNull(capture(changed,2)))
            assertEquals(Lfx2012IdentityComparison.Status.DIFFERENT_IDENTIFIERS,report.status)
            assertEquals(type == 4, report.calibrationIdsChanged)
            assertEquals(type == 6, report.cvnsChanged)
            assertFalse(report.flexFuelActivationVerified)
        }
    }

    @Test fun comparisonReportsMultisetChangesSeparatelyFromOrderAndNeverPairsSegments() {
        val first = requireNotNull(capture()).copy(
            calibrationIds = listOf("CAL_A", "CAL_B", "CAL_A"),
            cvns = listOf("1234ABCD", "1234ABCE", "1234ABCD"))
        val second = first.copy(capturedAtUtcMillis = 2L,
            calibrationIds = listOf("CAL_B", "CAL_A", "CAL_A"),
            cvns = listOf("1234ABCD", "1234ABCE", "1234ABCF"), ecuName = null)
        val result = Lfx2012IdentityComparison.compare(first, second)
        assertEquals(Lfx2012IdentityComparison.Status.DIFFERENT_IDENTIFIERS, result.status)
        val cal = requireNotNull(result.calibrationDelta)
        assertTrue(cal.orderOnly)
        assertFalse(result.inventoryOrderOnly)
        assertTrue(cal.added.isEmpty())
        assertTrue(cal.removed.isEmpty())
        val cvn = requireNotNull(result.cvnDelta)
        assertFalse(cvn.orderOnly)
        assertEquals(listOf("1234ABCF"), cvn.added)
        assertEquals(listOf("1234ABCD"), cvn.removed)
        assertNull(result.ecuNameChanged)
        assertFalse(result.flexFuelActivationVerified)
        val incompatible = Lfx2012IdentityComparison.compare(first, first)
        assertNull(incompatible.calibrationDelta)
        assertNull(incompatible.cvnDelta)
    }

    @Test fun detectsChangedCvnValuesDespiteUnchangedCalIdInventory() {
        val first = requireNotNull(capture()).copy(
            calibrationIds = listOf("CAL_A", "CAL_B", "CAL_A"),
            cvns = listOf("1234ABCD", "1234ABCE", "1234ABCD"))
        val second = first.copy(capturedAtUtcMillis = 2L,
            calibrationIds = first.calibrationIds.reversed(),
            cvns = listOf("1234ABCD", "1234ABCE", "1234ABCF"))
        assertTrue(Lfx2012IdentityComparison.compare(first, second).unchangedCalInventoryDifferentCvn)
        assertFalse(Lfx2012IdentityComparison.compare(first, second.copy(
            cvns = first.cvns.reversed())).unchangedCalInventoryDifferentCvn)
        assertFalse(Lfx2012IdentityComparison.compare(first, second.copy(
            calibrationIds = listOf("CAL_A", "CAL_C", "CAL_A"))).unchangedCalInventoryDifferentCvn)
        assertFalse(Lfx2012IdentityComparison.compare(first, first).unchangedCalInventoryDifferentCvn)
        assertFalse(Lfx2012IdentityComparison.compare(first, second).flexFuelActivationVerified)
    }

    @Test fun reorderedInventoriesDoNotEstablishChangedValuesOrFlash() {
        val first = requireNotNull(capture()).copy(calibrationIds=listOf("CAL_A","CAL_B"),
            cvns=listOf("1234ABCD","1234ABCE"))
        val second=first.copy(capturedAtUtcMillis=2L,calibrationIds=first.calibrationIds.reversed(),
            cvns=first.cvns.reversed())
        val r=Lfx2012IdentityComparison.compare(first,second)
        assertTrue(r.inventoryOrderOnly)
        assertFalse(r.flexFuelActivationVerified)
        assertFalse(r.physicalProgrammingVerified)
        assertFalse(Lfx2012IdentityComparison.compare(first,second.copy(ecuName="OTHER")).inventoryOrderOnly)
        assertFalse(Lfx2012IdentityComparison.compare(first,first).inventoryOrderOnly)
    }

    @Test fun rejectsSimulatedMismatchedIncompleteOrUnqualifiedIdentifiers() {
        val original = identity()
        assertNull(capture(simulated = true))
        assertNull(capture(time = 0))
        assertNull(capture(original.copy(vin = "2G1FA1E3XC0000002")))
        for ((type, values) in listOf(
            4 to listOf("MOCK"), 4 to listOf(cal,"N/A"),
            6 to listOf("FFFFFFFF"), 6 to listOf("00000000"), 6 to listOf("1234")
        )) assertNull(capture(original.copy(mode09IdentityEvidence = original.mode09IdentityEvidence +
            (type to record("7E8" to values)))))
    }

    @Test fun bridgeRequiresOnePrimaryChannelAndComparisonCannotBorrowOtherTransport() {
        val original = identity().copy(mode09IdentityEvidence = emptyMap())
        val source = Lfx2012IdentityComparison.Source.J2534
        val bridge = requireNotNull(capture(original,2,source))
        assertNull(capture(original.copy(respondingEcuAddresses = listOf("7E8","7E9")),2,source))
        assertNull(capture(original.copy(respondingEcuAddresses = listOf("7E9")),2,source))
        val first = requireNotNull(capture())
        for (other in listOf(bridge, requireNotNull(capture(identity("18DAF110"),2)), first)) {
            assertEquals(Lfx2012IdentityComparison.Status.INCOMPARABLE,
                Lfx2012IdentityComparison.compare(first,other).status)
        }
    }
}
