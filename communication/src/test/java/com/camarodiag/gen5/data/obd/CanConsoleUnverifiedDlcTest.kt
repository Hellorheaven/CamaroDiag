package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanConsoleUnverifiedDlcTest {
    @Test fun missingDlcCannotFabricatePhysicalRx() {
        val lines = "7E8 03 41 0C 1A\r7E9 04 41 0D 45 00\rCAN ERROR\r"
        val parsed = CanConsoleRecordParser.parse(lines, dlcVerified = false)
        assertEquals(3, parsed.size)
        assertTrue(parsed.all { it.direction == "SYSTEM" })
        assertEquals("7E8 03 41 0C 1A", parsed[0].content)
        assertFalse(parsed.last().succeeded)
        assertEquals("RX", CanConsoleRecordParser.parse("7E8 03 41 0C 1A\r").single().direction)
    }

    @Test fun onlyPassiveElmMayContinueWithoutDlc() {
        assertTrue(CanConsoleDlcPolicy.mayCaptureUnparsed("ATD1", stn = false))
        assertFalse(CanConsoleDlcPolicy.mayCaptureUnparsed("ATD1", stn = true))
        assertFalse(CanConsoleDlcPolicy.mayCaptureUnparsed("ATMA", stn = false))
        val fallback = CanMonitorProtocolPolicy.restoreCommands(
            stn = false, protocol = 6, dlcWasEnabled = false
        )
        assertFalse(fallback.contains("ATD0"))
        assertTrue(fallback.contains("ATSP6"))
        assertTrue(CanMonitorProtocolPolicy.restoreCommands(
            stn = false, protocol = 6
        ).contains("ATD0"))
    }
}
