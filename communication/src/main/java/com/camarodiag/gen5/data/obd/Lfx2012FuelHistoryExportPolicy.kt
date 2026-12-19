package com.camarodiag.gen5.data.obd

/**
 * The user exports one immutable, completed fuel observation window.
 * A new sample, a session change or an in-flight physical read invalidates
 * an earlier export snapshot. No ECU commands or calibration writes.
 */
object Lfx2012FuelHistoryExportPolicy {
    enum class Decision { READY, READING, EMPTY, UNVERIFIED, CHANGED, INVALID }

    fun evaluate(
        captured: List<Lfx2012FuelSessionHistory.Sample>,
        active: List<Lfx2012FuelSessionHistory.Sample>,
        readingInProgress: Boolean
    ): Decision = when {
        readingInProgress -> Decision.READING
        captured.isEmpty() -> Decision.EMPTY
        captured != active -> Decision.CHANGED
        captured.any { !it.physicallyVerified } -> Decision.UNVERIFIED
        runCatching { Lfx2012FuelSessionHistory.summarize(captured) }.isFailure -> Decision.INVALID
        else -> Decision.READY
    }

    fun canPublish(
        captured: List<Lfx2012FuelSessionHistory.Sample>,
        active: List<Lfx2012FuelSessionHistory.Sample>,
        readingInProgress: Boolean
    ): Boolean = evaluate(captured, active, readingInProgress) == Decision.READY
}
