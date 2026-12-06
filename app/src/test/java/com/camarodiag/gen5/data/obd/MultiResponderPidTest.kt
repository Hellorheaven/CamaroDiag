package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MultiResponderPidTest {
    @Test fun discoversMultipleRespondersWithoutBorrowingContinuationPages() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E8 06 41 00 00 10 00 00\r7E9 06 41 00 00 08 00 01"
                "0120" -> "7E8 06 41 20 FF FF FF FF\r7E9 06 41 20 00 00 00 01"
                "0140" -> "7E9 06 41 40 00 00 00 20"
                else -> "NO DATA"
            }
        })
        val result = engine.discoverPidAvailability()
        assertEquals(setOf(0x0C, 0x0D, 0x5B), result.supported)
        assertEquals(0x21, result.firstUnresolvedPid)
        assertTrue(result.attributionIncomplete)
        assertEquals(mapOf("7E8" to setOf(0x0C), "7E9" to setOf(0x0D,0x5B)), result.byResponder)
    }

    @Test fun missingContinuationForOneResponderIsNotCompleteEvidence() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E8 06 41 00 00 10 00 01\r7E9 06 41 00 00 08 00 01"
                "0120" -> "7E9 06 41 20 80 00 00 00"
                else -> "NO DATA"
            }
        })
        val result = engine.discoverPidAvailability()
        assertEquals(setOf(0x0C, 0x0D, 0x21), result.supported)
        assertEquals(0x21, result.firstUnresolvedPid)
    }

    @Test fun trimWidthParsesBothBanksWithoutLosingResponderIdentity() {
        val response = "7E8 04 41 06 80 90\r7E9 03 41 06 A0"
        val observations = CamaroUdsProtocol.parsePidObservations(response, "06")
        assertEquals(2, observations.size)
        assertEquals("7E8", observations[0].responder)
        assertEquals(listOf(0x80,0x90), observations[0].bytes)
        assertEquals("7E9", observations[1].responder)
        assertEquals(listOf(0xA0), observations[1].bytes)
        assertTrue(CamaroUdsProtocol.parsePidObservations(
            "7E8 05 41 06 80 90 FF", "06").isEmpty())
        assertTrue(CamaroUdsProtocol.parsePidObservations(
            "7E8 03 41 0C 0F", "0C").isEmpty())
    }

    @Test fun freezeFrameTrimAllowsExactOneOrTwoBytesForOneEcu() {
        val single=CamaroUdsProtocol.parseFreezeFrameObservations(
            "7E8 04 42 06 00 80",0x06)
        assertEquals(1,single.size)
        assertEquals("7E8",single.single().responder)
        assertEquals(listOf(0x80),single.single().bytes)
        val two=CamaroUdsProtocol.parseFreezeFrameObservations(
            "7E8 05 42 06 00 80 90",0x06)
        assertEquals(listOf(0x80,0x90),two.single().bytes)
        assertTrue(CamaroUdsProtocol.parseFreezeFrameObservations(
            "7E8 06 42 06 00 80 90 A0",0x06).isEmpty())
        assertTrue(CamaroUdsProtocol.parseFreezeFrameObservations(
            "7E8 05 42 06 01 80 90",0x06).isEmpty())
        assertTrue(CamaroUdsProtocol.parseFreezeFrameObservations(
            "7E8 04 42 0C 00 10",0x0C).isEmpty())
    }

    @Test fun unknownPidKeepsRawEvidenceWithoutInventingKnownWidth() {
        // Unknown mode-01 PID width remains raw until a normative definition exists.
        val unknown = CamaroUdsProtocol.parsePidObservations(
            "7E8 03 41 F9 80", "F9")
        assertEquals(1, unknown.size)
        assertEquals("7E8", unknown.single().responder)
        assertEquals(listOf(128), unknown.single().bytes)
        assertTrue(CamaroUdsProtocol.parsePidObservations(
            "7E8 04 41 41 00 01", "41").isEmpty())
        assertEquals(listOf(0,17,1,1),
            CamaroUdsProtocol.parsePidObservations(
                "7E8 06 41 41 00 11 01 01", "41").single().bytes)
        assertEquals(listOf(48),
            CamaroUdsProtocol.parsePidObservations(
                "7E8 03 41 1D 30", "1D").single().bytes)
    }

    @Test fun genericLiveSourceStaysStableAcrossResponseOrderAndMissingReplies() {
        val sources = StableLivePidSources()
        val first = CamaroUdsProtocol.parsePidObservations("7E9 03 41 0D 32", "0D")
        assertEquals("7E9", sources.select(0x0D, first)?.responder)
        val mixed = CamaroUdsProtocol.parsePidObservations(
            "7E8 03 41 0D 99\r7E9 03 41 0D 33", "0D")
        assertEquals(listOf(0x33), sources.select(0x0D, mixed)?.bytes)
        assertNull(sources.select(0x0D, mixed.filter { it.responder == "7E8" }))
        assertNull(sources.select(0x0D, CamaroUdsProtocol.parsePidObservations(
            "7E9 03 41 0D 33\r7E9 03 41 0D 34", "0D")))
        assertEquals("18DAF111", sources.select(0x5B, CamaroUdsProtocol.parsePidObservations(
            "18DAF111 03 41 5B 80", "5B"))?.responder)
        assertNull(CamaroUdsProtocol.parsePidBytes("18DAF111 04 41 5B 80 00", "5B"))
    }
}
