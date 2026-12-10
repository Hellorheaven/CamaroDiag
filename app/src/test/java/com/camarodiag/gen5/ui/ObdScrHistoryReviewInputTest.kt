package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class ObdScrHistoryReviewInputTest {
    private val before="4188812143000A270E0014001E0028"
    private val after="418800303200000000000C0014001E"

    @Test fun acceptsCompleteHexAndNormalizesSpacesWithoutChangingBytes() {
        val review=ObdScrHistoryReviewInput.review(before.lowercase().chunked(2).joinToString(" "),after,"2")!!
        assertEquals("CONSISTENT_SINGLE_ROTATION",review.outcome)
        assertTrue(review.conditionalOnly)
        assertFalse(review.contextVerified)
        assertFalse(review.reinitializationVerified)
        assertEquals(2,review.declaredDistanceKm)
        assertEquals("OBSERVED_ACTIVE_TO_INACTIVE",review.inducementTransition)
    }

    @Test fun rejectsMalformedOrOverlongInputs() {
        for(bad in listOf(before.dropLast(1),before+"00",before+" ".repeat(128),
            "G"+before.drop(1),"0x"+before,before+"\n")){
            assertNull(ObdScrHistoryReviewInput.review(bad,after,"2"))
            assertNull(ObdScrHistoryReviewInput.review(before,bad,"2"))
        }
        for(bad in listOf("", "-1","+2","2.0"," 2","2 ","2x","2147483648","00000000002"))
            assertNull(ObdScrHistoryReviewInput.review(before,after,bad))
    }

    @Test fun reportsInconsistentEvidenceRatherThanCertifyingARepair() {
        assertEquals("DISTANCE_COUNTER_MISMATCH",ObdScrHistoryReviewInput.review(before,after,"3")!!.outcome)
        val invalid=ObdScrHistoryReviewInput.review("42"+before.drop(2),after,"2")!!
        assertEquals("INVALID_HISTORY_RECORD",invalid.outcome)
        assertFalse(invalid.reinitializationVerified)
    }
}
