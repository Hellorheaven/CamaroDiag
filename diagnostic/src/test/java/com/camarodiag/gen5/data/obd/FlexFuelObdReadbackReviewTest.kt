package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class FlexFuelObdReadbackReviewTest {
    private val review = FlexFuelObdReadbackReview

    @Test fun matchingReadbackDoesNotByItselfProvePhysicalEcuModification() {
        val original = byteArrayOf(0, 0)
        val requested = byteArrayOf(1, 0)
        val readback = byteArrayOf(1, 0)
        val result = review.compare(original, requested, readback, true)
        assertEquals(FlexFuelObdReadbackReview.Outcome.REQUESTED_VALUE_OBSERVED, result.outcome)
        assertFalse(result.physicalEcuWriteVerified)
        assertFalse(result.ecuProgrammingAuthorized)
        assertArrayEquals(byteArrayOf(0, 0), original)
        assertArrayEquals(byteArrayOf(1, 0), requested)
        assertArrayEquals(byteArrayOf(1, 0), readback)
    }

    @Test fun noFreshReadNeverCountsAsTargetValue() {
        assertEquals(FlexFuelObdReadbackReview.Outcome.MISSING_READBACK,
            review.compare(byteArrayOf(0), byteArrayOf(1), null, true).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.STALE_VEHICLE_OR_SESSION,
            review.compare(byteArrayOf(0), byteArrayOf(1), byteArrayOf(1), false).outcome)
    }

    @Test fun unchangedAndUnexpectedPhysicalValuesAreDistinguished() {
        assertEquals(FlexFuelObdReadbackReview.Outcome.ORIGINAL_VALUE_OBSERVED,
            review.compare(byteArrayOf(1), byteArrayOf(2), byteArrayOf(1), true).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.OTHER_VALUE_OBSERVED,
            review.compare(byteArrayOf(1), byteArrayOf(2), byteArrayOf(3), true).outcome)
    }

    @Test fun noOpOrMismatchedDataCannotPass() {
        assertEquals(FlexFuelObdReadbackReview.Outcome.NO_DIFFERENCE_REQUESTED,
            review.compare(byteArrayOf(4), byteArrayOf(4), byteArrayOf(4), true).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.INVALID_PARAMETER_EVIDENCE,
            review.compare(byteArrayOf(4), byteArrayOf(5, 6), byteArrayOf(5), true).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.INVALID_PARAMETER_EVIDENCE,
            review.compare(ByteArray(65), ByteArray(65), ByteArray(65), true).outcome)
    }

    @Test fun readbackReviewAcceptsMaximumBoundAndRejectsEmptyOrWrongWidthPayloads() {
        val maximum = ByteArray(64) { it.toByte() }
        val target = maximum.copyOf().also { it[63] = 0x7F }
        val observed = target.copyOf()
        val accepted = review.compare(maximum, target, observed, true)
        assertEquals(FlexFuelObdReadbackReview.Outcome.REQUESTED_VALUE_OBSERVED, accepted.outcome)
        assertEquals(64, accepted.parameterByteCount)

        assertEquals(FlexFuelObdReadbackReview.Outcome.INVALID_PARAMETER_EVIDENCE,
            review.compare(byteArrayOf(), byteArrayOf(), byteArrayOf(), true).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.INVALID_PARAMETER_EVIDENCE,
            review.compare(byteArrayOf(1, 2), byteArrayOf(3, 4), byteArrayOf(3), true).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.INVALID_PARAMETER_EVIDENCE,
            review.compare(byteArrayOf(1), byteArrayOf(2), ByteArray(65), true).outcome)

        assertArrayEquals(ByteArray(64) { it.toByte() }, maximum)
        assertArrayEquals(target, observed)
    }

    @Test fun noOpStillRequiresFreshReadbackAndDetectsUnexpectedChange() {
        val original = byteArrayOf(4)
        assertEquals(FlexFuelObdReadbackReview.Outcome.MISSING_READBACK,
            review.compare(original, original, null, true).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.STALE_VEHICLE_OR_SESSION,
            review.compare(original, original, byteArrayOf(4), false).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.OTHER_VALUE_OBSERVED,
            review.compare(original, original, byteArrayOf(5), true).outcome)
        assertEquals(FlexFuelObdReadbackReview.Outcome.NO_DIFFERENCE_REQUESTED,
            review.compare(original, original, byteArrayOf(4), true).outcome)
    }
}
