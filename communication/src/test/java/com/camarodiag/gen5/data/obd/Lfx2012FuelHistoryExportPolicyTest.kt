package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Test

class Lfx2012FuelHistoryExportPolicyTest {
    private val vin = "2G1FA1E30C9104199"
    private val source = Lfx2012FuelReadOnly.Source.ELM

    private fun sample(time: Long, verified: Boolean = true): Lfx2012FuelSessionHistory.Sample {
        val responder = if (verified) "7E8" else null
        val identity = Lfx2012FuelSessionHistory.SessionIdentity(vin, "fixture", source, responder)
        val readings = Lfx2012FuelReadOnly.PIDS.map {
            Lfx2012FuelReadOnly.Reading(it, Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE)
        }
        return Lfx2012FuelSessionHistory.Sample(identity,
            Lfx2012FuelReadOnly.Snapshot(source, time, readings, if (verified) vin else null, responder))
    }

    @Test fun exportDecisionsExplainWhyPublicationIsBlocked() {
        val policy = Lfx2012FuelHistoryExportPolicy
        val ready = listOf(sample(1))
        val unverified = listOf(sample(1, false))
        val invalid = listOf(sample(2), sample(1))
        assertEquals(Lfx2012FuelHistoryExportPolicy.Decision.READY, policy.evaluate(ready, ready, false))
        assertEquals(Lfx2012FuelHistoryExportPolicy.Decision.READING, policy.evaluate(ready, ready, true))
        assertEquals(Lfx2012FuelHistoryExportPolicy.Decision.EMPTY, policy.evaluate(emptyList(), emptyList(), false))
        assertEquals(Lfx2012FuelHistoryExportPolicy.Decision.UNVERIFIED, policy.evaluate(unverified, unverified, false))
        assertEquals(Lfx2012FuelHistoryExportPolicy.Decision.CHANGED, policy.evaluate(ready, listOf(sample(2)), false))
        assertEquals(Lfx2012FuelHistoryExportPolicy.Decision.INVALID, policy.evaluate(invalid, invalid, false))
    }
}
