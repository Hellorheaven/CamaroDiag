package com.camarodiag.gen5.data.obd

/**
 * One monotonic, bounded read-only scan. Every dispatched exchange has a
 * local deadline within the total budget. An expired/reversed clock latches
 * the campaign closed; a late PDU may still be kept as raw evidence.
 */
internal class J1979ScanDeadline(private val budgetMs: Long, private val clockMs: () -> Long) {
    internal data class Ticket(val startedAt: Long, val timeoutMs: Long)
    private val start = clockMs()
    private var last = start
    private var closed = false
    private var pending: Ticket? = null

    init { require(budgetMs > 0) }

    fun begin(maxExchangeMs: Long): Ticket? {
        require(maxExchangeMs > 0)
        if (closed || pending != null) {
            closed = true
            return null
        }
        val now = clockMs()
        val elapsed = now - start
        if (now < last || elapsed < 0 || elapsed >= budgetMs) {
            closed = true
            return null
        }
        last = now
        return Ticket(now,minOf(maxExchangeMs,budgetMs-elapsed)).also { pending = it }
    }

    /** Final local check after decoding/assembling observations, never a new TX. */
    fun checkComplete(): Boolean {
        if (closed || pending != null) {
            closed = true
            return false
        }
        val now = clockMs()
        val elapsed = now - start
        if (now < last || elapsed < 0 || elapsed >= budgetMs) {
            closed = true
            return false
        }
        last = now
        return true
    }

    fun finish(ticket: Ticket): Boolean {
        if (closed || pending !== ticket) {
            closed = true
            return false
        }
        pending = null
        val now = clockMs()
        val elapsed = now - start
        val exchange = now - ticket.startedAt
        if (now < last || elapsed < 0 || elapsed >= budgetMs ||
            exchange < 0 || exchange >= ticket.timeoutMs) {
            closed = true
            return false
        }
        last = now
        return true
    }
}
