package com.camarodiag.gen5.mileageaudit

import com.camarodiag.gen5.domain.model.DiagnosticWireEvidence
import org.junit.Assert.*
import org.junit.Test

class MileageHistoryCodecTest {
    private val vin = "1G1FA1RXXR0123456"

    private fun report(timestamp: Long, displayedKm: Double = 123456.0,
        raw: String = "62123412D680",
        route: MileageAuditEngine.Route = MileageAuditEngine.Route.BCM,
        selectedVin: String = vin): MileageAuditEngine.Exploration {
        val plan = MileageAuditEngine.ExplorePlan(selectedVin, route, listOf(0x1234), displayedKm,
            "Before/after drive", includeFaultHistory = false)
        val reply = raw.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val attempt = MileageAuditEngine.classifyAttempt(0x1234, 1, timestamp, reply)
        val vinHex = selectedVin.toByteArray(Charsets.US_ASCII)
            .joinToString("") { "%02X".format(it.toInt() and 255) }
        val context = listOf(
            MileageAuditEngine.ContextObservation(timestamp, MileageAuditEngine.ContextKind.VIN,
                "22F190", "62F190$vinHex", "POSITIVE", selectedVin),
            MileageAuditEngine.ContextObservation(timestamp + 1, MileageAuditEngine.ContextKind.FINAL_VIN,
                "1A90", "5A90$vinHex", "POSITIVE", selectedVin)
        )
        return MileageAuditEngine.Exploration(plan, timestamp, listOf(attempt), true, null, context)
    }

    @Test fun restoredHistoryRetainsExactExportAndCorrelation() {
        val before = report(1000)
        val after = report(2000, 123466.0, "62123412D6E4")
        assertTrue(before.vinRechecked)
        val original = listOf(before, after)
        val restored = MileageHistoryCodec.decode(vin, MileageHistoryCodec.encode(vin, original))
        assertEquals(original, restored)
        assertEquals(MileageAuditEngine.explorationsCsv(original), MileageAuditEngine.explorationsCsv(restored))
        assertEquals(MileageAuditEngine.explorationsJsonl(original), MileageAuditEngine.explorationsJsonl(restored))
        val expected = MileageAuditEngine.correlateHistory(listOf(before), after)
        assertTrue(expected.isNotEmpty())
        assertEquals(expected, MileageAuditEngine.correlateHistory(restored.dropLast(1), restored.last()))
        assertFalse(restored.first().plan.includeFaultHistory)
    }

    @Test fun rejectedWirePrefixAndOriginalCountSurviveRestoreWithoutDecodedValue() {
        val good = report(1000)
        val text = "é".repeat(DiagnosticWireEvidence.MAX_CHARACTERS) + "TRUNCATED"
        val wire = DiagnosticWireEvidence.capture("ELM", text)
        val raw = good.attempts.single().copy(
            status = MileageAuditEngine.ReplyStatus.INVALID_RESPONSE, wireEvidence = wire)
        val rejected = good.copy(attempts = listOf(raw), completed = false, stopReason = "INVALID_RESPONSE")
        val restored = MileageHistoryCodec.decode(vin,
            MileageHistoryCodec.encode(vin, listOf(rejected))).single()
        val restoredWire = requireNotNull(restored.attempts.single().wireEvidence)
        assertEquals(wire.text, restoredWire.text)
        assertEquals(wire.originalCharacters, restoredWire.originalCharacters)
        assertTrue(restoredWire.truncated)
        assertFalse(restored.vinRechecked)
        assertTrue(restored.capture.observations.isEmpty())
        assertEquals(MileageAuditEngine.explorationsJsonl(listOf(rejected)),
            MileageAuditEngine.explorationsJsonl(listOf(restored)))
    }

