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
        PARAMETER_22_REQUEST, PARAMETER_62_REPLY, PARAMETER_3B_REQUEST, PARAMETER_7B_ACK,
        PARAMETER_2E_REQUEST, PARAMETER_6E_ACK, NORMAL_20_REQUEST, NORMAL_60_ACK,
        MEMORY_23_REFERENCE_REQUEST, MEMORY_63_REFERENCE_REPLY,
        BOOT_34_REFERENCE_REQUEST, BOOT_74_REFERENCE_REPLY,
        BOOT_36_REFERENCE_TRANSFER, BOOT_76_REFERENCE_REPLY,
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

    enum class PairStatus { POSITIVE_SHAPE, NEGATIVE, PENDING, MISMATCH, UNSUPPORTED, CONTEXT_MISSING }
    data class PairReview(val status: PairStatus, val requestIndex: Int, val responseIndex: Int,
        val service: Int?, val identifier: Int?, val elapsedMs: Double?,
        val permitsTransmission: Boolean = false, val vehicleApplicabilityVerified: Boolean = false,
        val causalityVerified: Boolean = false,
        val e39Reference: E39DidTrace.Projection? = null,
        val e39CalibrationRead: E39CalibrationReadTrace.Observation? = null,
        val e39BootProgramming: E39BootProgrammingTrace.Observation? = null,
        val e39BootPart: E39BootProgrammingTrace.BootPartObservation? = null,
        val identityCandidate: GmlanIdentityTrace.Candidate? = null)

    /** Explicitly selected captured messages, never an inferred address pair.
     * A shape match is not proof of causality or a qualified OEM definition.
     * Require known equal bus/width, distinct endpoints and ordered timestamps.
     * Intervening TX to the same endpoint or RX from the selected responder
     * is ambiguous, except correlated ResponsePending from that responder.
     * Original report indices, not filtered observation indices, are used.
     */
    fun compareSelected(report: CanTraceAnalysisReport, requestIndex: Int, responseIndex: Int): PairReview {
        fun result(s: PairStatus, sid: Int? = null, id: Int? = null, ms: Double? = null) =
            PairReview(s, requestIndex, responseIndex, sid, id.takeUnless { sid in setOf(0x23,0x34,0x36) }, ms)
        val q = report.messages.getOrNull(requestIndex) ?: return result(PairStatus.CONTEXT_MISSING)
        val r = report.messages.getOrNull(responseIndex) ?: return result(PairStatus.CONTEXT_MISSING)
        val qt = q.timestampSeconds
        val rt = r.timestampSeconds
        if (report.incompleteIsoTpMessages > 0 || report.errors.isNotEmpty()) return result(PairStatus.CONTEXT_MISSING)
        if (requestIndex >= responseIndex || q.direction != CanTraceDirection.TX ||
            r.direction != CanTraceDirection.RX || q.busChannel.isNullOrBlank() ||
            q.busChannel != r.busChannel || q.extendedId == null || q.extendedId != r.extendedId ||
            q.canId == r.canId || qt == null || rt == null || !qt.isFinite() || !rt.isFinite() ||
            rt <= qt || rt - qt > 10.0 || responseIndex - requestIndex > 10_000)
            return result(PairStatus.CONTEXT_MISSING)
        val maxId = if (q.extendedId == true) 0x1FFFFFFF else 0x7FF
        if (q.canId !in 1..maxId || r.canId !in 1..maxId || q.canId == 0x7DF ||
            (q.canId and 0x1FFF0000) == 0x18DB0000) return result(PairStatus.CONTEXT_MISSING)
        val p = q.payload; val reply = r.payload
        if (p.isEmpty() || reply.isEmpty() || p.any { it !in 0..255 } || reply.any { it !in 0..255 })
            return result(PairStatus.MISMATCH)
        val sid = p[0]
        val referenceRoute=q.extendedId==false && q.canId==0x7E0 && r.canId==0x7E8
        val id = when (sid) {
            0x1A -> when {
                p==listOf(0x1A,0x3B) -> 0x3B
                referenceRoute && p.size == 2 && p[1] in setOf(0x90, 0xC0, 0xC1, 0xC9) -> p[1]
                else -> null
            }
            0x23 -> E39CalibrationReadTrace.request(p)?.address
            0x34,0x36 -> if(referenceRoute && E39BootProgrammingTrace.requestStage(p)!=null) 0 else null
            0x22 -> if (p.size == 3) (p[1] shl 8) or p[2] else null
            0x2E -> if (p.size in 4..67) (p[1] shl 8) or p[2] else null
            0x3B -> if (p.size in 3..66) p[1] else null
            0xAE -> if ((p.size == 2 && p[1] == 0) || (p.size in 3..7 && p[1] != 0)) p[1] else null
            0x20 -> if (p.size == 1) 0 else null
            else -> null
        } ?: return result(PairStatus.UNSUPPORTED)
        var previous: Double = qt
        for (index in requestIndex + 1 until responseIndex) {
            val m = report.messages[index]
            if (m.canId != q.canId && m.canId != r.canId) continue
            if (m.busChannel.isNullOrBlank()) return result(PairStatus.CONTEXT_MISSING)
            if (m.busChannel != q.busChannel) continue
            if (m.extendedId != q.extendedId || m.direction == CanTraceDirection.UNKNOWN)
                return result(PairStatus.CONTEXT_MISSING)
            val t = m.timestampSeconds
            if (t == null || !t.isFinite() || t < previous || t > rt)
                return result(PairStatus.CONTEXT_MISSING)
            previous = t
            if (m.direction != CanTraceDirection.RX || m.canId != r.canId ||
                m.payload != listOf(0x7F, sid, 0x78))
                return result(PairStatus.CONTEXT_MISSING)
        }
        val ms = (rt - qt) * 1000.0
        if (reply.size == 3 && reply[0] == 0x7F && reply[1] == sid && reply[2] != 0)
            return result(if (reply[2] == 0x78) PairStatus.PENDING else PairStatus.NEGATIVE, sid, id, ms)
        val positive = when (sid) {
            0x1A -> when (id) {
                0xC0 -> E39BootProgrammingTrace.bootPart(p,reply)!=null
                0x90, 0xC1, 0xC9 -> GmlanIdentityTrace.decode(p, reply) != null
                else -> reply.size == 3 && reply[0] == 0x5A && reply[1] == id
            }
            0x23 -> E39CalibrationReadTrace.compare(p,reply) != null
            0x34,0x36 -> E39BootProgrammingTrace.observe(p,reply)!=null
            0x22 -> reply.size in 4..67 && reply.take(3) == listOf(0x62,p[1],p[2])
            0x2E -> reply == listOf(0x6E,p[1],p[2])
            0x3B -> reply == listOf(0x7B,p[1])
            0xAE -> reply == listOf(0xEE,p[1])
            0x20 -> reply == listOf(0x60)
            else -> false
        }
        if (!positive) return result(PairStatus.MISMATCH, sid, id, ms)
        val reference = if (q.extendedId == false && q.canId == 0x7E0 && r.canId == 0x7E8 &&
            (sid == 0x1A || sid == 0x22)) E39DidTrace.project(sid, id, reply.drop(p.size)) else null
        val memory = if (sid == 0x23 && q.extendedId == false && q.canId == 0x7E0 && r.canId == 0x7E8)
            E39CalibrationReadTrace.compare(p,reply) else null
        val boot = if(referenceRoute && sid in setOf(0x34,0x36))
            E39BootProgrammingTrace.observe(p,reply) else null
        return result(PairStatus.POSITIVE_SHAPE, sid, id, ms).copy(e39Reference = reference,
            e39CalibrationRead = memory,e39BootProgramming=boot,
            e39BootPart=if(referenceRoute&&sid==0x1A&&id==0xC0) E39BootProgrammingTrace.bootPart(p,reply) else null,
            identityCandidate=if(referenceRoute && sid==0x1A) GmlanIdentityTrace.decode(p,reply) else null)
    }

    enum class ControlCleanupStatus {
        ACTIVATION_UNQUALIFIED, STOP_NOT_OBSERVED, NORMAL_NOT_OBSERVED, RESTORATION_SHAPES_OBSERVED
    }

    /** Offline sequence evidence only. A complete sequence cannot prove
     * causality, actuator movement, vehicle identity or restored physical state. */
    data class ControlCleanupReview(val status: ControlCleanupStatus,
        val stopRequestIndex: Int? = null, val stopReplyIndex: Int? = null,
        val normalRequestIndex: Int? = null, val normalReplyIndex: Int? = null)

    fun reviewControlCleanup(report: CanTraceAnalysisReport, requestIndex: Int,
        responseIndex: Int): ControlCleanupReview {
        val activation = compareSelected(report, requestIndex, responseIndex)
        if (activation.status != PairStatus.POSITIVE_SHAPE || activation.service != 0xAE ||
            activation.identifier == null || activation.identifier == 0)
            return ControlCleanupReview(ControlCleanupStatus.ACTIVATION_UNQUALIFIED)
        val q = report.messages[requestIndex]
        val r = report.messages[responseIndex]
        val start = q.timestampSeconds ?: return ControlCleanupReview(ControlCleanupStatus.ACTIVATION_UNQUALIFIED)
        // Unknown bus/width or an unexpected event on the selected endpoints
        // makes the sequence ambiguous. Unrelated endpoints can interleave.
        fun next(index: Int, expectedDirection: CanTraceDirection, expectedId: Int,
            expectedPayload: List<Int>): Int? {
            val previousTime = report.messages[index].timestampSeconds ?: return null
            for (i in index + 1 until report.messages.size) {
                val m = report.messages[i]
                if (m.canId != q.canId && m.canId != r.canId) continue
                if (m.busChannel.isNullOrBlank()) return null
                if (m.busChannel != q.busChannel) continue
                val time = m.timestampSeconds ?: return null
                if (m.extendedId != q.extendedId || !time.isFinite() || time <= previousTime ||
                    time - start > 10.0 || m.direction != expectedDirection || m.canId != expectedId ||
                    m.payload != expectedPayload) return null
                return i
            }
            return null
        }
        val stop = next(responseIndex, CanTraceDirection.TX, q.canId, listOf(0xAE, 0))
            ?: return ControlCleanupReview(ControlCleanupStatus.STOP_NOT_OBSERVED)
        val stopped = next(stop, CanTraceDirection.RX, r.canId, listOf(0xEE, 0))
            ?: return ControlCleanupReview(ControlCleanupStatus.STOP_NOT_OBSERVED, stop)
        if (compareSelected(report, stop, stopped).status != PairStatus.POSITIVE_SHAPE)
            return ControlCleanupReview(ControlCleanupStatus.STOP_NOT_OBSERVED, stop, stopped)
        val normal = next(stopped, CanTraceDirection.TX, q.canId, listOf(0x20))
            ?: return ControlCleanupReview(ControlCleanupStatus.NORMAL_NOT_OBSERVED, stop, stopped)
        val restored = next(normal, CanTraceDirection.RX, r.canId, listOf(0x60))
            ?: return ControlCleanupReview(ControlCleanupStatus.NORMAL_NOT_OBSERVED, stop, stopped, normal)
        if (compareSelected(report, normal, restored).status != PairStatus.POSITIVE_SHAPE)
            return ControlCleanupReview(ControlCleanupStatus.NORMAL_NOT_OBSERVED, stop, stopped, normal, restored)
        return ControlCleanupReview(ControlCleanupStatus.RESTORATION_SHAPES_OBSERVED,
            stop, stopped, normal, restored)
    }

    /** Transfer bodies may contain firmware or calibration bytes. Hide them in
     * the review UI even when the route, direction or envelope is unrecognized. */
    fun hideTransferPayload(payload:List<Int>):Boolean = payload.firstOrNull()==0x36

    fun inspect(report: CanTraceAnalysisReport): List<Observation> = report.messages.mapNotNull { m ->
        val p = m.payload
        if (p.any { it !in 0..255 }) return@mapNotNull null
        val sid = p.firstOrNull() ?: return@mapNotNull null
        val referenceTx=m.extendedId==false && m.canId==0x7E0 && !m.busChannel.isNullOrBlank()
        val referenceRx=m.extendedId==false && m.canId==0x7E8 && !m.busChannel.isNullOrBlank()
        // Explicit capture direction only; unknown-direction captures remain
        // in the original trace report without a GM request/reply label.
        val kind = when (m.direction) {
            CanTraceDirection.TX -> when (sid) {
                0x1A -> if (p.size == 2) Kind.READ_1A_REQUEST else null
                0x23 -> if (E39CalibrationReadTrace.request(p)!=null) Kind.MEMORY_23_REFERENCE_REQUEST else null
                0x34 -> if(referenceTx && E39BootProgrammingTrace.requestStage(p)!=null) Kind.BOOT_34_REFERENCE_REQUEST else null
                0x36 -> if(referenceTx && E39BootProgrammingTrace.requestStage(p)!=null) Kind.BOOT_36_REFERENCE_TRANSFER else null
                0x22 -> if (p.size == 3) Kind.PARAMETER_22_REQUEST else null
                0x3B -> if (p.size in 3..66) Kind.PARAMETER_3B_REQUEST else null
                0x2E -> if (p.size in 4..67) Kind.PARAMETER_2E_REQUEST else null
                0x20 -> if (p.size == 1) Kind.NORMAL_20_REQUEST else null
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
                sid == 0x63 && E39CalibrationReadTrace.responseField(p)!=null -> Kind.MEMORY_63_REFERENCE_REPLY
                referenceRx && p==listOf(0x74) -> Kind.BOOT_74_REFERENCE_REPLY
                referenceRx && p==listOf(0x76) -> Kind.BOOT_76_REFERENCE_REPLY
                sid == 0x62 && p.size in 4..67 -> Kind.PARAMETER_62_REPLY
                sid == 0x7B && p.size == 2 -> Kind.PARAMETER_7B_ACK
                sid == 0x6E && p.size == 3 -> Kind.PARAMETER_6E_ACK
                sid == 0x60 && p.size == 1 -> Kind.NORMAL_60_ACK
                // +0x40 is only a candidate envelope here; no DTC layout
                // or request/response correlation has been established.
                sid == 0x52 && p.size in 3..131 && p[1] == 1 && p[2] in 0..1 &&
                    (p.size - 3) % 4 == 0 -> Kind.FAILURE_INDEX_REPLY_CANDIDATE
                sid == 0x52 && p.size in 6..4095 && p[1] == 2 -> Kind.FAILURE_RECORD_REPLY_CANDIDATE
                sid == 0xE9 -> Kind.DTC_REPLY_CANDIDATE
                sid == 0xEE -> Kind.CONTROL_EE_REPLY_CANDIDATE
                // A positive response can carry only the echoed subfunction.
                sid == 0x6C && p.size >= 2 -> Kind.DYNAMIC_6C_REPLY_CANDIDATE
                sid == 0x7F && p.size == 3 && (p[1] in setOf(0x1A, 0xA9, 0xAE, 0x2C, 0x12, 0x22, 0x23, 0x3B, 0x2E, 0x20) ||
                    (referenceRx && p[1] in setOf(0x34,0x36))) &&
                    p[2] in 1..255 -> Kind.NEGATIVE_REPLY
                else -> null
            }
            CanTraceDirection.UNKNOWN -> null
        } ?: return@mapNotNull null
        Observation(Endpoint(m.busChannel, m.canId, m.extendedId), m, kind)
    }
}
