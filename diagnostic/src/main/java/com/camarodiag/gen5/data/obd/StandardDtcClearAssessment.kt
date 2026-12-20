package com.camarodiag.gen5.data.obd

/** Interprets the fresh standard DTC readback after an acknowledged clear.
 * Permanent DTCs are cleared by the ECU when its monitoring conditions permit.
 * An incomplete read must never be presented as a successful empty inventory. */
object StandardDtcClearAssessment {
    enum class Outcome { ACTIVE_CODES_REMAIN, INCOMPLETE, PERMANENT_ONLY, NO_CODES_REPORTED }

    fun evaluate(snapshot: PhysicalObdDtcSnapshot): Outcome = when {
        !snapshot.confirmed.isNullOrEmpty() || !snapshot.pending.isNullOrEmpty() ->
            Outcome.ACTIVE_CODES_REMAIN
        snapshot.unavailableModes.isNotEmpty() -> Outcome.INCOMPLETE
        !snapshot.permanent.isNullOrEmpty() -> Outcome.PERMANENT_ONLY
        else -> Outcome.NO_CODES_REPORTED
    }
}
