package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class AutoCanFrameEvidenceTest {
    @Test fun onlyAdmittedClassicalProfilesAreTriedWithNegotiatedFirst() = kotlinx.coroutines.runBlocking {
        val candidates=AutoCanProbePolicy.candidates(8,setOf(6,7,8,63))
        assertEquals(listOf(8,6,7),candidates.map { it.protocol })
        val result=AutoCanProbePolicy.detect(candidates,{setOf(6,8)},{}) { candidate ->
            AutoCanProbePolicy.Observation(candidate,candidate.protocol==6,true,false,false,
                if(candidate.protocol==6)"CAN ID=7E8 DLC=1 DATA=00" else null)
        }
        assertEquals(6,result.selected?.protocol)
        assertEquals(listOf(8,6),result.observations.map { it.candidate.protocol })
    }

    @Test fun acknowledgmentsWrongWidthAndUnknownDlcDoNotSelectAProfile() = kotlinx.coroutines.runBlocking {
        val candidates=AutoCanProbePolicy.candidates(7,setOf(6,7,9))
        val result=AutoCanProbePolicy.detect(candidates,{setOf(6,7,9)},{}) { candidate ->
            when(candidate.protocol){
                7 -> AutoCanProbePolicy.Observation(candidate,true,true,false,false,"CAN ID=7E8 DLC=1 DATA=00")
                6 -> AutoCanProbePolicy.Observation(candidate,true,false,false,false,"CAN ID=7E8 DLC=1 DATA=00")
                else -> AutoCanProbePolicy.Observation(candidate,true,true,false,false)
            }
        }
        assertNull(result.selected)
        assertEquals(3,result.observations.size)
        assertTrue(result.exhaustiveFailure)
    }

    @Test fun definitiveRefusalStopsProbeAndCancellationDoesNotBecomeExhaustion() = kotlinx.coroutines.runBlocking {
        val candidates=AutoCanProbePolicy.candidates(null,setOf(6,7))
        val result=AutoCanProbePolicy.detect(candidates,{setOf(6,7)},{}) { candidate ->
            AutoCanProbePolicy.Observation(candidate,false,true,true,true)
        }
        assertNull(result.selected)
        assertEquals(listOf(6),result.observations.map { it.candidate.protocol })
        assertFalse(result.exhaustiveFailure)
        var tried=0
        try {
            AutoCanProbePolicy.detect(candidates,{setOf(6,7)},{}) {
                tried++
                throw kotlinx.coroutines.CancellationException("fixture")
            }
            fail("Cancellation must escape the detector")
        } catch (_:kotlinx.coroutines.CancellationException) { assertEquals(1,tried) }
    }

    @Test fun definitiveRefusalIsNotExhaustionEvenForLastAdmittedProfile() = kotlinx.coroutines.runBlocking {
        for (admitted in listOf(setOf(6),setOf(6,7))) {
            val candidates=AutoCanProbePolicy.candidates(null,admitted)
            val result=AutoCanProbePolicy.detect(candidates,{admitted},{}) { candidate ->
                val refused=candidate.protocol==admitted.maxOrNull()
                AutoCanProbePolicy.Observation(candidate,false,true,refused,refused)
            }
            assertNull(result.selected)
            assertEquals(candidates,result.observations.map { it.candidate })
            assertFalse(result.exhaustiveFailure)
        }
    }

    @Test fun requiresExpectedIdentifierWidthAndRange() {
        assertTrue(isMatchingAutoCanFrame("RX", true, "CAN ID=7E8 DLC=1 DATA=00", false))
        assertTrue(isMatchingAutoCanFrame("RX", true, "CAN ID=18DAF110 DLC=1 DATA=00", true))
        assertFalse(isMatchingAutoCanFrame("RX", true, "CAN ID=18DAF110 DLC=1 DATA=00", false))
        assertFalse(isMatchingAutoCanFrame("RX", true, "CAN ID=7E8 DLC=1 DATA=00", true))
        assertFalse(isMatchingAutoCanFrame("RX", true, "CAN ID=800 DLC=1 DATA=00", false))
        assertFalse(isMatchingAutoCanFrame("RX", true, "CAN ID=FFFFFFFF DLC=1 DATA=00", true))
    }
    @Test fun rejectsAdapterMessagesAndUnsuccessfulRecords() {
        assertFalse(isMatchingAutoCanFrame("SYSTEM", true, "CAN ID=7E8 DLC=1 DATA=00", false))
        assertFalse(isMatchingAutoCanFrame("RX", false, "CAN ID=7E8 DLC=1 DATA=00", false))
        assertFalse(isMatchingAutoCanFrame("RX", true, "OK", false))
    }

    @Test fun rejectsIncompleteOrInconsistentClassicalFrameEvidence() {
        for (invalid in listOf(
            "CAN ID=7E8",
            "CAN ID=+01 DLC=1 DATA=00",
            "CAN ID=7E8 DLC=9 DATA=00",
            "CAN ID=7E8 DLC=2 DATA=00",
            "CAN ID=7E8 DLC=1 DATA=00 FF",
            "CAN ID=7E8 DLC=0 DATA=00",
            "CAN ID=7E8 DLC=1 DATA=(empty)",
            "CAN ID=7E8 DLC=1 DATA=GG",
            "CAN ID=7E8 DLC=1 DATA=00 ERROR"
        )) assertFalse(invalid, isMatchingAutoCanFrame("RX", true, invalid, false))
        assertTrue(isMatchingAutoCanFrame("RX", true, "CAN ID=000 DLC=0 DATA=(empty)", false))
        assertTrue(isMatchingAutoCanFrame("RX", true, "CAN ID=1FFFFFFF DLC=8 DATA=01 02 03 04 05 06 07 FF", true))
    }

    @Test fun withdrawnAdmissionCannotSelectAProfileAfterProbe() = kotlinx.coroutines.runBlocking {
        var admitted = setOf(6,7)
        val candidates = AutoCanProbePolicy.candidates(null,admitted)
        val result = AutoCanProbePolicy.detect(candidates,{admitted},{}) { candidate ->
            if(candidate.protocol==6) admitted=setOf(7)
            AutoCanProbePolicy.Observation(candidate,true,true,false,false,
                if(candidate.extended) "CAN ID=18DAF110 DLC=1 DATA=00" else "CAN ID=7E8 DLC=1 DATA=00")
        }
        assertEquals(7,result.selected?.protocol)
        assertEquals(listOf(6,7),result.observations.map { it.candidate.protocol })
    }
    @Test fun noCandidatesAndChangedAdmissionNeverLockAuto() = kotlinx.coroutines.runBlocking {
        val empty=AutoCanProbePolicy.detect(emptyList(),{emptySet()},{}) { error("No candidate") }
        assertFalse(empty.exhaustiveFailure)
        val candidates=AutoCanProbePolicy.candidates(null,setOf(6,7))
        val skipped=AutoCanProbePolicy.detect(candidates,{setOf(6)},{}) { candidate ->
            AutoCanProbePolicy.Observation(candidate,false,true,false,false)
        }
        assertFalse(skipped.exhaustiveFailure)
        var admitted=setOf(6)
        val added=AutoCanProbePolicy.detect(AutoCanProbePolicy.candidates(null,admitted),{admitted},{}) { candidate ->
            admitted=setOf(6,7)
            AutoCanProbePolicy.Observation(candidate,false,true,false,false)
        }
        assertFalse(added.exhaustiveFailure)
    }

    @Test fun singleWireProfilesAreProbedOnlyWhenHardwareAdmitsThem() = kotlinx.coroutines.runBlocking {
        val admitted = setOf(6, 61, 62, 63)
        val candidates = AutoCanProbePolicy.candidates(6, admitted)
        assertEquals(listOf(6, 61, 62), candidates.map { it.protocol })
        assertEquals(33_333, candidates[1].bitrate)
        assertFalse(candidates[1].extended)
        assertTrue(candidates[2].extended)
        val result = AutoCanProbePolicy.detect(candidates, { admitted }, {}) { candidate ->
            AutoCanProbePolicy.Observation(candidate, candidate.protocol == 62, true, false, false,
                if (candidate.protocol == 62) "CAN ID=18DAF110 DLC=1 DATA=00" else null)
        }
        assertEquals(62, result.selected?.protocol)
        assertEquals(listOf(6, 61, 62), result.observations.map { it.candidate.protocol })
        assertEquals(listOf(6), AutoCanProbePolicy.candidates(null, setOf(6)).map { it.protocol })
    }

    @Test fun newlyAdmittedSingleWireProfilePreventsPrematureExhaustion() = kotlinx.coroutines.runBlocking {
        var admitted = setOf(6)
        val result = AutoCanProbePolicy.detect(AutoCanProbePolicy.candidates(null, admitted), { admitted }, {}) {
            admitted = setOf(6, 61)
            AutoCanProbePolicy.Observation(it, false, true, false, false)
        }
        assertFalse(result.exhaustiveFailure)
    }

}
