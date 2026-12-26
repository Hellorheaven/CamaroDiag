package com.camarodiag.gen5.data.obd

import com.camarodiag.gen5.data.obd.GmlanTraceReview.Kind
import org.junit.Assert.*
import org.junit.Test

class GmlanTraceReviewTest {
    private fun report(vararg messages: UdsTraceMessage) =
        CanTraceAnalysisReport("synthetic", emptyList(), messages.toList(), emptyList(), emptyList(), emptyList(), 0)
    private fun msg(direction: CanTraceDirection, id: Int, bus: String?, vararg bytes: Int) =
        UdsTraceMessage(0.0, id, direction, bytes.toList(), false, bus)

    @Test fun deviceControlCleanupRequiresOrderedSameEndpointEvidence() {
        val tx=CanTraceDirection.TX
        val rx=CanTraceDirection.RX
        fun event(time:Double,direction:CanTraceDirection,id:Int,vararg payload:Int)=
            msg(direction,id,"1",*payload).copy(timestampSeconds=time)
        val activation=event(1.0,tx,0x241,0xAE,0x12,1)
        val ack=event(1.1,rx,0x641,0xEE,0x12)
        val stop=event(1.2,tx,0x241,0xAE,0)
        val stopped=event(1.3,rx,0x641,0xEE,0)
        val normal=event(1.4,tx,0x241,0x20)
        val restored=event(1.5,rx,0x641,0x60)
        fun review(vararg events:UdsTraceMessage)=GmlanTraceReview.reviewControlCleanup(report(*events),0,1).status
        assertEquals(GmlanTraceReview.ControlCleanupStatus.RESTORATION_SHAPES_OBSERVED,review(activation,ack,stop,stopped,normal,restored))
        assertEquals(GmlanTraceReview.ControlCleanupStatus.STOP_NOT_OBSERVED,review(activation,ack,stop,stopped.copy(busChannel="2"),normal,restored))
        assertEquals(GmlanTraceReview.ControlCleanupStatus.NORMAL_NOT_OBSERVED,review(activation,ack,stop,stopped,normal,restored.copy(canId=0x642)))
        assertEquals(GmlanTraceReview.ControlCleanupStatus.STOP_NOT_OBSERVED,review(activation,ack,
            event(1.15,tx,0x241,0x22,0x12,0x34),stop,stopped,normal,restored))
        assertEquals(GmlanTraceReview.ControlCleanupStatus.NORMAL_NOT_OBSERVED,review(activation,ack,stop,stopped,normal,
            restored.copy(timestampSeconds=12.0)))
        assertEquals(GmlanTraceReview.ControlCleanupStatus.ACTIVATION_UNQUALIFIED,review(activation,ack.copy(payload=listOf(0xEE,0x13))))
    }

    @Test fun failureRecordEnvelopesKeepDirectionAndBoundedShapeWithoutPairing() {
        val t = CanTraceDirection.TX
        val r = CanTraceDirection.RX
        val rows = GmlanTraceReview.inspect(report(
            msg(t, 0x241, "1", 0x12, 1),
            msg(r, 0x641, "2", 0x52, 1, 0),
            msg(t, 0x241, "1", 0x12, 2, 0, 3, 0, 0),
            msg(r, 0x641, "1", 0x52, 2, 0, 4, 0, 0, 1),
            msg(r, 0x641, "1", 0x7F, 0x12, 0x31),
            msg(t, 0x241, "1", 0x12, 1, 0),
            msg(t, 0x241, "1", 0x12, 2, 0, 3, 0),
            msg(r, 0x641, "1", 0x52, 1, 2),
            msg(r, 0x641, "1", 0x52, 1, 0, 1),
            msg(r, 0x641, "1", 0x52, 2, 0, 3, 0),
            msg(r, 0x641, "1", 0x7F, 0x12, 0),
            msg(r, 0x641, "1", 0x12, 1),
            msg(CanTraceDirection.UNKNOWN, 0x641, "1", 0x52, 1, 0)
        ))
        assertEquals(listOf(Kind.FAILURE_INDEX_REQUEST, Kind.FAILURE_INDEX_REPLY_CANDIDATE,
            Kind.FAILURE_RECORD_REQUEST, Kind.FAILURE_RECORD_REPLY_CANDIDATE, Kind.NEGATIVE_REPLY),
            rows.map { it.kind })
        assertEquals("2", rows[1].endpoint.bus)
        assertEquals(listOf(0x52, 2, 0, 4, 0, 0, 1), rows[3].message.payload)
        assertTrue(rows.all { it.historyBody() == null })
    }

