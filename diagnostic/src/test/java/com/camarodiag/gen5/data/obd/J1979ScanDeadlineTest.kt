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
