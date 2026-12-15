package com.camarodiag.gen5.data.obd

import com.camarodiag.gen5.data.obd.CanTraceControlEvidence.Outcome
import org.junit.Assert.*
import org.junit.Test

class CanTraceControlEvidenceTest {
    private fun review(vararg lines: String) =
        CanTraceControlEvidence.inspect(CanTraceAnalyzer.analyze(lines.joinToString("\n"), "synthetic.asc"))

    @Test fun distinguishesTwoControlsOfSameDidAndTheirReturnRequest() {
        val result = review(
            "0.000 1 7E0 Tx d 8 05 2F F0 01 03 11 00 00",
            "0.001 1 7E0 Tx d 8 04 2F F0 01 00 00 00 00",
            "0.002 1 7E8 Rx d 8 04 6F F0 01 00 00 00 00",
            "0.003 1 7E8 Rx d 8 05 6F F0 01 03 22 00 00"
        )
        assertEquals(2, result.size)
        assertTrue(result.all { it.outcome == Outcome.ECHO_OBSERVED })
        assertEquals(3, result[0].operation)
        assertFalse(result[0].restorationRequested)
        assertEquals(0, result[1].operation)
        assertTrue(result[1].restorationRequested)
        assertEquals(listOf(0x6F, 0xF0, 0x01, 0x00), result[1].responses.single().payload)
    }

    @Test fun retainsNegativePendingAndUnansweredSeparately() {
        val result = review(
            "0.000 1 7E0 Tx d 8 04 31 01 F0 01 00 00 00",
            "0.001 1 7E8 Rx d 8 03 7F 31 78 00 00 00 00",
            "0.002 1 7E8 Rx d 8 03 7F 31 22 00 00 00 00",
            "0.003 1 7E1 Tx d 8 04 31 02 F0 02 00 00 00",
            "0.004 1 7E9 Rx d 8 03 7F 31 78 00 00 00 00",
            "0.005 1 7E2 Tx d 8 04 31 03 F0 03 00 00 00"
        )
        assertEquals(listOf(Outcome.NEGATIVE, Outcome.PENDING, Outcome.UNANSWERED), result.map { it.outcome })
        assertTrue(result[1].restorationRequested)
        assertEquals(2, result[0].responses.size)
    }

    @Test fun rejectsWrongEchoWrongBusAndIncompleteRequests() {
        val result = review(
            "0.000 1 7E0 Tx d 8 04 2F F0 01 00 00 00 00",
            "0.001 1 7E8 Rx d 8 04 6F F0 01 03 00 00 00",
            "0.002 2 7E8 Rx d 8 04 6F F0 01 00 00 00 00",
            "0.003 1 7E1 Tx d 8 02 31 01 00 00 00 00 00",
            "0.004 1 7E9 Rx d 8 02 71 01 00 00 00 00 00"
        )
        assertEquals(listOf(Outcome.UNANSWERED, Outcome.UNQUALIFIED), result.map { it.outcome })
        assertTrue(result.all { it.responses.isEmpty() })
    }

    @Test fun doesNotQualifyFunctionalAddressingOrUnknownOemControl() {
        val result = review(
            "0.000 1 7DF Tx d 8 04 31 01 F0 01 00 00 00",
            "0.001 1 7E8 Rx d 8 04 71 01 F0 01 00 00 00",
            "0.002 1 7E1 Tx d 8 04 2F F0 02 99 00 00 00",
            "0.003 1 7E9 Rx d 8 04 6F F0 02 99 00 00 00"
        )
        assertEquals(2, result.size)
        assertTrue(result.all { it.outcome == Outcome.UNQUALIFIED })
    }
}
