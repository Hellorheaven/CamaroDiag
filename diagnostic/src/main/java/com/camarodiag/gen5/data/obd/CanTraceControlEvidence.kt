package com.camarodiag.gen5.data.obd

/**
 * Offline review of standard UDS control exchanges already correlated by the
 * CAN trace analyzer. An echoed response is evidence in the imported capture,
 * not proof of actuation, vehicle identity, OEM applicability or permission to
 * transmit. No request generation, transport or automatic Knowledge promotion.
 */
object CanTraceControlEvidence {
    enum class Outcome { ECHO_OBSERVED, NEGATIVE, PENDING, UNANSWERED, UNQUALIFIED }
    data class Observation(
        val request: UdsTraceMessage,
        val responses: List<UdsTraceMessage>,
        val identifier: Int?,
        val operation: Int?,
        val outcome: Outcome,
        val restorationRequested: Boolean,
        val elapsedMilliseconds: Double?
    )

    fun inspect(report: CanTraceAnalysisReport): List<Observation> =
        report.exchanges.mapNotNull { exchange ->
            val request = exchange.request
            val sid = request.responseService
            if (request.direction != CanTraceDirection.TX || (sid != 0x2F && sid != 0x31))
                return@mapNotNull null
            val id = if (sid == 0x2F) request.did else request.routineIdentifier
            val operation = if (sid == 0x2F) request.payload.getOrNull(3)
                else request.subFunction
            val standardShape = id != null && operation != null && request.payload.size >= 4 &&
                (if (sid == 0x2F) operation in 0..3 else operation in 1..3)
            val restorationRequested = standardShape &&
                ((sid == 0x2F && operation == 0) || (sid == 0x31 && operation == 2))
            val response = exchange.responses.lastOrNull()
            val physical = request.extendedId == false && request.canId in 0x7E0..0x7E7 ||
                request.extendedId == true &&
                (request.canId and 0x1FFF00FF) == 0x18DA00F1 &&
                ((request.canId shr 8) and 0xFF) !in setOf(0xF1, 0xFE, 0xFF)
            val sameRoute = physical && exchange.responses.all {
                it.direction == CanTraceDirection.RX && it.busChannel == request.busChannel &&
                    it.extendedId == request.extendedId &&
                    it.canId == (if (request.extendedId == true)
                        0x18DAF100 or ((request.canId shr 8) and 0xFF) else request.canId + 8)
            }
            val onlyPendingBeforeFinal = exchange.responses.dropLast(1).all {
                it.payload == listOf(0x7F, sid, 0x78)
            }
            val outcome = when {
                !standardShape || !sameRoute || !onlyPendingBeforeFinal -> Outcome.UNQUALIFIED
                response == null -> Outcome.UNANSWERED
                response.payload == listOf(0x7F, sid, 0x78) -> Outcome.PENDING
                response.payload.size == 3 && response.payload[0] == 0x7F &&
                    response.payload[1] == sid && response.payload[2] in 1..255 ->
                    Outcome.NEGATIVE
                response.payload.size >= 4 && exchange.status == UdsExchangeStatus.COMPLETED &&
                    (if (sid == 0x2F) response.responseService == 0x6F &&
                        response.did == id && response.payload[3] == operation
                     else response.responseService == 0x71 && response.routineIdentifier == id &&
                        response.subFunction == operation) -> Outcome.ECHO_OBSERVED
                else -> Outcome.UNQUALIFIED
            }
            Observation(request, exchange.responses, id, operation, outcome,
                restorationRequested, exchange.elapsedMilliseconds)
        }
}