    @Test fun historyRejectsOtherVinsAndRetainsOnlyTwelveDistinctPasses() {
        val other = "1G1FA1RXXR0123457"
        var history = emptyList<MileageAuditEngine.Exploration>()
        for (i in 1L..16L) history = MileageHistoryCodec.append(vin, history, report(i))
        assertEquals((5L..16L).toList(), history.map { it.startedAtMs })
        val replacement = report(16, 123457.0)
        history = MileageHistoryCodec.append(vin, history, replacement)
        assertEquals(12, history.size)
        assertEquals(replacement, history.last())
        assertThrows(IllegalArgumentException::class.java) {
            MileageHistoryCodec.append(vin, history, report(17, selectedVin = other))
        }
        assertThrows(IllegalArgumentException::class.java) {
            MileageHistoryCodec.decode(other, MileageHistoryCodec.encode(vin, history))
        }
    }

    @Test fun repeatedVinOnlyProbesDoNotEvictMeasurementBaselines() {
        var history=emptyList<MileageAuditEngine.Exploration>()
        for(i in 1L..12L)history=MileageHistoryCodec.append(vin,history,report(i))
        for(i in 13L..30L) {
            val route=MileageAuditEngine.Route.entries[(i % MileageAuditEngine.Route.entries.size).toInt()]
            val base=report(i,route=route)
            val probe=base.copy(plan=base.plan.copy(dids=emptyList(),displayedKm=0.0,
                includeFaultHistory=false,identityOnly=true),attempts=emptyList())
            assertTrue(probe.vinRechecked)
            history=MileageHistoryCodec.append(vin,history,probe)
        }
        assertEquals(MileageHistoryCodec.MAX_PASSES,history.size)
        assertEquals((1L..12L).toList(),history.filterNot { it.plan.identityOnly }.map { it.startedAtMs })
        val probes=history.filter { it.plan.identityOnly }
        assertEquals(MileageAuditEngine.Route.entries.toSet(),probes.map { it.plan.route }.toSet())
        assertEquals((25L..30L).toList(),probes.map { it.startedAtMs })
        val restored=MileageHistoryCodec.decode(vin,MileageHistoryCodec.encode(vin,history))
        assertEquals(history,restored)
        assertEquals(MileageAuditEngine.explorationsJsonl(history),MileageAuditEngine.explorationsJsonl(restored))
        assertEquals(MileageAuditEngine.explorationsCsv(history),MileageAuditEngine.explorationsCsv(restored))
        val merged=MileageHistoryCodec.merge(vin,history,history.take(12))
        assertEquals(history,merged)
    }

    @Test fun invalidOrTruncatedLocalHistoryNeverYieldsPartialDecodedRecords() {
        val encoded = MileageHistoryCodec.encode(vin, listOf(report(1000)))
        val inputs = listOf(ByteArray(0), encoded.copyOf(10),
            encoded.copyOf(encoded.size - 1), encoded + byteArrayOf(0),
            encoded.copyOf().apply { this[0] = 0 },
            encoded.copyOf().apply { val i=size/2; this[i]=(this[i].toInt() xor 1).toByte() })
        for (bad in inputs) {
            assertTrue(runCatching { MileageHistoryCodec.decode(vin, bad) }.isFailure)
        }
    }

    @Test fun malformedLocalPlanOrOutOfScopeAttemptCannotBePersisted() {
        val valid=report(1000)
        val invalid=valid.copy(plan=valid.plan.copy(dids=listOf(0x1234,0x1234)))
        val foreign=valid.copy(attempts=listOf(valid.attempts.single().copy(did=0x4567)))
        for (row in listOf(invalid,foreign)) {
            assertThrows(IllegalArgumentException::class.java) {
                MileageHistoryCodec.encode(vin,listOf(row))
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            MileageHistoryCodec.encode(vin,listOf(report(2000),valid))
        }
    }

    @Test fun restoreWireEvidenceRejectsInconsistentTruncationMetadata() {
        assertThrows(IllegalArgumentException::class.java) {
            DiagnosticWireEvidence.restore("ELM", "short", 99)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DiagnosticWireEvidence.restore("ELM", "short", 1)
        }
    }
}
