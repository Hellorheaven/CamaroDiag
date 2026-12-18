package com.camarodiag.gen5.control

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * Deterministic simulated GMW3110 AE/EE state transitions, not a physical
 * vehicle qualification and not a Camaro BCM CPID discovery.
 * Execute together with the grouped release test campaign.
 */
class GmlanDeviceControlTest {
    private val vin = "2G1FA1E3XC0000001"

    private fun qualified(
        id: VehicleControlId = VehicleControlId.HORN,
        packet: Int = 0x63
    ): GmlanDeviceControl.VerifiedAction =
        GmlanDeviceControl.VerifiedAction(
            id, vin, 2012, "SYNTHETIC_BCM", 12648907L,
            "synthetic-cts://test-only/never-ship",
            packet, byteArrayOf(0x01, 0x02), 1
        )

    private fun admission() = GmlanDeviceControl.Admission(
        selectedVin = vin,
        vehicleYear = 2012,
        controllerFamily = "SYNTHETIC_BCM",
        controllerOs = 12648907L,
        physicalVinConfirmed = true,
        selectedVehicleStationary = true,
        transmissionInParkOrNeutral = true,
        voltageMillivolts = 13200,
        vehicleStateFresh = true,
        authorizedOwner = true,
        explicitTwoStepConsent = true
    )

    private class SimulatedTransport : GmlanDeviceControl.Transport {
        val frames = mutableListOf<List<Int>>()
        var stillAttached = true
        var acknowledgeActuation = true
        var acknowledgeCancel = true
        var acknowledgeNormal = true
        var connectedAfterFirstCommand = true
        var connectedAfterCancel = true
        var throwOnActivation = false
        var activationResponse: ByteArray? = null
        var exclusiveEnter = 0
        override suspend fun <T> exclusive(block: suspend () -> T): T {
            exclusiveEnter++
            return block()
        }
        override fun samePhysicalConnection(): Boolean = stillAttached
        override suspend fun exchange(request: ByteArray): ByteArray {
            val frame = request.map { it.toInt() and 0xFF }
            frames += frame
            if (frame.first() == 0xAE && frame.getOrNull(1) != 0) {
                if (!connectedAfterFirstCommand) stillAttached = false
                if (throwOnActivation) throw IllegalStateException("synthetic transport loss")
                activationResponse?.let { return it }
                return if (acknowledgeActuation)
                    byteArrayOf(0xEE.toByte(), request[1])
                else byteArrayOf(0x7F, 0xAE.toByte(), 0x31)
            }
            return when {
                frame == listOf(0xAE, 0) -> {
                    if (!connectedAfterCancel) stillAttached = false
                    if (acknowledgeCancel) byteArrayOf(0xEE.toByte(), 0)
                    else byteArrayOf(0x7F, 0xAE.toByte(), 0x31)
                }
                frame == listOf(0x20) ->
                    if (acknowledgeNormal) byteArrayOf(0x60)
                    else byteArrayOf(0x7F, 0x20, 0x22)
                else -> throw IllegalStateException("unexpected GMLAN request")
            }
        }
    }

    @Test fun physicalAckAndIndependentObservationRequireExactCleanup() = runBlocking {
        val transport = SimulatedTransport()
        val result = GmlanDeviceControl.execute(qualified(), admission(), transport) { true }
        assertEquals(GmlanDeviceControl.Outcome.OBSERVED_ACTUATION, result.outcome)
        assertTrue(result.physicallySuccessful)
        assertEquals(1, transport.exclusiveEnter)
        assertEquals(listOf(
            listOf(0xAE, 0x63, 1, 2),
            listOf(0xAE, 0),
            listOf(0x20)
        ), transport.frames)
    }

    @Test fun ackAloneNeverClaimsPhysicalMovement() = runBlocking {
        val transport = SimulatedTransport()
        val result = GmlanDeviceControl.execute(qualified(), admission(), transport) { null }
        assertEquals(GmlanDeviceControl.Outcome.ECU_ACK_ONLY, result.outcome)
        assertTrue(result.ecuAcknowledged)
        assertFalse(result.physicallySuccessful)
        assertTrue(result.normalModeRestored)
    }

    @Test fun negativeResponseAndTransportFailureStillAttemptRestoration() = runBlocking {
        val refused = SimulatedTransport().apply { acknowledgeActuation = false }
        val result = GmlanDeviceControl.execute(qualified(), admission(), refused) { true }
        assertEquals(GmlanDeviceControl.Outcome.ECU_REJECTED, result.outcome)
        assertFalse(result.ecuAcknowledged)
        assertEquals(3, refused.frames.size)

        val failed = SimulatedTransport().apply { throwOnActivation = true }
        val broken = GmlanDeviceControl.execute(qualified(), admission(), failed) { true }
        assertEquals(GmlanDeviceControl.Outcome.ACTUATION_UNCONFIRMED, broken.outcome)
        assertFalse(broken.physicallySuccessful)
        assertEquals(3, failed.frames.size)
        for (response in listOf(byteArrayOf(),byteArrayOf(0xEE.toByte(),0x64),byteArrayOf(0x7F,0xAE.toByte(),0x78))) {
            val uncertain = SimulatedTransport().apply { activationResponse = response }
            val observed = GmlanDeviceControl.execute(qualified(),admission(),uncertain) { error("No valid ACK") }
            assertEquals(GmlanDeviceControl.Outcome.ACTUATION_UNCONFIRMED,observed.outcome)
            assertTrue(observed.normalModeRestored)
            assertEquals(3,uncertain.frames.size)
        }
    }