    @Test fun preservesRawA9AndCandidateReplyWithoutPairingOrBusInference() {
        val result = GmlanTraceReview.inspect(report(
            msg(CanTraceDirection.TX, 0x241, "1", 0xA9, 0x81, 0x12),
            msg(CanTraceDirection.RX, 0x641, "2", 0xE9, 0x12, 0x34),
            msg(CanTraceDirection.RX, 0x641, "1", 0x7F, 0xA9, 0x78),
            msg(CanTraceDirection.UNKNOWN, 0x641, "1", 0xE9, 0xFF),
            msg(CanTraceDirection.RX, 0x641, "1", 0xA9, 0x81),
            msg(CanTraceDirection.TX, 0x241, "1", 0xE9, 0x81)
        ))
        assertEquals(listOf(Kind.DTC_REQUEST, Kind.DTC_REPLY_CANDIDATE, Kind.NEGATIVE_REPLY),
            result.map { it.kind })
        assertEquals(listOf("1", "2", "1"), result.map { it.endpoint.bus })
        assertEquals(listOf(0xE9, 0x12, 0x34), result[1].message.payload)
        assertTrue(result.all { it.historyBody() == null })
    }

    @Test fun requiresExactCandidateEnvelopeForHistoryBodyAndKeepsAllBytes() {
        val body = IntArray(92) { it }
        val payload = intArrayOf(0x5A, 0x29) + body
        val result = GmlanTraceReview.inspect(report(
            msg(CanTraceDirection.TX, 0x7E0, "1", 0x1A, 0x29),
            msg(CanTraceDirection.RX, 0x7E8, "1", *payload),
            msg(CanTraceDirection.RX, 0x7E8, "2", *payload.copyOf(93)),
            msg(CanTraceDirection.RX, 0x7E8, "1", *(payload + 0)),
            msg(CanTraceDirection.RX, 0x7E8, "1", *(intArrayOf(0x5A,0x90) + body))
        ))
        assertEquals(Kind.READ_1A_REQUEST, result[0].kind)
        assertEquals(Kind.HISTORY_BUFFER_CANDIDATE, result[1].kind)
        assertArrayEquals(body.map(Int::toByte).toByteArray(), result[1].historyBody())
        assertTrue(result.drop(2).all { it.kind == Kind.READ_5A_REPLY && it.historyBody() == null })
        assertEquals(94, result[1].message.payload.size)
    }

