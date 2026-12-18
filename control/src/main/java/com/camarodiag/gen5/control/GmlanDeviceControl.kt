package com.camarodiag.gen5.control

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/**
 * GM GMW3110 §8.20 real DeviceControl protocol engine.
 *
 * The payload is a GMLAN *diagnostic application message*, NOT a raw CAN
 * frame or an ISO 14229 UDS 0x2F InputOutputControl message. Its destination,
 * flow control and security are owned by the qualified physical transport.
 *
 * The engine never selects CPIDs by guessing. There are deliberately no
 * built-in Camaro 2012 actuator profiles: the original CTS/qualified vehicle
 * evidence has not yet established their mappings.
 */
object GmlanDeviceControl {
    const val SERVICE = 0xAE
    const val POSITIVE = 0xEE
    const val RETURN_TO_NORMAL = 0x20
    const val RETURN_POSITIVE = 0x60
    const val MAX_HOLD_MS = 750L

    /** Exact physical route and readback allowlist from the same qualified CTS
     * definition, not UI-selected addresses. No production routes are installed. */
    class PhysicalRoute internal constructor(
        val requestCanId: Int, val responseCanId: Int, val protocolNumber: Int,
        readbackDids: Set<Int>
    ) {
        val readbackDids: Set<Int> = java.util.Collections.unmodifiableSet(LinkedHashSet(readbackDids))
        init {
            require(protocolNumber in setOf(33,34,35,36,63,64))
            val maximum = if (protocolNumber in setOf(34,36,64)) 0x1FFFFFFF else 0x7FF
            require(requestCanId in 1..maximum && responseCanId in 1..maximum &&
                requestCanId != responseCanId)
            require(requestCanId != 0x7DF && (requestCanId and 0x1FFF0000) != 0x18DB0000)
            require(this.readbackDids.size in 1..64 && this.readbackDids.all { it in 0..0xFFFF })
        }
    }

