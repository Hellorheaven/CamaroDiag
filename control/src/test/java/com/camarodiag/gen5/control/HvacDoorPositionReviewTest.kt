package com.camarodiag.gen5.control

import org.junit.Assert.assertEquals
import org.junit.Test

class HvacDoorPositionReviewTest {
    private val before=HvacDoorPositionReview.Snapshot(10,10)
    private fun review(actual:Int,commanded:Int,baseline:HvacDoorPositionReview.Snapshot=before,
        same:Boolean=true,fresh:Boolean=true,qualified:Boolean=true)=
        HvacDoorPositionReview.review(baseline,HvacDoorPositionReview.Snapshot(actual,commanded),100,
            same,qualified,fresh)

    @Test fun requiresActualPositionAndRequestedCommandFromSameQualifiedEndpoint(){
        assertEquals(HvacDoorPositionReview.Outcome.POSITION_CHANGE_OBSERVED,review(96,100))
        assertEquals(HvacDoorPositionReview.Outcome.POSITION_CHANGE_OBSERVED,review(104,100))
        assertEquals(HvacDoorPositionReview.Outcome.ACTUAL_NOT_CONVERGED,review(95,100))
        assertEquals(HvacDoorPositionReview.Outcome.COMMAND_NOT_OBSERVED,review(100,99))
        assertEquals(HvacDoorPositionReview.Outcome.UNVERIFIED_CONTEXT,review(100,100,same=false))
        assertEquals(HvacDoorPositionReview.Outcome.UNVERIFIED_CONTEXT,review(100,100,fresh=false))
        assertEquals(HvacDoorPositionReview.Outcome.UNVERIFIED_CONTEXT,review(100,100,qualified=false))
    }
    @Test fun alreadyAlignedOrNoPositionChangeIsNotMotionProof(){
        assertEquals(HvacDoorPositionReview.Outcome.ALREADY_AT_TARGET,
            review(100,100,HvacDoorPositionReview.Snapshot(99,100)))
        assertEquals(HvacDoorPositionReview.Outcome.POSITION_CONVERGED_NO_MOTION_PROOF,
            review(100,100,HvacDoorPositionReview.Snapshot(99,10)))
        assertEquals(HvacDoorPositionReview.Outcome.INVALID_COUNTS,review(-1,100))
    }
}
