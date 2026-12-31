package com.camarodiag.gen5.control

/**
 * Camaro V6 2012, HVAC System Malfunction, Circuit/System Verification
 * step 2: compare actual and commanded door positions in scan-tool counts.
 * The four-count tolerance is a diagnostic criterion, not a DID or target
 * position. Only a qualified decoder may provide these values.
 */
object HvacDoorPositionReview {
    const val TOLERANCE_COUNTS = 4L
    enum class Outcome {
        UNVERIFIED_CONTEXT, INVALID_COUNTS, COMMAND_NOT_OBSERVED,
        ACTUAL_NOT_CONVERGED, ALREADY_AT_TARGET, POSITION_CONVERGED_NO_MOTION_PROOF,
        POSITION_CHANGE_OBSERVED
    }
    data class Snapshot(val actualCounts: Int, val commandedCounts: Int)
    private fun near(a:Int,b:Int)=kotlin.math.abs(a.toLong()-b.toLong())<=TOLERANCE_COUNTS

    fun review(before:Snapshot?, after:Snapshot?, requestedCounts:Int,
        samePhysicalEndpoint:Boolean, qualifiedCountDecoder:Boolean,
        freshAfterAction:Boolean):Outcome {
        if(!samePhysicalEndpoint || !qualifiedCountDecoder || !freshAfterAction ||
            before==null || after==null) return Outcome.UNVERIFIED_CONTEXT
        // Counts must be nonnegative; width/maximum belong to the OEM decoder.
        if(listOf(before.actualCounts,before.commandedCounts,after.actualCounts,
                after.commandedCounts,requestedCounts).any{it<0}) return Outcome.INVALID_COUNTS
        if(after.commandedCounts!=requestedCounts) return Outcome.COMMAND_NOT_OBSERVED
        if(!near(after.actualCounts,after.commandedCounts)) return Outcome.ACTUAL_NOT_CONVERGED
        if(near(before.actualCounts,requestedCounts) && before.commandedCounts==requestedCounts)
            return Outcome.ALREADY_AT_TARGET
        if(near(before.actualCounts,requestedCounts) || near(before.actualCounts,after.actualCounts))
            return Outcome.POSITION_CONVERGED_NO_MOTION_PROOF
        return Outcome.POSITION_CHANGE_OBSERVED
    }
}
