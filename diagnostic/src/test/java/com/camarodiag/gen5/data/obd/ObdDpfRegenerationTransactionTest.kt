package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdDpfRegenerationTransactionTest {
    private val scope = ObdDpfRegenerationTransaction.Scope("1G1FA1RXXR0123456", "7E8", false)
    private val baseline = ObdMode08Definition.DpfAssessment(
        "ADVERTISED",4,"NOT_IN_PROGRESS","ACTIVE",0,800.0)
    private fun preflight(s: ObdDpfRegenerationTransaction.Scope = scope) =
        ObdDpfRegenerationTransaction.SimulatedPreflight(
            s,baseline,100,200,true,true,true,true,true)

    @Test fun oneShotWithPendingAckAndObservedTransitions() {
        val t = ObdDpfRegenerationTransaction(scope,300,500)
        val q = t.begin(preflight(),150)!!
        assertArrayEquals(byteArrayOf(8,2),q)
        assertTrue(t.attempted)
        assertNull(t.begin(preflight(),151))
        t.observeReply(scope,q,byteArrayOf(0x7f,8,0x78),160)
        assertEquals(ObdDpfRegenerationTransaction.Phase.RESPONSE_PENDING,t.phase)
        assertNull(t.begin(preflight(),170))
        t.observeReply(scope,q,byteArrayOf(0x48,2),180)
        assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED,t.phase)
        t.observeReadback(scope,baseline,190)
        assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED,t.phase)
        t.observeReadback(scope,baseline.copy(regeneration="IN_PROGRESS"),310)
        assertEquals(ObdDpfRegenerationTransaction.Phase.REGENERATION_OBSERVED,t.phase)
        t.observeReadback(scope,baseline,400)
        assertEquals(ObdDpfRegenerationTransaction.Phase.RETURN_TO_INACTIVE_OBSERVED,t.phase)
        assertFalse(t.completionVerified)
        assertFalse(t.physicalExecutionAuthorized)
        assertFalse(t.retryAllowed)
        assertNull(t.begin(preflight(),150))
    }

    @Test fun prerequisitesAreRequiredBeforeAnySimulatedDispatch() {
        val p = preflight()
        for (invalid in listOf(
            p.copy(scope=scope.copy(responder="7E9")),
            p.copy(profileConditionsMet=false),
            p.copy(stopProcedureKnown=false),
            p.copy(consent=false),
            p.copy(baselinePersisted=false),
            p.copy(intentPersisted=false),
            p.copy(capturedAtMs=151),
            p.copy(validUntilMs=150),
            p.copy(baseline=baseline.copy(support="NOT_ADVERTISED")),
            p.copy(baseline=baseline.copy(regeneration="IN_PROGRESS")),
            p.copy(baseline=baseline.copy(fuelType=null)),
            p.copy(baseline=baseline.copy(speedKmh=null)),
            p.copy(baseline=baseline.copy(rpm=null))
        )) {
            val t=ObdDpfRegenerationTransaction(scope,300,500)
            assertNull(t.begin(invalid,150))
            assertFalse(t.attempted)
            assertEquals(ObdDpfRegenerationTransaction.Phase.NOT_TESTED,t.phase)
        }
        assertNull(ObdDpfRegenerationTransaction(scope,150,500).begin(p,150))
    }

    @Test fun simulationRejectsInvalidAddressesAndEngineeringValues() {
        for (responder in listOf("", "7DF", "7E0", "7F0", "18DAF1F1", "18DAF1FE",
            "18DAF1FF", "18DB33F1", "100", "UNKNOWN")) {
            assertThrows(IllegalArgumentException::class.java) { scope.copy(responder=responder) }
        }
        for (responder in listOf("00","F1","FF","7E8"))
            assertThrows(IllegalArgumentException::class.java) { scope.copy(responder=responder,legacy=true) }
        for (responder in listOf("7E8","7EF","18DAF110","18DAF1A2"))
            assertEquals(responder,scope.copy(responder=responder).responder)
        for (b in listOf(baseline.copy(fuelType=0),baseline.copy(fuelType=0x18),baseline.copy(fuelType=0xFF),baseline.copy(fuelType=256),
            baseline.copy(speedKmh=-1),baseline.copy(speedKmh=256),
            baseline.copy(rpm=Double.NaN),baseline.copy(rpm=Double.POSITIVE_INFINITY),
            baseline.copy(rpm=-1.0),baseline.copy(rpm=16384.0))) {
            val t=ObdDpfRegenerationTransaction(scope,300,500)
            assertNull(t.begin(preflight().copy(baseline=b),150))
            assertFalse(t.attempted)
            val q=t.begin(preflight(),150)!!
            t.observeReply(scope,q,byteArrayOf(0x48,2),160)
            t.observeReadback(scope,b.copy(regeneration="IN_PROGRESS"),170)
            assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED_READBACK_UNCERTAIN,t.phase)
            assertFalse(t.completionVerified)
            assertFalse(t.retryAllowed)
        }
    }

    @Test fun refusalTimeoutMalformedAndForeignRepliesNeverRetry() {
        for ((response,expected) in listOf(
            byteArrayOf(0x7f,8,0x22) to ObdDpfRegenerationTransaction.Phase.REFUSED,
            byteArrayOf(0x48,3) to ObdDpfRegenerationTransaction.Phase.UNCERTAIN,
            byteArrayOf(0x48,2,0) to ObdDpfRegenerationTransaction.Phase.UNCERTAIN
        )) {
            val t=ObdDpfRegenerationTransaction(scope,300,500)
            val q=t.begin(preflight(),150)!!
            t.observeReply(scope,q,response,160)
            assertEquals(expected,t.phase)
            assertNull(t.begin(preflight(),170))
        }
        val foreign=ObdDpfRegenerationTransaction(scope,300,500)
        val q=foreign.begin(preflight(),150)!!
        foreign.observeReply(scope.copy(responder="7E9"),q,byteArrayOf(0x48,2),160)
        assertEquals(ObdDpfRegenerationTransaction.Phase.UNCERTAIN,foreign.phase)
        val late=ObdDpfRegenerationTransaction(scope,300,500)
        val sent=late.begin(preflight(),150)!!
        late.observeReply(scope,sent,byteArrayOf(0x7f,8,0x78),160)
        late.observeReply(scope,sent,byteArrayOf(0x48,2),300)
        assertEquals(ObdDpfRegenerationTransaction.Phase.UNCERTAIN,late.phase)
        assertNull(late.begin(preflight(),170))
    }

    @Test fun legacyContractAndInterruptedReadbackStayDistinct() {
        val legacy=scope.copy(responder="10",legacy=true)
        val t=ObdDpfRegenerationTransaction(legacy,300,500)
        val q=t.begin(preflight(legacy),150)!!
        assertArrayEquals(byteArrayOf(8,2,0,0,0,0,0),q)
        t.observeReply(legacy,q,byteArrayOf(0x48,2,0,0,0,0,0),160)
        assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED,t.phase)
        t.interrupt("TRANSPORT_LOST")
        assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED_READBACK_UNCERTAIN,t.phase)
        assertFalse(t.completionVerified)
        assertNull(t.begin(preflight(legacy),170))
    }

    @Test fun silentWindowsExpireWithoutRetryOrCompletion() {
        for (pending in listOf(false,true)) {
            val t=ObdDpfRegenerationTransaction(scope,300,500)
            val q=t.begin(preflight(),150)!!
            if(pending)t.observeReply(scope,q,byteArrayOf(0x7f,8,0x78),160)
            t.advanceTime(300)
            assertEquals(ObdDpfRegenerationTransaction.Phase.UNCERTAIN,t.phase)
            assertEquals("RESPONSE_DEADLINE_EXPIRED",t.reason)
            t.observeReply(scope,q,byteArrayOf(0x48,2),301)
            assertFalse(t.retryAllowed)
        }
        for (tick in listOf(false,true)) {
            val t=ObdDpfRegenerationTransaction(scope,300,500)
            val q=t.begin(preflight(),150)!!
            t.observeReply(scope,q,byteArrayOf(0x48,2),160)
            if(tick)t.advanceTime(500)
            else t.observeReadback(scope,baseline.copy(regeneration="IN_PROGRESS"),500)
            assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED_READBACK_UNCERTAIN,t.phase)
            assertFalse(t.completionVerified)
        }
        val t=ObdDpfRegenerationTransaction(scope,300,500)
        t.begin(preflight(),150)
        t.advanceTime(149)
        assertEquals("CLOCK_REGRESSION",t.reason)
    }

    @Test fun clockTickDoesNotConsumeEvidenceTimestamp() {
        val t=ObdDpfRegenerationTransaction(scope,300,500)
        val q=t.begin(preflight(),150)!!
        t.observeReply(scope,q,byteArrayOf(0x48,2),160)
        t.advanceTime(310)
        t.observeReadback(scope,baseline.copy(regeneration="IN_PROGRESS"),310)
        assertEquals(ObdDpfRegenerationTransaction.Phase.REGENERATION_OBSERVED,t.phase)
        t.advanceTime(500)
        assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED_READBACK_UNCERTAIN,t.phase)
        assertEquals("READBACK_DEADLINE_EXPIRED",t.reason)
        val duplicate=ObdDpfRegenerationTransaction(scope,300,500)
        val dq=duplicate.begin(preflight(),150)!!
        duplicate.observeReply(scope,dq,byteArrayOf(0x48,2),160)
        duplicate.observeReadback(scope,baseline,170)
        duplicate.observeReadback(scope,baseline.copy(regeneration="IN_PROGRESS"),170)
        assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED_READBACK_UNCERTAIN,duplicate.phase)
    }

    @Test fun changedFuelOrSourceCannotEstablishReadback() {
        val t=ObdDpfRegenerationTransaction(scope,300,500)
        val q=t.begin(preflight(),150)!!
        t.observeReply(scope,q,byteArrayOf(0x48,2),160)
        t.observeReadback(scope,baseline.copy(fuelType=1,regeneration="IN_PROGRESS"),170)
        assertEquals(ObdDpfRegenerationTransaction.Phase.ACKNOWLEDGED_READBACK_UNCERTAIN,t.phase)
        assertFalse(t.completionVerified)
    }
}