    @Test fun absentOrStaleOwnerOrVehicleConditionsSendNoActuatorPdu() = runBlocking {
        val action = qualified()
        val cases = listOf(
            admission().copy(authorizedOwner = false),
            admission().copy(explicitTwoStepConsent = false),
            admission().copy(physicalVinConfirmed = false),
            admission().copy(selectedVehicleStationary = false),
            admission().copy(transmissionInParkOrNeutral = false),
            admission().copy(vehicleStateFresh = false),
            admission().copy(voltageMillivolts = 11000),
            admission().copy(controllerOs = 12648908L),
            admission().copy(controllerFamily = "OTHER"),
            admission().copy(selectedVin = "1G1FA1E3XC0000001")
        )
        for (case in cases) {
            val transport = SimulatedTransport()
            val result = GmlanDeviceControl.execute(action, case, transport) { true }
            assertEquals(GmlanDeviceControl.Outcome.REFUSED, result.outcome)
            assertFalse(result.physicallySuccessful)
            assertTrue(transport.frames.isEmpty())
        }
    }

    @Test fun cleanupFailureAndReplacementSessionNeverReportSuccess() = runBlocking {
        val badCleanup = SimulatedTransport().apply { acknowledgeCancel = false }
        val result = GmlanDeviceControl.execute(qualified(), admission(), badCleanup) { true }
        assertEquals(GmlanDeviceControl.Outcome.CLEANUP_FAILED, result.outcome)
        assertFalse(result.physicallySuccessful)
        assertEquals(listOf(0x20), badCleanup.frames.last())

        val disconnected = SimulatedTransport().apply { connectedAfterFirstCommand = false }
        val replaced = GmlanDeviceControl.execute(qualified(), admission(), disconnected) { true }
        assertEquals(GmlanDeviceControl.Outcome.CLEANUP_FAILED, replaced.outcome)
        assertFalse(replaced.physicallySuccessful)
        assertEquals(1, disconnected.frames.size)
    }

    @Test fun freshAdmissionIsReadUnderExclusiveLockAndRefusesChangedState() = runBlocking {
        val transport = SimulatedTransport()
        val result = GmlanDeviceControl.executeWithFreshAdmission(
            qualified(), admission(), transport, refreshAdmission = {
                assertEquals(1, transport.exclusiveEnter)
                admission().copy(vehicleStateFresh = false)
            }
        ) { error("Refused operation must not read back") }
        assertEquals(GmlanDeviceControl.Outcome.REFUSED, result.outcome)
        assertTrue(transport.frames.isEmpty())
    }

    @Test fun replacementConnectionCannotSupplyReadbackOrReceiveCleanup() = runBlocking {
        val duringControl = SimulatedTransport().apply { connectedAfterFirstCommand = false }
        val result = GmlanDeviceControl.execute(qualified(), admission(), duringControl) {
            error("Must not observe a replacement connection")
        }
        assertEquals(GmlanDeviceControl.Outcome.CLEANUP_FAILED, result.outcome)
        assertFalse(result.physicalEffectObserved)
        assertEquals(1, duringControl.frames.size)

        val duringCleanup = SimulatedTransport().apply { connectedAfterCancel = false }
        val cleanup = GmlanDeviceControl.execute(qualified(), admission(), duringCleanup) { true }
        assertEquals(GmlanDeviceControl.Outcome.CLEANUP_FAILED, cleanup.outcome)
        assertEquals(2, duringCleanup.frames.size)
        assertFalse(cleanup.normalModeRestored)
    }

    @Test fun qualifiedRouteAndActivationPduCannotBeWidened() {
        val dids=mutableSetOf(0x1234)
        val route=GmlanDeviceControl.PhysicalRoute(0x241,0x641,33,dids)
        dids.add(0x1235)
        assertEquals(setOf(0x1234),route.readbackDids)
        assertThrows(IllegalArgumentException::class.java) {
            GmlanDeviceControl.PhysicalRoute(0x7DF,0x7E8,33,setOf(0x1234))
        }
        assertThrows(IllegalArgumentException::class.java) {
            GmlanDeviceControl.PhysicalRoute(0x18DB33F1,0x18DAF110,34,setOf(0x1234))
        }
        val action=qualified()
        assertTrue(action.matchesActivationPdu(byteArrayOf(0xAE.toByte(),0x63,1,2)))
        assertFalse(action.matchesActivationPdu(byteArrayOf(0xAE.toByte(),0x63,1,3)))
        assertFalse(action.matchesActivationPdu(byteArrayOf(0xAE.toByte(),0)))
        assertNull(action.physicalRoute) // synthetic fixture, not a production route
    }

    @Test fun timedOutEffectStillRestoresNormalMode() = runBlocking {
        val transport=SimulatedTransport()
        val result=GmlanDeviceControl.execute(qualified(),admission(),transport) {
            kotlinx.coroutines.delay(2_000)
            true
        }
        assertEquals(GmlanDeviceControl.Outcome.ECU_ACK_ONLY,result.outcome)
        assertTrue(result.normalModeRestored)
        assertEquals(3,transport.frames.size)
    }

    @Test fun remoteStartIsNotGenericDeviceControlAndNoRealCamarosHaveCpidMappings() {
        assertTrue(CamaroBodyControlQualifiedProfiles.qualifiedActions.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            qualified(VehicleControlId.REMOTE_START)
        }
        assertThrows(IllegalArgumentException::class.java) {
            qualified(packet = 0)
        }
    }
}
