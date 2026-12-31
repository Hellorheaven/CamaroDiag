package com.camarodiag.gen5.data.obd

/**
 * Parameter-sized readback comparison for a future targeted OEM FlexFuel
 * operation through the OBD connector. This class DOES NOT communicate with an
 * ECU, interpret a GDS2 label as a DID, or prepare a firmware reflash.
 *
 * A caller may use this result only as a byte-level comparison. It cannot
 * independently establish that bytes came from the correctly identified ECU.
 */
object FlexFuelObdReadbackReview {
    private const val MAX_PARAMETER_BYTES = 64

    enum class Outcome {
        INVALID_PARAMETER_EVIDENCE,
        NO_DIFFERENCE_REQUESTED,
        MISSING_READBACK,
        STALE_VEHICLE_OR_SESSION,
        ORIGINAL_VALUE_OBSERVED,
        REQUESTED_VALUE_OBSERVED,
        OTHER_VALUE_OBSERVED
    }

    data class Result(
        val outcome: Outcome,
        val parameterByteCount: Int,
        val physicalEcuWriteVerified: Boolean = false,
        val ecuProgrammingAuthorized: Boolean = false
    )

    /**
     * All arrays are caller-owned and stay untouched. Operate on bounded
     * temporary snapshots, then wipe them; do not retain OEM parameter bytes.
     * freshReadFromSameVerifiedEcu must be supplied by the physical transport's
     * own identity/session checks, not by an application UI selection.
     */
    fun compare(
        original: ByteArray,
        requested: ByteArray,
        readback: ByteArray?,
        freshReadFromSameVerifiedEcu: Boolean
    ): Result {
        if (original.size !in 1..MAX_PARAMETER_BYTES ||
            requested.size != original.size ||
            (readback != null && readback.size != original.size)
        ) return Result(Outcome.INVALID_PARAMETER_EVIDENCE, 0)
        val before = original.copyOf()
        val target = requested.copyOf()
        val observed = readback?.copyOf()
        try {
            val size = before.size
            if (observed == null)
                return Result(Outcome.MISSING_READBACK, size)
            if (!freshReadFromSameVerifiedEcu)
                return Result(Outcome.STALE_VEHICLE_OR_SESSION, size)
            // A no-op request cannot hide a changed or unverified physical value.
            if (before.contentEquals(target)) {
                return Result(if (observed.contentEquals(before))
                    Outcome.NO_DIFFERENCE_REQUESTED else Outcome.OTHER_VALUE_OBSERVED, size)
            }
            return Result(when {
                observed.contentEquals(before) -> Outcome.ORIGINAL_VALUE_OBSERVED
                observed.contentEquals(target) -> Outcome.REQUESTED_VALUE_OBSERVED
                else -> Outcome.OTHER_VALUE_OBSERVED
            }, size)
        } finally {
            before.fill(0)
            target.fill(0)
            observed?.fill(0)
        }
    }
}
