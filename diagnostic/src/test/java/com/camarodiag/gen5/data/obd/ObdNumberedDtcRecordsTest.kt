package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ObdNumberedDtcRecordsTest {
    private val response = "008\r0: 430303000100\r1: C123\r002\r0: 4300"
    private val request = requireNotNull(SafeObdRequestPolicy.parse("03"))

    @Test fun completeIndependentNumberedRecordsAreRecognizedByConsoleAndScan() = runBlocking {
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request, response))
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request, response, expectedResponder = "7E8"))
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "03") response else "NO DATA"
        })
        assertEquals(setOf("P0300", "P0100", "U0123"),
            engine.readDtcModeEvidence()[3]?.map { it.code }?.toSet())
    }

    @Test fun malformedNumberedRecordsCannotConfirmPositiveRead() = runBlocking {
        for (bad in listOf(response.replace("1:", "2:"),
            response.replace("C123", "C1"), response.replace("430303", "430403"),
            response.replace("C123", "0000"), response + "\r1: FFFF")) {
            assertFalse(bad, SafeObdRequestPolicy.hasPositiveResponse(request, bad))
            val engine = Obd2FeatureEngine(ObdCommandChannel { _, _ -> bad })
            assertNull(bad, engine.readDtcModeEvidence()[3])
        }
    }

    @Test fun interleavedCompleteShortReplyDoesNotCorruptPermanentDtcBlock() = runBlocking {
        // Anonymized physical-test wire shape: one ECU returns zero DTCs
        // while another returns four via an independently numbered block.
        val first = "00A\n0:4A0400970113\n4A00\n1:11C22228"
        val expected = setOf("P0097", "P0113", "P11C2", "P2228")
        val request = requireNotNull(SafeObdRequestPolicy.parse("0A"))
        for (raw in listOf(first, "4A00\n00A\n0:4A0400970113\n1:11C22228",
            "00A\n0:4A0400970113\n1:11C22228\n4A00")) {
            assertTrue(raw, SafeObdRequestPolicy.hasPositiveResponse(request, raw))
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if(command == "0A") raw else "NO DATA"
            })
            assertEquals(expected, engine.readDtcModeEvidence()[10]?.map { it.code }?.toSet())
        }
        for (bad in listOf(first.substringBeforeLast("\n"), first.replace("1:", "2:"),
            first.replace("4A00", "4A01"), first.replace("4A00", "4A010000"))) {
            assertNull(bad, ObdNumberedDtcRecords.parse(bad))
            assertFalse(bad, SafeObdRequestPolicy.hasPositiveResponse(request, bad))
        }
        val mixed = first.replace("4A00", "7F0A11")
        assertTrue(SafeObdRequestPolicy.hasNegativeResponse(request, mixed))
        assertFalse(SafeObdRequestPolicy.hasUnambiguousPositiveResponse(request, mixed))
    }

    @Test fun finalNegativeResponseInAnotherNumberedRecordIsNotIgnored() {
        val mixed = response + "\r003\r0: 7F0311"
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request, mixed))
        assertTrue(SafeObdRequestPolicy.hasNegativeResponse(request, mixed))
        assertFalse(SafeObdRequestPolicy.hasUnambiguousPositiveResponse(request, mixed))
    }
}
