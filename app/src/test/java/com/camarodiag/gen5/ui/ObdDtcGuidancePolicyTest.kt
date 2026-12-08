package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdDtcModeRead
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdDtcGuidancePolicyTest {
    private val vin = "2G1TEST00C0000001"

    @Test fun allowsOneRealEcmResponderWithMatchingVin() {
        assertTrue(ObdDtcGuidancePolicy.hasMatchedEcm(vin, vin, listOf("7E8"), false))
        assertTrue(ObdDtcGuidancePolicy.hasMatchedEcm(vin.lowercase(), vin, listOf("0x7e8"), false))
    }

    @Test fun requiresCodeSpecificAddressedEvidenceBeforeGmGuidance() {
        val code = ObdDtc("P0300","permanent")
        val row = ObdDtcModeRead(10,"raw",mapOf("7E8" to listOf(code)),emptySet(),true)
        fun eligible(vararg reads: ObdDtcModeRead) =
            ObdDtcGuidancePolicy.hasEcmDtcEvidence(code,reads.toList())
        assertTrue(eligible(row))
        assertFalse(eligible())
        assertFalse(eligible(row,row))
        assertFalse(eligible(row.copy(mode=3)))
        assertFalse(eligible(row.copy(recordsByResponder=mapOf("7EB" to listOf(code)))))
        assertFalse(eligible(row.copy(recordsByResponder=mapOf("7E8" to emptyList()))))
        assertFalse(eligible(row.copy(recordsByResponder=mapOf("7E8" to listOf(code),"7EB" to listOf(code)))))
        assertFalse(eligible(row.copy(unresolvedResponders=setOf("7E8"),complete=false)))
        assertFalse(eligible(row.copy(recordsByResponder=emptyMap(),anonymousRecords=listOf(code),complete=false)))
        assertFalse(eligible(row.copy(anonymousRecords=listOf(code),complete=false)))
    }

    @Test fun blocksUnidentifiedOrAmbiguousModule() {
        assertFalse(ObdDtcGuidancePolicy.hasMatchedEcm(vin, vin, listOf("7E9"), false))
        assertFalse(ObdDtcGuidancePolicy.hasMatchedEcm(vin, vin, listOf("7E8", "7E9"), false))
        assertFalse(ObdDtcGuidancePolicy.hasMatchedEcm(vin, vin, emptyList(), false))
    }

    @Test fun blocksVinMismatchInvalidVinAndSimulation() {
        assertFalse(ObdDtcGuidancePolicy.hasMatchedEcm(vin, "1G1FF3D36C9104199", listOf("7E8"), false))
        assertFalse(ObdDtcGuidancePolicy.hasMatchedEcm("UNKNOWN", vin, listOf("7E8"), false))
        assertFalse(ObdDtcGuidancePolicy.hasMatchedEcm(vin, null, listOf("7E8"), false))
        assertFalse(ObdDtcGuidancePolicy.hasMatchedEcm(vin, vin, listOf("7E8"), true))
    }
}
