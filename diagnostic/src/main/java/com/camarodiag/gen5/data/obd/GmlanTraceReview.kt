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
        DYNAMIC_2C_REQUEST, DYNAMIC_6C_REPLY_CANDIDATE,
        FAILURE_INDEX_REQUEST, FAILURE_RECORD_REQUEST,
        FAILURE_INDEX_REPLY_CANDIDATE, FAILURE_RECORD_REPLY_CANDIDATE,
        NEGATIVE_REPLY, HISTORY_BUFFER_CANDIDATE
    }

    data class Endpoint(val bus: String?, val canId: Int, val extended: Boolean?)

    /**
     * Raw CAN inventory independent of ISO-TP decoding. Periodic data can use
     * an endpoint different from diagnostic replies and need not be ISO-TP.
     * A repeated frame is not proof of a periodic diagnostic stream, and an
     * observed arrival interval is not a configured parameter polling rate.
     */
    /** DLC-specific evidence only. Offsets are zero-based; no meaning or units inferred. */
    data class RawLengthVariability(
        val dataLength: Int,
        val frameCount: Int,
        val changedByteOffsets: List<Int>,
        /** XOR union against the first valid frame; masks, never raw values. */
        val changedBitMasksByOffset: Map<Int, Int>,
        /** Number of adjacent valid same-DLC samples with a change, by offset.
         * Excludes first sample; not an update frequency or a physical signal. */
        val byteTransitionCountsByOffset: Map<Int, Int>
    )

    data class RawEndpointSummary(
        val endpoint: Endpoint,
        val direction: CanTraceDirection,
        val frameCount: Int,
        val dataLengths: List<Int>,
        val timestampedFrameCount: Int,
        val meanIntervalMs: Double?,
        val minIntervalMs: Double?,
        val maxIntervalMs: Double?,
        val variabilityByLength: List<RawLengthVariability>,
        /** Valid nonempty raw frames with first nibble outside ISO-TP PCI types 0..3.
         * This is a prefix observation, never identification of a GM stream. */
        val outsideIsoTpPciPrefixCount: Int
    )

    private class LengthAccumulator(first: List<Int>) {
        private val baseline = first.toIntArray()
        private val previous = first.toIntArray()
        private val changedBits = IntArray(baseline.size)
        private val transitionCounts = IntArray(baseline.size)
        private var count = 0

        fun add(bytes: List<Int>) {
            count++
            for (index in baseline.indices) {
                changedBits[index] = changedBits[index] or (baseline[index] xor bytes[index])
                if (previous[index] != bytes[index] && count > 1) transitionCounts[index]++
                previous[index] = bytes[index]
            }
        }

        fun summary(length: Int): RawLengthVariability {
            val offsets = changedBits.indices.filter { changedBits[it] != 0 }
            return RawLengthVariability(length, count, offsets,
                offsets.associateWith { changedBits[it] },
                offsets.associateWith { transitionCounts[it] })
        }
    }

    private class RawAccumulator {
        var count = 0
        var timestampCount = 0
        var outsideIsoTpPciPrefixCount = 0
        val lengths = sortedSetOf<Int>()
        private val variationByLength = sortedMapOf<Int, LengthAccumulator>()
        var first: Double? = null
        var last: Double? = null
        var validTiming = true
        var minGapMs = Double.POSITIVE_INFINITY
        var maxGapMs = 0.0

        fun add(frame: CanTraceFrame) {
            count++
            lengths.add(frame.data.size)
            // Bound retained state to CAN/CAN-FD DLCs. Do not compare unequal
            // lengths, malformed byte values, or retain vehicle payload bytes.
            if (frame.data.size <= 64 && frame.data.all { it in 0..255 }) {
                if (frame.data.isNotEmpty() && (frame.data[0] and 0xF0) !in 0x00..0x30) {
                    outsideIsoTpPciPrefixCount++
                }
                variationByLength.getOrPut(frame.data.size) {
                    LengthAccumulator(frame.data)
                }.add(frame.data)
            }
            val timestamp = frame.timestampSeconds?.takeIf { it.isFinite() }
            if (timestamp == null) {
                validTiming = false
                return
            }
            timestampCount++
            if (first == null) first = timestamp
            last?.let {
                val gap = (timestamp - it) * 1000.0
                if (!gap.isFinite() || gap < 0.0) validTiming = false
                else {
                    minGapMs = minOf(minGapMs, gap)
                    maxGapMs = maxOf(maxGapMs, gap)
                }
            }
            last = timestamp
        }

        fun summarize(endpoint: Endpoint, direction: CanTraceDirection): RawEndpointSummary {
            val mean = if (validTiming && count > 1 && timestampCount == count)
                (((requireNotNull(last) - requireNotNull(first)) / (count - 1)) * 1000.0)
                    .takeIf { it.isFinite() }
            else null
            return RawEndpointSummary(endpoint, direction, count, lengths.toList(), timestampCount,
                mean, minGapMs.takeIf { mean != null }, maxGapMs.takeIf { mean != null },
                variationByLength.map { (length, sample) -> sample.summary(length) },
                outsideIsoTpPciPrefixCount)
        }
    }

    /** Keep bus, CAN ID width and direction distinct, even when unknown. No
     * inferred source address, CAN-ID offset or ISO-TP service is used. */
    fun rawEndpointInventory(report: CanTraceAnalysisReport): List<RawEndpointSummary> {
        val groups = linkedMapOf<Pair<Endpoint, CanTraceDirection>, RawAccumulator>()
        for (frame in report.frames) {
            val key = Endpoint(frame.busChannel, frame.canId, frame.extendedId) to frame.direction
            groups.getOrPut(key) { RawAccumulator() }.add(frame)
        }
        return groups.map { (key, accumulator) -> accumulator.summarize(key.first, key.second) }
    }
    data class Observation(val endpoint: Endpoint, val message: UdsTraceMessage, val kind: Kind) {
        // This is a framing hypothesis, not an approved read DID or service.
        fun historyBody(): ByteArray? {
            // The detached endpoint must still describe the actual message.
            // A copied observation with modified bus/ID/width cannot be
            // offered as a same-endpoint history comparison.
            if (endpoint != Endpoint(message.busChannel, message.canId, message.extendedId) ||
                kind != Kind.HISTORY_BUFFER_CANDIDATE || message.direction != CanTraceDirection.RX ||
                message.payload.size != 94 || message.payload.take(2) != listOf(0x5A, 0x29) ||
                message.payload.any { it !in 0..255 }) return null
            return message.payload.drop(2).map(Int::toByte).toByteArray()
        }
    }

    /** A local comparison convenience, NOT pairing or chronological inference.
     * Offer a second history only if exactly one OTHER valid 92-byte body is
     * observed on the identical bus, CAN ID and width within this same trace.
     * If there are multiple alternatives the caller must select manually.
     * No ECU identity, CAN address offset or response timing is inferred. */
    fun uniqueOtherHistoryFromSameEndpoint(
        observations: List<Observation>, selectedIndex: Int
    ): ByteArray? {
        val selected = observations.getOrNull(selectedIndex) ?: return null
        // Unknown bus/identifier width is not enough provenance for an
        // "identical endpoint" suggestion, even if both unknowns compare equal.
        if (selected.endpoint.bus.isNullOrBlank() ||
            selected.endpoint.extended == null ||
            selected.historyBody() == null) return null
        var other: ByteArray? = null
        for ((index, observation) in observations.withIndex()) {
            if (index == selectedIndex || observation.endpoint != selected.endpoint) continue
            val body = observation.historyBody() ?: continue
            if (other != null) return null // Ambiguous: never choose silently.
            other = body
        }
        return other
    }

    fun inspect(report: CanTraceAnalysisReport): List<Observation> = report.messages.mapNotNull { m ->
        val p = m.payload
        if (p.any { it !in 0..255 }) return@mapNotNull null
        val sid = p.firstOrNull() ?: return@mapNotNull null
        // Explicit capture direction only; unknown-direction captures remain
        // in the original trace report without a GM request/reply label.
        val kind = when (m.direction) {
            CanTraceDirection.TX -> when (sid) {
                0x1A -> if (p.size == 2) Kind.READ_1A_REQUEST else null
                // GMW3110 failure-record envelopes, matching the existing Linux reader's bounded shapes.
                0x12 -> when {
                    p.size == 2 && p[1] == 1 -> Kind.FAILURE_INDEX_REQUEST
                    p.size == 6 && p[1] == 2 -> Kind.FAILURE_RECORD_REQUEST
                    else -> null
                }
                0xA9 -> if (p.size >= 2) Kind.DTC_REQUEST else null
                0xAE -> if (p.size >= 2) Kind.CONTROL_AE_REQUEST else null
                // Standard UDS dynamic-definition envelope. Some external
                // GDS2 research discusses 0x2C, but not a verified Camaro
                // declaration format, route or supported ECU.
                // Clear-all can be 2 bytes (2C 03); other request
                // forms carry a DID and further data. Inventory is raw.
                0x2C -> if (p.size >= 2) Kind.DYNAMIC_2C_REQUEST else null
                else -> null
            }
            CanTraceDirection.RX -> when {
                sid == 0x5A && p.size == 94 && p[1] == 0x29 ->
                    Kind.HISTORY_BUFFER_CANDIDATE
                sid == 0x5A && p.size >= 2 -> Kind.READ_5A_REPLY
                // +0x40 is only a candidate envelope here; no DTC layout
                // or request/response correlation has been established.
                sid == 0x52 && p.size in 3..131 && p[1] == 1 && p[2] in 0..1 &&
                    (p.size - 3) % 4 == 0 -> Kind.FAILURE_INDEX_REPLY_CANDIDATE
                sid == 0x52 && p.size in 6..4095 && p[1] == 2 -> Kind.FAILURE_RECORD_REPLY_CANDIDATE
                sid == 0xE9 -> Kind.DTC_REPLY_CANDIDATE
                sid == 0xEE -> Kind.CONTROL_EE_REPLY_CANDIDATE
                // A positive response can carry only the echoed subfunction.
                sid == 0x6C && p.size >= 2 -> Kind.DYNAMIC_6C_REPLY_CANDIDATE
                sid == 0x7F && p.size == 3 && p[1] in setOf(0x1A, 0xA9, 0xAE, 0x2C, 0x12) &&
                    p[2] in 1..255 -> Kind.NEGATIVE_REPLY
                else -> null
            }
            CanTraceDirection.UNKNOWN -> null
        } ?: return@mapNotNull null
        Observation(Endpoint(m.busChannel, m.canId, m.extendedId), m, kind)
    }
}
