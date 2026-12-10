package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class J1979ScanDeadlineTest {
    @Test fun boundedTicketsNeverRenewAfterClockFaultOrExpiry() {
        for (late in listOf(10L,11L,-1L,Long.MIN_VALUE,Long.MAX_VALUE)) {
            var now=0L
            val deadline=J1979ScanDeadline(100,{now})
            val ticket=requireNotNull(deadline.begin(10))
            now=late
            assertFalse(deadline.finish(ticket))
            now=1
            assertNull(deadline.begin(10))
        }
    }

    @Test fun successfulExchangeConsumesTheOriginalBudget() {
        var now=100L
        val deadline=J1979ScanDeadline(20,{now})
        val first=requireNotNull(deadline.begin(10))
        now=109
        assertTrue(deadline.finish(first))
        now=115
        val second=requireNotNull(deadline.begin(10))
        assertEquals(5L,second.timeoutMs)
        now=120
        assertFalse(deadline.finish(second))
        assertNull(deadline.begin(10))
    }

    @Test fun completionCheckDoesNotRenewBudgetOrAllowPendingTicket() {
        for (last in listOf(99L, 120L, 121L, Long.MIN_VALUE)) {
            var now = 100L
            val deadline = J1979ScanDeadline(20) { now }
            val ticket = requireNotNull(deadline.begin(10))
            now = 105
            assertTrue(deadline.finish(ticket))
            now = last
            assertFalse(deadline.checkComplete())
            now = 106
            assertFalse(deadline.checkComplete())
            assertNull(deadline.begin(10))
        }
        val pending = J1979ScanDeadline(20) { 0L }
        val ticket = requireNotNull(pending.begin(10))
        assertFalse(pending.checkComplete())
        assertFalse(pending.finish(ticket))
        val current = J1979ScanDeadline(20) { 0L }
        assertTrue(current.checkComplete())
    }

    @Test fun repeatedOrForeignTicketClosesTheScan() {
        val deadline=J1979ScanDeadline(20,{0L})
        val ticket=requireNotNull(deadline.begin(10))
        assertFalse(deadline.finish(ticket.copy()))
        assertNull(deadline.begin(10))
        val next=J1979ScanDeadline(20,{0L})
        assertNotNull(next.begin(10))
        assertNull(next.begin(10))
    }
}
