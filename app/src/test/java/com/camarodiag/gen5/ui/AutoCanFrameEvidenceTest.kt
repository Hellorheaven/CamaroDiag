package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class AutoCanFrameEvidenceTest {
    @Test fun requiresExpectedIdentifierWidthAndRange() {
        assertTrue(isMatchingAutoCanFrame("RX", true, "CAN ID=7E8 DLC=1 DATA=00", false))
        assertTrue(isMatchingAutoCanFrame("RX", true, "CAN ID=18DAF110 DLC=1 DATA=00", true))
        assertFalse(isMatchingAutoCanFrame("RX", true, "CAN ID=18DAF110 DLC=1 DATA=00", false))
        assertFalse(isMatchingAutoCanFrame("RX", true, "CAN ID=7E8 DLC=1 DATA=00", true))
        assertFalse(isMatchingAutoCanFrame("RX", true, "CAN ID=800 DLC=1 DATA=00", false))
        assertFalse(isMatchingAutoCanFrame("RX", true, "CAN ID=FFFFFFFF DLC=1 DATA=00", true))
    }
    @Test fun rejectsAdapterMessagesAndUnsuccessfulRecords() {
        assertFalse(isMatchingAutoCanFrame("SYSTEM", true, "CAN ID=7E8 DLC=1 DATA=00", false))
        assertFalse(isMatchingAutoCanFrame("RX", false, "CAN ID=7E8 DLC=1 DATA=00", false))
        assertFalse(isMatchingAutoCanFrame("RX", true, "OK", false))
    }
}