    /**
     * Only the trusted, versioned ECU CTS profile loader may construct this
     * type. User-supplied arbitrary hex, a GDS2 label or an identified BCM is
     * insufficient evidence. No public factory is provided until the exact
     * Camaro BCM profiles have been qualified.
     */
    class VerifiedAction internal constructor(
        val control: VehicleControlId,
        val expectedVin: String,
        val expectedYear: Int,
        val expectedControllerFamily: String,
        val expectedControllerOs: Long,
        val sourceReference: String,
        val controlPacketId: Int,
        controlData: ByteArray,
        val maxHoldMillis: Long,
        val physicalRoute: PhysicalRoute? = null
    ) {
        private val ownedData = controlData.copyOf()
        internal fun command(): ByteArray =
            byteArrayOf(SERVICE.toByte(), controlPacketId.toByte()) + ownedData

        /** Transport must match the complete PDU from this immutable action,
         * not merely service or CPID. */
        fun matchesActivationPdu(request: ByteArray): Boolean = request.contentEquals(command())

        init {
            require(control != VehicleControlId.REMOTE_START) {
                "Remote start requires a separate complete OEM interlock procedure."
            }
            require(expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
            require(expectedYear in 2010..2024 && expectedControllerFamily.isNotBlank())
            require(expectedControllerOs in 1L..0xFFFFFFFEL)
            require(sourceReference.isNotBlank() && sourceReference.length <= 256)
            require(controlPacketId in 1..0xFE)
            require(ownedData.size in 1..5)
            require(maxHoldMillis in 1..MAX_HOLD_MS)
        }
    }

    /**
     * A proof of vehicle state is transient. Do not retain it across reconnects,
     * ignition changes, licence/account changes or VIN changes.
     */
    data class Admission(
        val selectedVin: String,
        val vehicleYear: Int,
        val controllerFamily: String,
        val controllerOs: Long,
        val physicalVinConfirmed: Boolean,
        val selectedVehicleStationary: Boolean,
        val transmissionInParkOrNeutral: Boolean,
        val voltageMillivolts: Int,
        val vehicleStateFresh: Boolean,
        val authorizedOwner: Boolean,
        val explicitTwoStepConsent: Boolean,
        // Physical HVAC mode must be read from the same ECU/session; a UI
        // selection alone is NOT an observation. Equipment must be proven.
        val observedHvacAirMode: HvacInterlocks.AirMode? = null,
        val verifiedEquippedControls: Set<VehicleControlId> = emptySet()
    )

    enum class Outcome {
        REFUSED, ECU_REJECTED, ACTUATION_UNCONFIRMED, ECU_ACK_ONLY, OBSERVED_ACTUATION, CLEANUP_FAILED
    }

    data class Result(
        val outcome: Outcome,
        val ecuAcknowledged: Boolean,
        val physicalEffectObserved: Boolean,
        val normalModeRestored: Boolean,
        val error: String? = null
    ) {
        val physicallySuccessful: Boolean
            get() = outcome == Outcome.OBSERVED_ACTUATION && normalModeRestored
    }

    interface Transport {
        /**
         * This must own the physical session from first command to complete
         * cleanup. Other diagnostics, ELM monitoring or controller operations
         * must be excluded for the full duration, not just each exchange.
         */
        suspend fun <T> exclusive(block: suspend () -> T): T

        /** Exchange a GMLAN application PDU, with bounded physical timeout. */
        suspend fun exchange(request: ByteArray): ByteArray

        /** Prevent cleanup from being sent to a different ECU after reconnect. */
        fun samePhysicalConnection(): Boolean
    }

    private fun admitted(action: VerifiedAction, state: Admission): Boolean =
        state.authorizedOwner && state.explicitTwoStepConsent &&
        state.physicalVinConfirmed && state.vehicleStateFresh &&
        state.selectedVehicleStationary && state.transmissionInParkOrNeutral &&
        state.voltageMillivolts in 12000..14800 &&
        action.expectedVin == state.selectedVin &&
        action.expectedYear == state.vehicleYear &&
        action.expectedControllerFamily == state.controllerFamily &&
        action.expectedControllerOs == state.controllerOs &&
        HvacInterlocks.admitted(action.control, state.observedHvacAirMode,
            state.verifiedEquippedControls)

    /**
     * A genuine actuator command is sent only with exact evidence.
     * An echoed CPID proves that the ECU accepted a request, never that a
     * horn/lamp/motor moved. A separate readback must confirm physical effect.
     *
     * Cancellation still attempts cleanup in a NonCancellable block. A
     * disconnected transport is *never* reused for cleanup on another ECU.
     */
    suspend fun execute(
        action: VerifiedAction,
        admission: Admission,
        transport: Transport,
        observedPhysicalEffect: suspend () -> Boolean?
    ): Result = executeWithFreshAdmission(action, admission, transport, { admission }, observedPhysicalEffect)

    /** Live callers must obtain fresh admission inside the exclusive session,
     * after any wait for its lock. A lost session cannot supply readback. */
    suspend fun executeWithFreshAdmission(
        action: VerifiedAction,
        admission: Admission,
        transport: Transport,
        refreshAdmission: suspend () -> Admission?,
        observedPhysicalEffect: suspend () -> Boolean?
    ): Result {
        if (!admitted(action, admission))
            return Result(Outcome.REFUSED, false, false, false, "Unqualified vehicle or owner context")
        return transport.exclusive {
            if (!transport.samePhysicalConnection())
                return@exclusive Result(Outcome.REFUSED, false, false, false, "Physical session changed")
            val fresh = refreshAdmission()
            if (fresh == null || !admitted(action, fresh) || !transport.samePhysicalConnection())
                return@exclusive Result(Outcome.REFUSED, false, false, false, "Physical admission changed")
            var ack = false
            var rejected = false
            var observed = false
            var error: String? = null
            var attempted = false
            var restored = false
            try {
                attempted = true
                val response = transport.exchange(action.command())
                ack = response.contentEquals(byteArrayOf(POSITIVE.toByte(), action.controlPacketId.toByte()))
                if (!ack) {
                    rejected = response.size == 3 && response[0].toInt() and 255 == 0x7F &&
                        response[1].toInt() and 255 == SERVICE && (response[2].toInt() and 255) !in setOf(0,0x78)
                    error = if (rejected) "ECU rejected the requested control packet" else "Actuation not confirmed by an exact response"
                } else {
                    // The qualified readback must poll within the hold budget.
                    // This is a coroutine deadline, not a hardware watchdog;
                    // a blocking vendor driver can delay physical restitution.
                    if (transport.samePhysicalConnection()) {
                        observed = withTimeoutOrNull(action.maxHoldMillis) {
                            observedPhysicalEffect()
                        } == true && transport.samePhysicalConnection()
                    } else {
                        error = "Physical session changed before readback"
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                // A cancelled owner operation still releases outputs, but
                // cancellation remains visible to the caller.
                throw cancelled
            } catch (failure: Exception) {
                // Transport failures and failed readback are NOT accepted
                // actuator results. The cleanup below still runs.
                error = failure.javaClass.simpleName
            } finally {
                if (attempted) {
                    withContext(NonCancellable) {
                        if (transport.samePhysicalConnection()) {
                            // CPID 00 cancels ALL active device controls on
                            // the addressed ECU; $20 restores normal mode.
                            val stopped = runCatching {
                                transport.exchange(byteArrayOf(SERVICE.toByte(), 0x00))
                                    .contentEquals(byteArrayOf(POSITIVE.toByte(), 0x00))
                            }.getOrDefault(false)
                            val normal = transport.samePhysicalConnection() && runCatching {
                                transport.exchange(byteArrayOf(RETURN_TO_NORMAL.toByte()))
                                    .contentEquals(byteArrayOf(RETURN_POSITIVE.toByte()))
                            }.getOrDefault(false)
                            restored = stopped && normal && transport.samePhysicalConnection()
                        }
                    }
                }
            }
            val outcome = when {
                !restored -> Outcome.CLEANUP_FAILED
                !ack -> if (rejected) Outcome.ECU_REJECTED else Outcome.ACTUATION_UNCONFIRMED
                observed -> Outcome.OBSERVED_ACTUATION
                else -> Outcome.ECU_ACK_ONLY
            }
            Result(outcome, ack, observed, restored, error)
        }
    }
}

/**
 * An actual command profile must come from the *correct* Camaro controller
 * CTS / proven diagnostic capture, with controlled firmware and hardware.
 * No unqualified CPID is installed in 2.1.2.
 */
object CamaroBodyControlQualifiedProfiles {
    val qualifiedActions: Set<VehicleControlId> = emptySet()
}
