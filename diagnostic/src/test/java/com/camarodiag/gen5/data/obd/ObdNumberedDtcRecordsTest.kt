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

    @Test fun completeLongApplicationPduCanCoexistWithNumberedDtcBlock() = runBlocking {
        val direct = "430401230456078909AB"
        val combined = "008\n0:430303000100\n$direct\n1:C123"
        val records = requireNotNull(ObdNumberedDtcRecords.parse(combined))
        assertEquals(2,records.size)
        assertTrue(records.all { ObdNumberedDtcRecords.validPositive(it,0x43) })
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,combined))
        val engine = Obd2FeatureEngine(ObdCommandChannel { cmd,_ ->
            if(cmd=="03") combined else "NO DATA"
        })
        assertEquals(setOf("P0300","P0100","U0123","P0123","P0456","P0789","P09AB"),
            engine.readDtcModeEvidence()[3]?.map { it.code }?.toSet())
    }

    @Test fun shortFinalConsecutiveFrameMustNotHideNonzeroTail() {
        for (service in listOf(0x43,0x47,0x4A)) {
            val prefix = "%02X".format(service)
            val first = "7E8 10 08 $prefix 03 03 00 01 00"
            val valid = "$first\n7E8 21 C1 23"
            val zero = "$first\n7E8 21 C1 23 00"
            val bad = "$first\n7E8 21 C1 23 FF"
            val full = "$first\n7E8 21 C1 23 FF FF FF FF FF"
            val expected = listOf(service,3,3,0,1,0,0xC1,0x23)
            for(raw in listOf(valid,zero,full))
                assertEquals(expected,ObdNumberedDtcRecords.parsePhysicalByResponder(raw,service)?.get("7E8"))
            assertNull(ObdNumberedDtcRecords.parsePhysicalByResponder(bad,service)?.get("7E8"))
            val mixed = requireNotNull(ObdNumberedDtcRecords.parsePhysicalByResponder(
                "$bad\n7E9 ${prefix}00",service))
            assertNull(mixed["7E8"])
            assertEquals(listOf(service,0),mixed["7E9"])
        }
    }

    @Test fun finalNegativeResponseInAnotherNumberedRecordIsNotIgnored() {
        val mixed = response + "\r003\r0: 7F0311"
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request, mixed))
        assertTrue(SafeObdRequestPolicy.hasNegativeResponse(request, mixed))
        assertFalse(SafeObdRequestPolicy.hasUnambiguousPositiveResponse(request, mixed))
    }

    @Test fun spacedExtendedHeadersPreserveIndependentDtcAndRefusalEvidence() {
        val raw = "18 DA F1 10 04 43 01 03 00\n18 DA F1 11 02 43 00"
        val rows = requireNotNull(ObdNumberedDtcRecords.parsePhysicalByResponder(raw, 0x43))
        assertEquals(mapOf("18DAF110" to listOf(0x43,1,3,0),
            "18DAF111" to listOf(0x43,0)), rows)
        val mixed = "18 DA F1 10 03 7F 03 11\n18 DA F1 11 02 43 00"
        assertTrue(ObdNumberedDtcRecords.hasPhysicalNegative(mixed,3,"18DAF110"))
        assertFalse(ObdNumberedDtcRecords.hasPhysicalNegative(mixed,3,"18DAF111"))
        assertFalse(ObdNumberedDtcRecords.hasPhysicalHeaders("43 02 18 DA F1 10"))
        val partial = "18 DA F1 10 10 08 43 03 03 00 01 00\n18 DA F1 11 02 43 00"
        val incomplete = requireNotNull(ObdNumberedDtcRecords.parsePhysicalByResponder(partial,0x43))
        assertNull(incomplete["18DAF110"])
        assertEquals(listOf(0x43,0),incomplete["18DAF111"])
    }
}
