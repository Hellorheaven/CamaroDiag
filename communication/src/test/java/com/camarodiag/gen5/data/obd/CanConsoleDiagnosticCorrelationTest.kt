package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class CanConsoleDiagnosticCorrelationTest {
    private fun frame(value: String) = requireNotNull(RawCanFrameParser.parse(value))

    @Test fun elevenBitPhysicalSingleFrameDoesNotClaimAnotherEcuOrPid() {
        val request = frame("7E0 02 01 0C")
        val correlation = CanConsoleDiagnosticCorrelation(request)
        assertNull(correlation.accept(frame("7E9 03 41 0C 1A"), 0))
        assertNull(correlation.accept(frame("7E8 03 41 0D 1A"), 1))
        assertArrayEquals(byteArrayOf(0x41, 0x0C, 0x1A),
            correlation.accept(frame("7E8 03 41 0C 1A"), 2))
        assertNull(correlation.accept(frame("7E8 03 41 0C 1B"), 3))
        val visible = CanConsoleRecordParser.parse(
            "7E9 03 41 0C 1A\r\n7E8 03 41 0D 1A\r\n7E8 03 41 0C 1A"
        )
        assertEquals(listOf("RX", "RX", "RX"), visible.map { it.direction })
    }

    @Test fun twentyNineBitPhysicalResponseIsBoundToItsEcu() {
        val correlation = CanConsoleDiagnosticCorrelation(frame("18DA10F1 03 22 F1 90"))
        assertNull(correlation.accept(frame("18DAF111 03 62 F1 90"), 0))
        assertNull(correlation.accept(frame("7E8 03 62 F1 90"), 1))
        assertArrayEquals(byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte()),
            correlation.accept(frame("18DAF110 03 62 F1 90"), 2))
    }

    @Test fun multiframeResponseAcceptsOnlyMatchedInOrderSequence() {
        val correlation = CanConsoleDiagnosticCorrelation(frame("7E0 03 22 F1 90"))
        val first = frame("7E8 10 0A 62 F1 90 31 32 33")
        val other = frame("7E9 21 34 35 36 37")
        val last = frame("7E8 21 34 35 36 37")
        assertNull(correlation.accept(first, 10))
        assertNull(correlation.accept(other, 11))
        assertArrayEquals(
            byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte(), 0x31, 0x32, 0x33, 0x34, 0x35, 0x36, 0x37),
            correlation.accept(last, 12)
        )
        assertEquals(listOf("RX", "RX", "RX"),
            CanConsoleRecordParser.parse(
                "7E8 08 10 0A 62 F1 90 31 32 33\r\n7E9 05 21 34 35 36 37\r\n7E8 05 21 34 35 36 37"
            ).map { it.direction })
    }

    @Test fun incompleteTimeoutOrOutOfSequenceReplyNeverBecomesDiagnosticResult() {
        val request = frame("7E0 03 22 F1 90")
        val first = frame("7E8 10 0A 62 F1 90 31 32 33")
        val last = frame("7E8 21 34 35 36 37")
        val timed = CanConsoleDiagnosticCorrelation(request, timeoutMs = 100)
        assertNull(timed.accept(first, 1))
        assertNull(timed.accept(last, 101))
        val order = CanConsoleDiagnosticCorrelation(request)
        assertNull(order.accept(first, 1))
        assertNull(order.accept(frame("7E8 22 34 35 36 37"), 2))
        assertNull(order.accept(last, 3))
        val malformed = CanConsoleDiagnosticCorrelation(request)
        assertNull(malformed.accept(frame("7E8 10 00 62 F1 90 31 32 33"), 0))
    }

    @Test fun negativeResponseMustMatchServiceAndSession() {
        val correlation = CanConsoleDiagnosticCorrelation(frame("7E0 03 22 F1 90"))
        assertNull(correlation.accept(frame("7E8 03 7F 19 31"), 1))
        assertNull(correlation.accept(frame("7E8 03 7F 22 00"), 1))
        assertArrayEquals(byteArrayOf(0x7F, 0x22, 0x31),
            correlation.accept(frame("7E8 03 7F 22 31"), 2))
        assertNull(correlation.accept(frame("7E8 03 62 F1 90"), 3))
    }

    @Test fun physicalTransportUsesCompleteIsotpPayloadWithoutSuppressingOtherFrames() {
        val request = frame("7E0 03 22 F1 90")
        val batch = "7E9 08 10 0A 62 F1 90 31 32 33\r\n" +
            "7E8 08 10 0A 62 F1 90 31 32 33\r\n" +
            "7E9 05 21 34 35 36 37\r\n" +
            "7E8 05 21 34 35 36 37"
        assertEquals(4, CanConsoleRecordParser.parse(batch).count { it.direction == "RX" })
        assertTrue(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(batch, request))
        assertFalse(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(
            "7E9 08 10 0A 62 F1 90 31 32 33\r\n7E9 05 21 34 35 36 37", request
        ))
        assertFalse(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(
            "7E8 08 10 0A 62 F1 90 31 32 33", request
        ))
    }

    @Test fun functionalBroadcastAcceptsSeparateRespondersButNeverMixesTheirSegments() {
        val functional = frame("7DF 03 22 F1 90")
        val mixed = "7E8 08 10 0A 62 F1 90 31 32 33\r\n" +
            "7E9 05 21 34 35 36 37\r\n" +
            "7E8 05 21 34 35 36 37"
        assertEquals(3, CanConsoleRecordParser.parse(mixed).count { it.direction == "RX" })
        assertTrue(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(mixed, functional))
        assertFalse(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(
            "7E8 08 10 0A 62 F1 90 31 32 33\r\n7E9 05 21 34 35 36 37",
            functional
        ))
        assertTrue(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(
            "7E9 04 03 62 F1 90", functional
        ))
        assertFalse(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(
            "7E9 04 03 62 F1 91", functional
        ))
    }

    @Test fun udsResponsePendingDoesNotCompleteOrHideLaterFinalReply() {
        val request = frame("7E0 03 22 F1 90")
        val correlation = CanConsoleDiagnosticCorrelation(request)
        assertNull(correlation.accept(frame("7E8 03 7F 22 78"), 0))
        assertArrayEquals(byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte()),
            correlation.accept(frame("7E8 03 62 F1 90"), 1))
        assertFalse(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(
            "7E8 04 03 7F 22 78", request
        ))
        assertTrue(CanConsoleAdapterReplyPolicy.hasConfirmedTransmission(
            "7E8 04 03 7F 22 78\r\n7E8 04 03 62 F1 90", request
        ))
    }

    @Test fun udsReadDtcByStatusMaskDoesNotRequireResponseToEchoRequestMask() {
        val correlation = CanConsoleDiagnosticCorrelation(frame("7E0 03 19 02 FF"))
        // UDS 0x19/0x02: 59 02 <statusAvailabilityMask> ... ; this is
        // not an echo of the requested statusMask FF.
        assertNull(correlation.accept(frame("7E9 07 59 02 A5 12 34 56 01"), 1))
        assertNull(correlation.accept(frame("7E8 07 59 01 A5 12 34 56 01"), 2))
        assertArrayEquals(byteArrayOf(0x59, 0x02, 0xA5.toByte(), 0x12, 0x34, 0x56, 0x01),
            correlation.accept(frame("7E8 07 59 02 A5 12 34 56 01"), 3))
    }

    @Test fun uds19UnexpectedExtraRequestParametersCannotClaimAnotherReply() {
        val unsupportedLayout = CanConsoleDiagnosticCorrelation(frame("7E0 04 19 02 FF AA"))
        assertNull(unsupportedLayout.accept(frame("7E8 07 59 02 A5 12 34 56 01"), 1))
        val numberByMask = CanConsoleDiagnosticCorrelation(frame("7E0 03 19 01 FF"))
        assertArrayEquals(byteArrayOf(0x59, 0x01, 0xA5.toByte(), 0x01, 0x00, 0x00),
            numberByMask.accept(frame("7E8 06 59 01 A5 01 00 00"), 2))
        val supportedDtc = CanConsoleDiagnosticCorrelation(frame("7E0 02 19 0A"))
        assertArrayEquals(byteArrayOf(0x59, 0x0A, 0x00),
            supportedDtc.accept(frame("7E8 03 59 0A 00"), 3))
    }

    @Test fun uds19ReadOnlyResponsesRequireCompletePayloadLayouts() {
        val countRequest = frame("7E0 03 19 01 FF")
        val malformedCount = CanConsoleDiagnosticCorrelation(countRequest)
        assertNull(malformedCount.accept(frame("7E8 04 59 01 A5 00"), 10L))
        assertNull(malformedCount.accept(frame("7E8 05 59 01 A5 01 00"), 11L))
        assertArrayEquals(
            byteArrayOf(0x59, 0x01, 0xA5.toByte(), 0x01, 0x00, 0x00),
            malformedCount.accept(frame("7E8 06 59 01 A5 01 00 00"), 12L)
        )

        val listRequest = frame("7E0 03 19 02 FF")
        val list = CanConsoleDiagnosticCorrelation(listRequest)
        assertNull(list.accept(frame("7E8 06 59 02 A5 12 34 56"), 1L))
        assertNull(list.accept(frame("7E8 04 59 02 A5 12"), 2L))
        assertArrayEquals(byteArrayOf(0x59, 0x02, 0xA5.toByte()),
            list.accept(frame("7E8 03 59 02 A5"), 3L))

        val supported = CanConsoleDiagnosticCorrelation(frame("7E0 02 19 0A"))
        assertNull(supported.accept(frame("7E8 04 59 0A A5 12"), 1L))
        assertArrayEquals(byteArrayOf(0x59, 0x0A, 0xA5.toByte()),
            supported.accept(frame("7E8 03 59 0A A5"), 2L))
    }

    @Test fun uds19MultiFrameDtcListOnlyCompletesAtFullRecordBoundary() {
        val valid = CanConsoleDiagnosticCorrelation(frame("7E0 03 19 02 FF"))
        // Two complete 4-byte DTC records: 59 02 A5 + [12 34 56 01]
        // + [78 9A BC 02], total ISO-TP length 11 bytes.
        assertNull(valid.accept(frame("7E8 10 0B 59 02 A5 12 34 56"), 10L))
        assertNull(valid.accept(frame("7E9 21 01 78 9A BC 02"), 11L))
        assertArrayEquals(byteArrayOf(
            0x59, 0x02, 0xA5.toByte(),
            0x12, 0x34, 0x56, 0x01,
            0x78, 0x9A.toByte(), 0xBC.toByte(), 0x02
        ), valid.accept(frame("7E8 21 01 78 9A BC 02"), 12L))

        val truncated = CanConsoleDiagnosticCorrelation(frame("7E0 03 19 02 FF"))
        // Claims 10 bytes: last DTC missing its status byte.
        assertNull(truncated.accept(frame("7E8 10 0A 59 02 A5 12 34 56"), 20L))
        assertNull(truncated.accept(frame("7E8 21 01 78 9A BC"), 21L))
    }

    @Test fun explicitCorrelationResetClearsCompletedAndPartialIsoTpState() {
        val request = frame("7E0 03 22 F1 90")
        val correlation = CanConsoleDiagnosticCorrelation(request)
        assertArrayEquals(byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte()),
            correlation.accept(frame("7E8 03 62 F1 90"), 1L))
        assertNull(correlation.accept(frame("7E8 03 62 F1 90"), 2L))
        correlation.reset()
        assertArrayEquals(byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte()),
            correlation.accept(frame("7E8 03 62 F1 90"), 3L))

        correlation.reset()
        assertNull(correlation.accept(frame("7E8 10 0A 62 F1 90 31 32 33"), 4L))
        correlation.reset()
        assertNull(correlation.accept(frame("7E8 21 34 35 36 37"), 5L))
    }

    @Test fun readDataByIdentifierStillRequiresExactDidEcho() {
        val correlation = CanConsoleDiagnosticCorrelation(frame("7E0 03 22 F1 90"))
        assertNull(correlation.accept(frame("7E8 04 62 F1 91 01"), 1))
        assertArrayEquals(byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte(), 0x01),
            correlation.accept(frame("7E8 04 62 F1 90 01"), 2))
    }

    @Test fun writeAcknowledgementsEchoOnlyTheExactIdentifier() {
        val uds = CanConsoleDiagnosticCorrelation(frame("7E0 05 2E 12 34 00 01"))
        assertNull(uds.accept(frame("7E8 03 6E 12 35"), 1))
        assertNull(uds.accept(frame("7E8 04 6E 12 34 01"), 2))
        assertArrayEquals(byteArrayOf(0x6E, 0x12, 0x34),
            uds.accept(frame("7E8 03 6E 12 34"), 3))

        val gm = CanConsoleDiagnosticCorrelation(frame("7E0 03 3B A1 01"))
        assertNull(gm.accept(frame("7E9 02 7B A1"), 1))
        assertNull(gm.accept(frame("7E8 02 7B A2"), 2))
        assertNull(gm.accept(frame("7E8 03 7B A1 01"), 3))
        assertArrayEquals(byteArrayOf(0x7B, 0xA1.toByte()),
            gm.accept(frame("7E8 02 7B A1"), 4))
    }

    @Test fun routineControlMatchesIdentifierWithoutRequiringOptionEcho() {
        val correlation = CanConsoleDiagnosticCorrelation(frame("7E0 05 31 01 12 34 55"))
        assertNull(correlation.accept(frame("7E8 05 71 02 12 34 99"), 1))
        assertNull(correlation.accept(frame("7E8 05 71 01 12 35 99"), 2))
        assertNull(correlation.accept(frame("7E8 03 71 01 12"), 3))
        assertArrayEquals(byteArrayOf(0x71, 0x01, 0x12, 0x34, 0x99.toByte()),
            correlation.accept(frame("7E8 05 71 01 12 34 99"), 4))
        val malformed = CanConsoleDiagnosticCorrelation(frame("7E0 01 31"))
        assertNull(malformed.accept(frame("7E8 04 71 01 12 34"), 1))
    }

    @Test fun malformedWriteRequestCannotAcquireAcknowledgement() {
        val uds = CanConsoleDiagnosticCorrelation(frame("7E0 01 2E"))
        assertNull(uds.accept(frame("7E8 03 6E 12 34"), 1))
        val gm = CanConsoleDiagnosticCorrelation(frame("7E0 02 3B A1"))
        assertNull(gm.accept(frame("7E8 02 7B A1"), 1))
    }

    @Test fun unknownOrFunctionalPhysicalContextCannotAcquireOtherEcu() {
        for (request in listOf("7DF 02 01 0C", "123 02 01 0C", "18DAF110 03 22 F1 90")) {
            try {
                CanConsoleDiagnosticCorrelation(frame(request))
                fail("Must reject non-physical or unknown request: $request")
            } catch (_: IllegalArgumentException) {
                // Expected: no selected physical ECU.
            }
        }
    }
}
