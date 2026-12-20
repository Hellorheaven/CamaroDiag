package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdStationaryPhysicalPayloadTest {
    @Test fun requiresAdvertisedSpeedAndRpm() {
        assertTrue(ObdStationaryEvidence.supportsStoppedRead(byteArrayOf(0x41, 0, 0, 0x18, 0, 0)))
        assertFalse(ObdStationaryEvidence.supportsStoppedRead(byteArrayOf(0x41, 0, 0, 0x10, 0, 0)))
        assertFalse(ObdStationaryEvidence.supportsStoppedRead(byteArrayOf(0x41, 0, 0, 0x08, 0, 0)))
        assertFalse(ObdStationaryEvidence.supportsStoppedRead(byteArrayOf(0x41, 0, 0, 0x18)))
    }
    @Test fun onlyExactZeroRepliesProveStopped() {
        assertTrue(ObdStationaryEvidence.provesStoppedPayload(0x0D, byteArrayOf(0x41, 0x0D, 0)))
        assertTrue(ObdStationaryEvidence.provesStoppedPayload(0x0C, byteArrayOf(0x41, 0x0C, 0, 0)))
        assertFalse(ObdStationaryEvidence.provesStoppedPayload(0x0D, byteArrayOf(0x41, 0x0D, 1)))
        assertFalse(ObdStationaryEvidence.provesStoppedPayload(0x0C, byteArrayOf(0x41, 0x0C, 0, 1)))
        assertFalse(ObdStationaryEvidence.provesStoppedPayload(0x0D, byteArrayOf(0x41, 0x0C, 0)))
        assertFalse(ObdStationaryEvidence.provesStoppedPayload(0x0D, byteArrayOf(0x7F, 1, 0x12)))
        assertFalse(ObdStationaryEvidence.provesStoppedPayload(0x0D, byteArrayOf(0x41, 0x0D, 0, 0)))
    }
}
