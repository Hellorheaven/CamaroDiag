package com.camarodiag.gen5.data.obd

/**
 * Offline inventory of raw GM diagnostic envelopes. The existing ISO-TP
 * reassembler provides application messages, but the generic UDS service
 * classifier does not cover all manufacturer SIDs. Use raw first bytes here.
 * No assumed request/response CAN-ID delta, response pairing or transmission.
 */
object GmlanTraceReview {
    enum class Kind {
        READ_1A_REQUEST, READ_5A_REPLY, DTC_REQUEST, DTC_REPLY_CANDIDATE,
        CONTROL_AE_REQUEST, CONTROL_EE_REPLY_CANDIDATE,
        NEGATIVE_REPLY, HISTORY_BUFFER_CANDIDATE
    }

    data class Endpoint(val bus: String?, val canId: Int, val extended: Boolean?)
    data class Observation(val endpoint: Endpoint, val message: UdsTraceMessage, val kind: Kind) {
        // This is a framing hypothesis, not an approved read DID or service.
        fun historyBody(): ByteArray? {
            if (kind != Kind.HISTORY_BUFFER_CANDIDATE || message.direction != CanTraceDirection.RX ||
                message.payload.size != 94 || message.payload.take(2) != listOf(0x5A, 0x29) ||
                message.payload.any { it !in 0..255 }) return null
            return message.payload.drop(2).map(Int::toByte).toByteArray()
        }
    }

    fun inspect(report: CanTraceAnalysisReport): List<Observation> = report.messages.mapNotNull { m ->
        val p = m.payload
        val sid = p.firstOrNull() ?: return@mapNotNull null
        // Explicit capture direction only; unknown-direction captures remain
        // in the original trace report without a GM request/reply label.
        val kind = when (m.direction) {
            CanTraceDirection.TX -> when (sid) {
                0x1A -> if (p.size == 2) Kind.READ_1A_REQUEST else null
                0xA9 -> if (p.size >= 2) Kind.DTC_REQUEST else null
                0xAE -> if (p.size >= 2) Kind.CONTROL_AE_REQUEST else null
                else -> null
            }
            CanTraceDirection.RX -> when {
                sid == 0x5A && p.size == 94 && p[1] == 0x29 ->
                    Kind.HISTORY_BUFFER_CANDIDATE
                sid == 0x5A && p.size >= 2 -> Kind.READ_5A_REPLY
                // +0x40 is only a candidate envelope here; no DTC layout
                // or request/response correlation has been established.
                sid == 0xE9 -> Kind.DTC_REPLY_CANDIDATE
                sid == 0xEE -> Kind.CONTROL_EE_REPLY_CANDIDATE
                sid == 0x7F && p.size == 3 && p[1] in setOf(0x1A, 0xA9, 0xAE) &&
                    p[2] in 1..255 -> Kind.NEGATIVE_REPLY
                else -> null
            }
            CanTraceDirection.UNKNOWN -> null
        } ?: return@mapNotNull null
        Observation(Endpoint(m.busChannel, m.canId, m.extendedId), m, kind)
    }
}
