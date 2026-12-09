package com.camarodiag.gen5.data.obd

import java.util.concurrent.TimeoutException

/** One monotonic budget for an adapter observation, including its initial
 * configuration. Recompute before every command; never restart the budget. */
internal class DiagnosticReadDeadline(
    timeoutMs: Long,
    private val clock: () -> Long = System::nanoTime
) {
    init { require(timeoutMs in 1..30_000L) }
    private val deadline = clock() + timeoutMs * 1_000_000L

    fun remainingMs(): Long {
        val remaining = deadline - clock()
        if (remaining <= 0L) throw TimeoutException("Diagnostic read deadline exceeded.")
        return (remaining + 999_999L) / 1_000_000L
    }
}
