package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class LfxFuelOperatingContextTest {
    @Test fun exactPinnedReplyRejectsForeignOrMalformedData(){
        assertEquals(listOf(0x1A,0xF8),LfxFuelOperatingContext.parsePinnedReply(0x0C,"410C1AF8"))
        for(raw in listOf("410C1A","410C1AF800","41051AF8","7F0112","7E8410C1AF8","410C1AF8\n"))
            assertNull(LfxFuelOperatingContext.parsePinnedReply(0x0C,raw))
        assertEquals(LfxFuelOperatingContext.Loop.CLOSED_FEEDBACK,LfxFuelOperatingContext.loop(2))
        assertEquals(LfxFuelOperatingContext.Loop.RESERVED,LfxFuelOperatingContext.loop(3))
    }
}