    @Test fun onlyOffersOneOtherHistoryFromTheSameObservedEndpoint() {
        val first = intArrayOf(0x5A, 0x29) + IntArray(92) { it }
        val second = intArrayOf(0x5A, 0x29) + IntArray(92) { 255 - it }
        val selected = GmlanTraceReview.inspect(report(
            msg(CanTraceDirection.RX, 0x7E8, "1", *first),
            msg(CanTraceDirection.RX, 0x7E8, "2", *second),
            msg(CanTraceDirection.RX, 0x7E9, "1", *second),
            msg(CanTraceDirection.TX, 0x7E8, "1", 0x1A, 0x29),
            msg(CanTraceDirection.RX, 0x7E8, "1", *second)
        ))
        assertEquals(5, selected.size)
        // A forged detached endpoint must not turn a different bus or
        // responder into a same-endpoint comparison candidate.
        val otherBus=selected[1].copy(endpoint=selected[0].endpoint)
        val otherResponder=selected[2].copy(endpoint=selected[0].endpoint)
        for (forged in listOf(otherBus,otherResponder)) {
            assertNull(forged.historyBody())
            assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(listOf(selected[0],forged),0))
            assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(listOf(forged,selected[0]),0))
        }
        assertArrayEquals(second.drop(2).map(Int::toByte).toByteArray(),
            GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(selected, 0))
        assertArrayEquals(first.drop(2).map(Int::toByte).toByteArray(),
            GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(selected, 4))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(selected, 1))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(selected, 2))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(selected, 3))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(selected, -1))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(selected, 999))

        val ambiguous = GmlanTraceReview.inspect(report(
            msg(CanTraceDirection.RX, 0x7E8, "1", *first),
            msg(CanTraceDirection.RX, 0x7E8, "1", *second),
            msg(CanTraceDirection.RX, 0x7E8, "1", *first)
        ))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(ambiguous, 0))
        // Same CAN ID but unknown width must not match an 11-bit endpoint.
        val unknownWidth = selected[4].copy(endpoint = selected[4].endpoint.copy(extended = null))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(
            listOf(selected[0], unknownWidth), 0))
        val unknownBus = selected[0].copy(endpoint = selected[0].endpoint.copy(bus = null))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(
            listOf(unknownBus, unknownBus.copy(message = selected[4].message)), 0))
        val unknownSourceWidth = selected[0].copy(
            endpoint = selected[0].endpoint.copy(extended = null))
        assertNull(GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(
            listOf(unknownSourceWidth, unknownSourceWidth.copy(message = selected[4].message)), 0))
    }

    @Test fun retainsAeAndCandidateEeAsUnpairedRawMessages() {
        val result = GmlanTraceReview.inspect(report(
            msg(CanTraceDirection.TX, 0x241, "1", 0xAE, 0x01, 0x23),
            msg(CanTraceDirection.RX, 0x641, "2", 0xEE, 0x01, 0x45),
            msg(CanTraceDirection.RX, 0x641, "1", 0x7F, 0xAE, 0x22),
            msg(CanTraceDirection.UNKNOWN, 0x641, "1", 0xEE, 0x01),
            msg(CanTraceDirection.RX, 0x641, "1", 0xAE, 0x01),
            msg(CanTraceDirection.TX, 0x241, "1", 0xAE)
        ))
        assertEquals(listOf(Kind.CONTROL_AE_REQUEST, Kind.CONTROL_EE_REPLY_CANDIDATE, Kind.NEGATIVE_REPLY),
            result.map { it.kind })
        assertEquals(listOf("1", "2", "1"), result.map { it.endpoint.bus })
    }

    @Test fun findsA9InExistingAscImporterWithoutGenericUdsExchange() {
        val trace = listOf(
            "0.000 1 241 Tx d 8 03 A9 81 12 00 00 00 00",
            "0.001 1 641 Rx d 8 03 E9 12 34 00 00 00 00"
        ).joinToString("\n")
        val result = GmlanTraceReview.inspect(CanTraceAnalyzer.analyze(trace, "gm.asc"))
        assertEquals(listOf(Kind.DTC_REQUEST, Kind.DTC_REPLY_CANDIDATE), result.map { it.kind })
    }

    @Test fun dynamicDefinitionEnvelopesRemainUnpairedAndNeverActivateStreaming() {
        val envelopes = GmlanTraceReview.inspect(report(
            msg(CanTraceDirection.TX, 0x241, "1", 0x2C, 0x01, 0xF2, 0x00, 0x03),
            msg(CanTraceDirection.RX, 0x641, "2", 0x6C, 0x01, 0xF2, 0x00),
            msg(CanTraceDirection.RX, 0x641, "1", 0x7F, 0x2C, 0x78),
            msg(CanTraceDirection.TX, 0x241, "1", 0x2C, 0x01),
            msg(CanTraceDirection.RX, 0x641, "1", 0x6C, 0x01),
            msg(CanTraceDirection.UNKNOWN, 0x641, "1", 0x6C, 0x01, 0xF2, 0x00),
            msg(CanTraceDirection.RX, 0x5E8, "1", 0xAA, 0x04)
        ))
        // The inventory retains short, potentially truncated envelopes as raw
        // observations. It never interprets these as successful operations.
        assertEquals(listOf(Kind.DYNAMIC_2C_REQUEST, Kind.DYNAMIC_6C_REPLY_CANDIDATE,
            Kind.NEGATIVE_REPLY, Kind.DYNAMIC_2C_REQUEST,
            Kind.DYNAMIC_6C_REPLY_CANDIDATE), envelopes.map { it.kind })
        assertEquals(listOf("1", "2", "1", "1", "1"), envelopes.map { it.endpoint.bus })
        assertTrue(envelopes.all { it.historyBody() == null })
    }

    @Test fun shortDynamicDefinitionAndResponseAreKeptWithoutDidGuessing() {
        val envelopes = GmlanTraceReview.inspect(report(
            msg(CanTraceDirection.TX, 0x241, "1", 0x2C, 0x03),
            msg(CanTraceDirection.RX, 0x641, "1", 0x6C, 0x03),
            msg(CanTraceDirection.TX, 0x241, "1", 0x2C),
            msg(CanTraceDirection.RX, 0x641, "1", 0x6C),
            msg(CanTraceDirection.RX, 0x641, "1", 0x6C, 0x03, 0xF2, 0x00)
        ))
        assertEquals(listOf(Kind.DYNAMIC_2C_REQUEST,
            Kind.DYNAMIC_6C_REPLY_CANDIDATE, Kind.DYNAMIC_6C_REPLY_CANDIDATE),
            envelopes.map { it.kind })
        assertTrue(envelopes.all { it.historyBody() == null })
    }

    @Test fun dynamicDefinitionServiceNameIsConsistentAcrossRequestReplyAndNegativeResponse() {
        val request = msg(CanTraceDirection.TX, 0x241, "1",
            0x2C, 0x01, 0xF2, 0x00, 0x03)
        val reply = msg(CanTraceDirection.RX, 0x641, "1",
            0x6C, 0x01, 0xF2, 0x00)
        val negative = msg(CanTraceDirection.RX, 0x641, "1",
            0x7F, 0x2C, 0x31)
        assertEquals(0x2C, request.service)
        assertEquals(0x2C, reply.service)
        assertEquals(0x2C, negative.service)
        assertTrue(listOf(request, reply, negative).all {
            it.serviceName == "DynamicallyDefineDataIdentifier"
        })
    }

    @Test fun rawInventoryIncludesNonIsoTpAndSeparatesBusWidthAndDirection() {
        fun frame(n: Int, t: Double?, bus: String?, extended: Boolean?,
                  direction: CanTraceDirection, vararg bytes: Int) =
            CanTraceFrame(n, t, 0x5E8, direction, bytes.toList(), extended, bus)
        val frames = listOf(
            frame(1, 0.000, "1", false, CanTraceDirection.RX, 0xFF, 1),
            frame(2, 0.010, "1", false, CanTraceDirection.RX, 0xFE, 1, 2),
            frame(3, 0.030, "1", false, CanTraceDirection.RX, 0xFD, 1),
            frame(4, 0.031, "2", false, CanTraceDirection.RX, 0xFF),
            frame(5, 0.032, "1", true, CanTraceDirection.RX, 0xFF),
            frame(6, 0.033, "1", false, CanTraceDirection.TX, 0xFF),
            frame(7, null, null, null, CanTraceDirection.UNKNOWN, 0xFF))
        val stats = GmlanTraceReview.rawEndpointInventory(report().copy(frames = frames))
        assertEquals(5, stats.size)
        val raw = stats.first()
        assertEquals(3, raw.frameCount)
        assertEquals(listOf(2, 3), raw.dataLengths)
        assertEquals(3, raw.timestampedFrameCount)
        assertEquals(15.0, requireNotNull(raw.meanIntervalMs), 1e-8)
        assertEquals(10.0, requireNotNull(raw.minIntervalMs), 1e-8)
        assertEquals(20.0, requireNotNull(raw.maxIntervalMs), 1e-8)
        assertTrue(stats.drop(1).all { it.meanIntervalMs == null })
        assertEquals(CanTraceDirection.UNKNOWN, stats.last().direction)
        assertNull(stats.last().endpoint.extended)
    }

    @Test fun rawPciPrefixInventoryIsConservativeAndDoesNotAssumeStreaming() {
        val frames = listOf(
            CanTraceFrame(1, 0.0, 0x5E8, CanTraceDirection.RX, listOf(0xAA, 0x04), false, "1"),
            CanTraceFrame(2, 0.1, 0x5E8, CanTraceDirection.RX, listOf(0xFF, 0x00), false, "1"),
            CanTraceFrame(3, 0.2, 0x5E8, CanTraceDirection.RX, listOf(0x10, 0x0A), false, "1"),
            CanTraceFrame(4, 0.3, 0x5E8, CanTraceDirection.RX, listOf(0x30, 0x00), false, "1"),
            CanTraceFrame(5, 0.4, 0x5E8, CanTraceDirection.RX, emptyList(), false, "1"),
            CanTraceFrame(6, 0.5, 0x5E8, CanTraceDirection.RX, listOf(-1), false, "1"),
            CanTraceFrame(7, 0.6, 0x5E8, CanTraceDirection.TX, listOf(0xAA), false, "1")
        )
        val inventory = GmlanTraceReview.rawEndpointInventory(report().copy(frames = frames))
        assertEquals(2, inventory.size)
        assertEquals(6, inventory.first().frameCount)
        assertEquals(2, inventory.first().outsideIsoTpPciPrefixCount)
        assertEquals(1, inventory.last().outsideIsoTpPciPrefixCount)
        assertEquals(CanTraceDirection.TX, inventory.last().direction)
    }

    @Test fun rawTimingDoesNotGuessMissingOrNonMonotonicTimestamps() {
        fun summarize(vararg times: Double?) = GmlanTraceReview.rawEndpointInventory(
            report().copy(frames = times.mapIndexed { i, t ->
                CanTraceFrame(i + 1, t, 0x123, CanTraceDirection.RX, listOf(0xFF), false, "1")
            })).single()
        for (invalid in listOf(summarize(0.0, null, 0.2), summarize(1.0, 0.5),
            summarize(0.0, Double.NaN), summarize(-Double.MAX_VALUE, Double.MAX_VALUE),
            summarize(0.1))) {
            assertNull(invalid.meanIntervalMs)
            assertNull(invalid.minIntervalMs)
            assertNull(invalid.maxIntervalMs)
        }
        val duplicate = summarize(0.1, 0.1)
        assertEquals(0.0, requireNotNull(duplicate.meanIntervalMs), 0.0)
        assertEquals(2, duplicate.timestampedFrameCount)
        assertEquals(2, summarize(0.0, null, 0.2).timestampedFrameCount)
    }

    @Test fun rawPayloadVariabilitySeparatesLengthsAndNeverInfersParameterNames() {
        fun frame(n: Int, vararg bytes: Int) =
            CanTraceFrame(n, n * 0.01, 0x5E8, CanTraceDirection.RX,
                bytes.toList(), false, "1")
        val group = GmlanTraceReview.rawEndpointInventory(report().copy(frames = listOf(
            frame(1, 0x10, 0x20, 0x30),
            frame(2, 0x10, 0x21, 0x30),
            frame(3, 0x11, 0x20, 0x30),
            frame(4, 0xFF, 0xEE),
            frame(5, 0xFF, 0xEE),
            frame(6, 0xFF, 0xEF)
        ))).single().variabilityByLength
        assertEquals(listOf(2, 3), group.map { it.dataLength })
        assertEquals(listOf(3, 3), group.map { it.frameCount })
        assertEquals(listOf(1), group[0].changedByteOffsets)
        assertEquals(listOf(0, 1), group[1].changedByteOffsets)
        assertEquals(mapOf(1 to 0x01), group[0].changedBitMasksByOffset)
        assertEquals(mapOf(0 to 0x01, 1 to 0x01), group[1].changedBitMasksByOffset)
        // Adjacent valid observations of the same DLC: FF EE -> FF EE -> FF EF
        assertEquals(mapOf(1 to 1), group[0].byteTransitionCountsByOffset)
        // 10 20 30 -> 10 21 30 -> 11 20 30
        assertEquals(mapOf(0 to 1, 1 to 2), group[1].byteTransitionCountsByOffset)
    }

    @Test fun rawBitMaskIsUnionOfObservedChangesWithoutRetainingValues() {
        val frames = listOf(0x00, 0x80, 0x01, 0x80, 0x81).mapIndexed { i, value ->
            CanTraceFrame(i + 1, i / 10.0, 0x123, CanTraceDirection.RX,
                listOf(value, 0x42), false, "1")
        }
        val value = GmlanTraceReview.rawEndpointInventory(report().copy(frames = frames))
            .single().variabilityByLength.single()
        assertEquals(5, value.frameCount)
        assertEquals(listOf(0), value.changedByteOffsets)
        assertEquals(mapOf(0 to 0x81), value.changedBitMasksByOffset)
        assertEquals(mapOf(0 to 4), value.byteTransitionCountsByOffset)
    }

    @Test fun rawPayloadVariabilitySkipsInvalidCanFdLengthsAndInvalidBytes() {
        val frames = listOf(
            CanTraceFrame(1, null, 0x241, CanTraceDirection.RX,
                List(65) { 0xAA }, false, "1"),
            CanTraceFrame(2, null, 0x241, CanTraceDirection.RX,
                listOf(0x10, -1), false, "1"),
            CanTraceFrame(3, null, 0x241, CanTraceDirection.RX,
                listOf(0x10, 0xFF), false, "1")
        )
        val summary = GmlanTraceReview.rawEndpointInventory(report().copy(frames = frames)).single()
        assertEquals(3, summary.frameCount)
        assertEquals(listOf(2, 65), summary.dataLengths)
        assertEquals(listOf(2), summary.variabilityByLength.map { it.dataLength })
        assertEquals(1, summary.variabilityByLength.single().frameCount)
        assertTrue(summary.variabilityByLength.single().changedByteOffsets.isEmpty())
        assertTrue(summary.variabilityByLength.single().byteTransitionCountsByOffset.isEmpty())
    }

    @Test fun comparesSelectedParameterAndControlMessagesWithoutAuthorizingTransmission() {
        val tx=CanTraceDirection.TX
        val rx=CanTraceDirection.RX
        val request=msg(tx,0x241,"1",0x3B,0xA1,1)
        val pending=msg(rx,0x641,"1",0x7F,0x3B,0x78).copy(timestampSeconds=0.1)
        val reply=msg(rx,0x641,"1",0x7B,0xA1).copy(timestampSeconds=0.2)
        val capture=report(request,pending,reply)
        val exact=GmlanTraceReview.compareSelected(capture,0,2)
        assertEquals(GmlanTraceReview.PairStatus.POSITIVE_SHAPE,exact.status)
        assertEquals(0xA1,exact.identifier)
        assertFalse(exact.permitsTransmission)
        assertFalse(exact.causalityVerified)
        assertFalse(exact.vehicleApplicabilityVerified)
        assertEquals(GmlanTraceReview.PairStatus.PENDING,GmlanTraceReview.compareSelected(capture,0,1).status)
        for (invalid in listOf(
            report(request,reply.copy(busChannel="2")),
            report(request,reply.copy(extendedId=null)),
            report(request,reply.copy(timestampSeconds=0.0)),
            report(request,reply.copy(canId=0x241)),
            report(request,request.copy(timestampSeconds=0.1),reply),
            report(request,pending.copy(canId=0x241),reply),
            report(request,reply).copy(incompleteIsoTpMessages=1)
        )) {
            assertEquals(GmlanTraceReview.PairStatus.CONTEXT_MISSING,
                GmlanTraceReview.compareSelected(invalid,0,invalid.messages.lastIndex).status)
        }
        assertEquals(GmlanTraceReview.PairStatus.MISMATCH,GmlanTraceReview.compareSelected(
            report(request,reply.copy(payload=listOf(0x7B,0xA1,1))),0,1).status)
        assertEquals(GmlanTraceReview.PairStatus.NEGATIVE,GmlanTraceReview.compareSelected(
            report(request,reply.copy(payload=listOf(0x7F,0x3B,0x31))),0,1).status)
        assertEquals(listOf(Kind.PARAMETER_3B_REQUEST,Kind.NEGATIVE_REPLY,Kind.PARAMETER_7B_ACK),
            GmlanTraceReview.inspect(capture).map { it.kind })
        val reads=report(msg(tx,0x241,"1",0x22,0x12,0x34),
            reply.copy(payload=listOf(0x62,0x12,0x34,1)))
        assertEquals(GmlanTraceReview.PairStatus.POSITIVE_SHAPE,GmlanTraceReview.compareSelected(reads,0,1).status)
        assertEquals(listOf(Kind.PARAMETER_22_REQUEST,Kind.PARAMETER_62_REPLY),
            GmlanTraceReview.inspect(reads).map { it.kind })
    }

    @Test fun projectsReferenceReadAliasesWithoutInferringPhysicalUnitsOrPermission() {
        val tx=CanTraceDirection.TX
        val rx=CanTraceDirection.RX
        fun compare(q: List<Int>,r: List<Int>,responseId:Int=0x7E8) =
            GmlanTraceReview.compareSelected(report(
                msg(tx,0x7E0,"1",*q.toIntArray()),
                msg(rx,responseId,"1",*r.toIntArray()).copy(timestampSeconds=0.1)
            ),0,1)
        val short=compare(listOf(0x1A,0x3B),listOf(0x5A,0x3B,0x80))
        val long=compare(listOf(0x22,0,0x52),listOf(0x62,0,0x52,0x80))
        assertEquals(GmlanTraceReview.PairStatus.POSITIVE_SHAPE,short.status)
        assertEquals(short.e39Reference,long.e39Reference)
        assertEquals(E39DidTrace.Source.SHARED_RUNTIME,short.e39Reference?.source)
        assertEquals(32768L..33023L,short.e39Reference?.possibleInput)
        assertFalse(short.permitsTransmission)
        assertFalse(short.vehicleApplicabilityVerified)
        assertNull(compare(listOf(0x22,0,0x52),listOf(0x62,0,0x52,0x80),0x7E9).e39Reference)
        assertNull(compare(listOf(0x3B,0x3B,0x80),listOf(0x7B,0x3B)).e39Reference)
        assertNull(compare(listOf(0x1A,0x3B),listOf(0x5A,0x3C,0x80)).e39Reference)
        val malformed=compare(listOf(0x22,0x20,0xA3),listOf(0x62,0x20,0xA3,1,2))
        assertEquals(E39DidTrace.Source.INVALID_REFERENCE,malformed.e39Reference?.source)
        assertNull(malformed.e39Reference?.possibleInput)
    }

    @Test fun referenceProjectionRetainsClippingAndBitfieldLimits() {
        fun project(id:Int,vararg payload:Int)=E39DidTrace.project(0x22,id,payload.toList())
        assertEquals(718L..725L,project(0x20A3,90)?.possibleInput)
        assertEquals(2033L..65535L,project(0x20A3,255)?.possibleInput)
        assertEquals(255L..65535L,project(0x20A2,255)?.possibleInput)
        assertEquals(-32768L..-4993L,project(0x209E,0)?.possibleInput)
        assertEquals(27520L..32767L,project(0x209E,255)?.possibleInput)
        assertEquals(268431360L..4294967295L,project(0x20A0,255,255)?.possibleInput)
        assertEquals(3,project(0x2025,3)?.value)
        assertEquals(E39DidTrace.Source.INVALID_REFERENCE,project(0x2025,4)?.source)
        assertNull(project(0x4D04,1))
    }

    @Test fun calibrationMemoryTraceMatchesOnlyExactLegacyReferenceWindows() {
        val fields = listOf(Triple(201,0x48328,1),Triple(20220,0x48329,1),
            Triple(330,0x29B3E,1),Triple(3145,0x4831E,2),Triple(3146,0x4831C,2),
            Triple(3147,0x48310,4),Triple(3148,0x48314,4))
        for ((editor,address,width) in fields) {
            val a = (3 downTo 0).map { (address ushr (8*it)) and 255 }
            val tx = msg(CanTraceDirection.TX,0x7E0,"1",
                *(listOf(0x23)+a+listOf(0,width)).toIntArray())
            val rx = msg(CanTraceDirection.RX,0x7E8,"1",
                *(listOf(0x63)+a+List(width){255}).toIntArray()).copy(timestampSeconds=0.1)
            val capture = report(tx,rx)
            assertEquals(listOf(Kind.MEMORY_23_REFERENCE_REQUEST,Kind.MEMORY_63_REFERENCE_REPLY),
                GmlanTraceReview.inspect(capture).map { it.kind })
            val pair = GmlanTraceReview.compareSelected(capture,0,1)
            assertEquals(GmlanTraceReview.PairStatus.POSITIVE_SHAPE,pair.status)
            assertNull(pair.identifier) // numeric address is not a DID
            val read = requireNotNull(pair.e39CalibrationRead)
            assertEquals(editor,read.field.editorNumber)
            assertEquals(address,read.field.address)
            assertEquals((1L shl (8*width))-1,read.unsignedRaw)
            assertFalse(read.vehicleApplicabilityVerified)
            assertFalse(read.permitsWriting)
            assertFalse(pair.permitsTransmission)
            assertEquals(GmlanTraceReview.PairStatus.MISMATCH,GmlanTraceReview.compareSelected(
                report(tx,rx.copy(payload=rx.payload.take(4)+listOf(rx.payload[4] xor 1)+rx.payload.drop(5))),0,1).status)
            assertEquals(GmlanTraceReview.PairStatus.MISMATCH,GmlanTraceReview.compareSelected(
                report(tx,rx.copy(payload=rx.payload+1)),0,1).status)
            assertEquals(GmlanTraceReview.PairStatus.UNSUPPORTED,GmlanTraceReview.compareSelected(
                report(tx.copy(payload=tx.payload.dropLast(1)+0),rx),0,1).status)
            assertNull(GmlanTraceReview.compareSelected(report(tx,rx.copy(canId=0x7E9)),0,1).e39CalibrationRead)
            assertEquals(GmlanTraceReview.PairStatus.CONTEXT_MISSING,GmlanTraceReview.compareSelected(
                report(tx,rx.copy(busChannel="2")),0,1).status)
            assertEquals(GmlanTraceReview.PairStatus.NEGATIVE,GmlanTraceReview.compareSelected(
                report(tx,rx.copy(payload=listOf(0x7F,0x23,0x31))),0,1).status)
        }
        // No arbitrary-address or standard ALFI requests are offered as reference candidates.
        assertNull(E39CalibrationReadTrace.request(listOf(0x23,0,0,0,0,0,1)))
        assertNull(E39CalibrationReadTrace.request(listOf(0x23,0x14,0,4,0x83,0x28,1)))
        assertNull(E39CalibrationReadTrace.responseField(listOf(0x63,0,4,0x83,0x28,256)))
    }

    @Test fun bootProgrammingEnvelopesDescribeNumericOverlapWithoutInferringPersistence() {
        val tx=CanTraceDirection.TX
        val rx=CanTraceDirection.RX
        val q=msg(tx,0x7E0,"1",0x36,0,0,4,0x83,0x28,0xAA,0xBB)
        val r=msg(rx,0x7E8,"1",0x76).copy(timestampSeconds=0.2)
        val pending=msg(rx,0x7E8,"1",0x7F,0x36,0x78).copy(timestampSeconds=0.1)
        val capture=report(q,pending,r)
        assertEquals(listOf(Kind.BOOT_36_REFERENCE_TRANSFER,Kind.NEGATIVE_REPLY,Kind.BOOT_76_REFERENCE_REPLY),
            GmlanTraceReview.inspect(capture).map{it.kind})
        val review=GmlanTraceReview.compareSelected(capture,0,2)
        assertEquals(GmlanTraceReview.PairStatus.POSITIVE_SHAPE,review.status)
        assertNull(review.identifier)
        val transfer=requireNotNull(review.e39BootProgramming)
        assertEquals(2,transfer.dataBytes)
        assertEquals(E39BootProgrammingTrace.NumericDestination.CALIBRATION_FILE_POSITION,transfer.numericDestination)
        assertEquals(listOf(201,20220),transfer.overlappingEditorNumbers)
        assertEquals(transfer.overlappingEditorNumbers,transfer.fullyCoveredEditorNumbers)
        assertFalse(transfer.bootIdentityVerified)
        assertFalse(transfer.physicalDestinationVerified)
        assertFalse(transfer.persistenceVerified)
        assertFalse(transfer.parameterSemanticsVerified)
        assertFalse(transfer.permitsWriting)
        assertFalse(review.permitsTransmission)
        val partial=E39BootProgrammingTrace.observe(listOf(0x36,0,0,4,0x83,0x1D,0,0),listOf(0x76))
        assertEquals(setOf(3145,3146),partial?.overlappingEditorNumbers?.toSet())
        assertTrue(requireNotNull(partial).fullyCoveredEditorNumbers.isEmpty())
        assertEquals(GmlanTraceReview.PairStatus.PENDING,GmlanTraceReview.compareSelected(capture,0,1).status)
        for(bad in listOf(
            r.copy(payload=listOf(0x76,1)),
            r.copy(payload=listOf(0x74))
        )) assertEquals(GmlanTraceReview.PairStatus.MISMATCH,GmlanTraceReview.compareSelected(report(q,bad),0,1).status)
        assertEquals(GmlanTraceReview.PairStatus.UNSUPPORTED,
            GmlanTraceReview.compareSelected(report(q,r.copy(canId=0x7E9)),0,1).status)
        assertEquals(GmlanTraceReview.PairStatus.CONTEXT_MISSING,
            GmlanTraceReview.compareSelected(report(q,r.copy(busChannel="2")),0,1).status)
        assertNull(E39BootProgrammingTrace.observe(listOf(0x36,0,255,255,255,255,0,0),listOf(0x76)))
        assertNull(E39BootProgrammingTrace.observe(listOf(0x36,0,0,0,0,0),listOf(0x76)))
        val request34=msg(tx,0x7E0,"1",0x34,0,0,0,0)
        val reply74=r.copy(payload=listOf(0x74))
        val download=GmlanTraceReview.compareSelected(report(request34,reply74),0,1)
        assertEquals(E39BootProgrammingTrace.Stage.DOWNLOAD_REQUEST,download.e39BootProgramming?.stage)
        assertEquals(listOf(Kind.BOOT_34_REFERENCE_REQUEST,Kind.BOOT_74_REFERENCE_REPLY),
            GmlanTraceReview.inspect(report(request34,reply74)).map{it.kind})
        assertNull(download.e39BootProgramming?.dataBytes)
    }

    @Test fun bootPartC0IsDistinctFromOsAndDoesNotProveBootMode() {
        val q=msg(CanTraceDirection.TX,0x7E0,"1",0x1A,0xC0)
        val r=msg(CanTraceDirection.RX,0x7E8,"1",0x5A,0xC0,0,0xC0,0xC0,0xDE).copy(timestampSeconds=0.1)
        val pair=GmlanTraceReview.compareSelected(report(q,r),0,1)
        assertEquals(GmlanTraceReview.PairStatus.POSITIVE_SHAPE,pair.status)
        assertEquals(0xC0,pair.identifier)
        val part=requireNotNull(pair.e39BootPart)
        assertEquals(12632286L,part.partNumber)
        assertTrue(part.matchesReference)
        assertFalse(part.bootStateVerified)
        assertFalse(part.permitsWriting)
        assertFalse(requireNotNull(GmlanTraceReview.compareSelected(
            report(q,r.copy(payload=r.payload.dropLast(1)+0xDF)),0,1).e39BootPart).matchesReference)
        assertEquals(GmlanTraceReview.PairStatus.MISMATCH,GmlanTraceReview.compareSelected(
            report(q,r.copy(payload=r.payload.dropLast(1))),0,1).status)
        assertEquals(GmlanTraceReview.PairStatus.UNSUPPORTED,GmlanTraceReview.compareSelected(
            report(q,r.copy(canId=0x7E9)),0,1).status)
    }

    @Test fun transferBodiesAreHiddenEvenWithoutARecognizedRouteOrValidEnvelope() {
        assertTrue(GmlanTraceReview.hideTransferPayload(listOf(0x36)))
        assertTrue(GmlanTraceReview.hideTransferPayload(listOf(0x36,0xFF,0xAA)))
        assertTrue(GmlanTraceReview.hideTransferPayload(listOf(0x36,0,0,4,0x83,0x28,0xAB)))
        assertFalse(GmlanTraceReview.hideTransferPayload(listOf(0x76)))
        assertFalse(GmlanTraceReview.hideTransferPayload(emptyList()))
    }

    @Test fun malformedByteValuesNeverBecomeGmEnvelopes() {
        assertTrue(GmlanTraceReview.inspect(report(
            msg(CanTraceDirection.TX, 0x241, "1", 0xAE, 256),
            msg(CanTraceDirection.RX, 0x641, "1", 0xE9, -1)
        )).isEmpty())
    }
    @Test fun identificationCandidatesRequireExactEchoShapeAndReferenceRoute() {
        val vin = "2G1FA1E30C9104199".map { it.code }
        fun review(id: Int, data: List<Int>, responseId: Int = 0x7E8) =
            GmlanTraceReview.compareSelected(report(
                msg(CanTraceDirection.TX, 0x7E0, "1", 0x1A, id),
                msg(CanTraceDirection.RX, responseId, "1",
                    *(listOf(0x5A, id) + data).toIntArray()).copy(timestampSeconds = 0.1)
            ), 0, 1)
        val vinResult = review(0x90, vin)
        assertEquals(GmlanTraceReview.PairStatus.POSITIVE_SHAPE, vinResult.status)
        assertEquals("*************4199", vinResult.identityCandidate?.maskedVin)
        assertNull(vinResult.identityCandidate?.osId)
        val os = review(0xC1, listOf(0, 0xC0, 0xC0, 0xDE))
        assertEquals(0x00C0C0DEL, os.identityCandidate?.osId)
        assertEquals(0xC9, review(0xC9, listOf(1, 2, 3, 4)).identityCandidate?.identifier)
        for (invalid in listOf(review(0x90, vin.dropLast(1)), review(0x90, vin.dropLast(1) + 0),
            review(0xC1, listOf(0, 0, 0, 0)), review(0xC9, List(4) { 255 }),
            review(0xC1, listOf(1, 2, 3)))) {
            assertEquals(GmlanTraceReview.PairStatus.MISMATCH, invalid.status)
            assertNull(invalid.identityCandidate)
        }
        assertEquals(GmlanTraceReview.PairStatus.UNSUPPORTED, review(0x90, vin, 0x7E9).status)
    }

    @Test fun identityInventoryKeepsEndpointsAndConflictsSeparate() {
        val rx = CanTraceDirection.RX
        val tx = CanTraceDirection.TX
        val a = "2G1FA1E30C9104199".map { it.code }
        val b = "2G1FA1E31C9104199".map { it.code }
        fun vin(id: Int, bus: String?, value: List<Int>) =
            msg(rx, id, bus, *(listOf(0x5A, 0x90) + value).toIntArray())
        val messages = listOf(vin(0x7E8, "1", a), vin(0x7E8, "1", a), vin(0x7E8, "1", b),
            vin(0x7E8, "2", a), vin(0x7E8, null, a), vin(0x7E8, "1", a).copy(extendedId = null),
            msg(tx, 0x7E8, "1", 0x5A, 0xC1, 1, 2, 3, 4),
            msg(rx, 0x7E8, "1", 0x5A, 0xC1, 1, 2, 3, 4),
            msg(rx, 0x7E8, "1", 0x5A, 0xC9, 0, 0, 0, 0))
        val rows = GmlanIdentityTrace.inventory(messages)
        assertEquals(3, rows.size)
        assertTrue(rows[0].conflicting)
        assertEquals(3, rows[0].observations)
        assertNull(rows[0].candidate)
        assertFalse(rows[1].conflicting)
        assertEquals("*************4199", rows[1].candidate?.maskedVin)
        assertEquals(0x01020304L, rows[2].candidate?.osId)
    }

}
