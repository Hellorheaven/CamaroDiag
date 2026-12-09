package com.camarodiag.gen5.data.obd

/**
 * One-shot Mode 08 TID 02 transaction kernel for offline simulation.
 *
 * The SAE J1979DA_201110 F1 exchange is already defined by
 * ObdMode08Definition. No vehicle transport, UI permission, profile registry,
 * or physical dispatch is connected to this class. In particular a simulated
 * preflight must never be treated as an OEM-qualified production preflight.
 */
internal class ObdDpfRegenerationTransaction(
    private val scope: Scope,
    private val requestDeadlineMs: Long,
    private val readbackDeadlineMs: Long
) {
    data class Scope(val vin: String, val responder: String, val legacy: Boolean) {
        init {
            require(vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
            // Explicit physical CAN response or one historical source header.
            val address = responder.toLongOrNull(16)
            require(if (legacy) responder.matches(Regex("[0-9A-F]{2}")) &&
                address != null && address in 1L..254L && address != 0xF1L
            else (responder.matches(Regex("[0-9A-F]{3}")) &&
                address != null && address in 0x7E8L..0x7EFL) ||
                (responder.matches(Regex("18DAF1[0-9A-F]{2}")) &&
                    address != null && (address and 255L) !in setOf(0xF1L,0xFEL,0xFFL)))
        }
    }

    /** All assertions are fixture inputs, not production authorization. */
    data class SimulatedPreflight(
        val scope: Scope,
        val baseline: ObdMode08Definition.DpfAssessment,
        val capturedAtMs: Long,
        val validUntilMs: Long,
        val profileConditionsMet: Boolean,
        val stopProcedureKnown: Boolean,
        val consent: Boolean,
        val baselinePersisted: Boolean,
        val intentPersisted: Boolean
    )

    enum class Phase {
        NOT_TESTED, AWAITING_REPLY, RESPONSE_PENDING, REFUSED, UNCERTAIN,
        ACKNOWLEDGED, REGENERATION_OBSERVED, RETURN_TO_INACTIVE_OBSERVED,
        ACKNOWLEDGED_READBACK_UNCERTAIN
    }

    init { require(requestDeadlineMs > 0 && readbackDeadlineMs > requestDeadlineMs) }

    var phase = Phase.NOT_TESTED
        private set
    var attempted = false
        private set
    var reason: String? = null
        private set
    val retryAllowed: Boolean get() = false
    val physicalExecutionAuthorized: Boolean get() = false
    val completionVerified: Boolean get() = false

    private var baseline: ObdMode08Definition.DpfAssessment? = null
    private var lastTimeMs = -1L
    private var lastEvidenceTimeMs = -1L
    private var request: ByteArray? = null
    private var activeObservation: ObdMode08Definition.DpfAssessment? = null

    // Reject invalid decoded engineering values, independently of profile
    // assertions. These are encoding bounds, not OEM operating thresholds.
    private fun validOperatingEvidence(b: ObdMode08Definition.DpfAssessment): Boolean =
        b.fuelType?.let { it in 0x01..0x17 } == true && b.speedKmh?.let { it in 0..255 } == true &&
            b.rpm?.let { it.isFinite() && it in 0.0..16383.75 } == true

    /**
     * Build the simulated PDU once, marking the possible-send boundary before
     * returning it. Invalid preflight does not create any request.
     * The deadline is supplied by the fixture, not a universal OEM timeout.
     */
    fun begin(preflight: SimulatedPreflight, nowMs: Long): ByteArray? {
        if (attempted) return null
        val b = preflight.baseline
        if (preflight.scope != scope || nowMs < 0 ||
            preflight.capturedAtMs < 0 || nowMs < preflight.capturedAtMs ||
            nowMs >= preflight.validUntilMs || nowMs >= requestDeadlineMs ||
            b.support != "ADVERTISED" || b.regeneration != "NOT_IN_PROGRESS" ||
            !validOperatingEvidence(b) ||
            !preflight.profileConditionsMet || !preflight.stopProcedureKnown ||
            !preflight.consent || !preflight.baselinePersisted || !preflight.intentPersisted) {
            reason = "PREFLIGHT_NOT_ESTABLISHED"
            return null
        }
        val payload = requireNotNull(ObdMode08Definition.requestPayload(2, scope.legacy))
        baseline = b
        request = payload.copyOf()
        lastTimeMs = nowMs
        lastEvidenceTimeMs = nowMs
        attempted = true
        phase = Phase.AWAITING_REPLY
        reason = null
        return payload
    }

    /** Only an already-correlated simulated exchange may enter this method. */
    fun observeReply(observedScope: Scope, originalRequest: ByteArray,
        response: ByteArray, nowMs: Long) {
        if (phase != Phase.AWAITING_REPLY && phase != Phase.RESPONSE_PENDING) return
        if (observedScope != scope || nowMs < lastTimeMs || nowMs >= requestDeadlineMs ||
            request?.contentEquals(originalRequest) != true) {
            interrupt("RESPONSE_CONTEXT_UNVERIFIED")
            return
        }
        lastTimeMs = nowMs
        lastEvidenceTimeMs = nowMs
        val reply = ObdMode08Definition.classifyExchange(originalRequest, scope.legacy, response)
        reason = reply.reason
        phase = when {
            reply.outcome == "ACKNOWLEDGED" -> Phase.ACKNOWLEDGED
            reply.outcome == "REFUSED" -> Phase.REFUSED
            reply.reason == "NRC_78_PENDING" -> Phase.RESPONSE_PENDING
            else -> Phase.UNCERTAIN
        }
    }

    /**
     * Readback is an observation, not proof that this request caused a
     * transition or that regeneration completed successfully.
     */
    fun observeReadback(observedScope: Scope, observation: ObdMode08Definition.DpfAssessment,
        nowMs: Long) {
        if (phase != Phase.ACKNOWLEDGED && phase != Phase.REGENERATION_OBSERVED) return
        val first = activeObservation ?: baseline ?: return
        if (observedScope != scope || nowMs < lastTimeMs || nowMs <= lastEvidenceTimeMs || nowMs >= readbackDeadlineMs || !validOperatingEvidence(observation)) {
            interrupt("READBACK_CONTEXT_UNVERIFIED")
            return
        }
        val change = ObdMode08Definition.compareDpfState(first, observation)
        lastTimeMs = nowMs
        lastEvidenceTimeMs = nowMs
        when (change) {
            "OBSERVED_INACTIVE_TO_ACTIVE" -> {
                activeObservation = observation
                phase = Phase.REGENERATION_OBSERVED
            }
            "OBSERVED_ACTIVE_TO_INACTIVE" -> phase = Phase.RETURN_TO_INACTIVE_OBSERVED
            "NO_OBSERVED_STATE_CHANGE" -> Unit
            else -> interrupt("READBACK_EVIDENCE_INCOMPLETE")
        }
    }

    /** A simulated clock tick can close a silent request or readback window.
     * Both absolute deadlines are fixture inputs, never OEM defaults. */
    fun advanceTime(nowMs: Long) {
        val waiting = phase == Phase.AWAITING_REPLY || phase == Phase.RESPONSE_PENDING
        val reading = phase == Phase.ACKNOWLEDGED || phase == Phase.REGENERATION_OBSERVED
        if (!waiting && !reading) return
        if (nowMs < lastTimeMs) interrupt("CLOCK_REGRESSION")
        else if (waiting && nowMs >= requestDeadlineMs) interrupt("RESPONSE_DEADLINE_EXPIRED")
        else if (reading && nowMs >= readbackDeadlineMs) interrupt("READBACK_DEADLINE_EXPIRED")
        else lastTimeMs = nowMs
    }

    fun interrupt(detail: String) {
        when (phase) {
            Phase.AWAITING_REPLY, Phase.RESPONSE_PENDING -> phase = Phase.UNCERTAIN
            Phase.ACKNOWLEDGED, Phase.REGENERATION_OBSERVED ->
                phase = Phase.ACKNOWLEDGED_READBACK_UNCERTAIN
            else -> return
        }
        reason = detail
    }
}
