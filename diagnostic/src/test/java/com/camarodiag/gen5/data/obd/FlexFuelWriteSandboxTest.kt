package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlexFuelWriteSandboxTest {
    @Test
    fun firstSyntheticWriteIsSingleAndReadBackIsVerified() {
        val session = FlexFuelWriteSandbox.Session.create()

        assertEquals(
            FlexFuelWriteSandbox.Outcome.APPLIED_AND_READ_BACK,
            session.apply(
                FlexFuelWriteSandbox.Value.DISABLED,
                FlexFuelWriteSandbox.Value.ENABLED
            )
        )

        val snapshot = session.snapshot()
        assertEquals(FlexFuelWriteSandbox.Value.ENABLED, snapshot.value)
        assertEquals(FlexFuelWriteSandbox.Value.DISABLED, snapshot.originalValue)
        assertEquals(1, snapshot.writeCount)
        assertTrue(snapshot.restorationAvailable)
        assertFalse(snapshot.completed)
        assertEquals("SYNTHETIC_WRITE", snapshot.audit.single { it == "SYNTHETIC_WRITE" })
        assertFalse(snapshot.audit.any { it.contains("ECU") || it.contains("CAN") || it.contains("UDS") })
    }

    @Test
    fun changedPreimageIsRefusedWithoutMutation() {
        val session = FlexFuelWriteSandbox.Session.create(FlexFuelWriteSandbox.Value.ENABLED)

        assertEquals(
            FlexFuelWriteSandbox.Outcome.REFUSED,
            session.apply(
                FlexFuelWriteSandbox.Value.DISABLED,
                FlexFuelWriteSandbox.Value.DISABLED
            )
        )

        assertEquals(FlexFuelWriteSandbox.Value.ENABLED, session.snapshot().value)
        assertEquals(0, session.snapshot().writeCount)
    }

    @Test
    fun sameValueIsNoChangeAndDoesNotCountAsWrite() {
        val session = FlexFuelWriteSandbox.Session.create()

        assertEquals(
            FlexFuelWriteSandbox.Outcome.NO_CHANGE,
            session.apply(
                FlexFuelWriteSandbox.Value.DISABLED,
                FlexFuelWriteSandbox.Value.DISABLED
            )
        )

        assertEquals(0, session.snapshot().writeCount)
    }

    @Test
    fun restoreOnlyReturnsToCapturedOriginalAndCompletesSession() {
        val session = FlexFuelWriteSandbox.Session.create()

        assertEquals(
            FlexFuelWriteSandbox.Outcome.APPLIED_AND_READ_BACK,
            session.apply(
                FlexFuelWriteSandbox.Value.DISABLED,
                FlexFuelWriteSandbox.Value.ENABLED
            )
        )
        assertEquals(
            FlexFuelWriteSandbox.Outcome.RESTORED_AND_READ_BACK,
            session.restore(FlexFuelWriteSandbox.Value.ENABLED)
        )

        val snapshot = session.snapshot()
        assertEquals(FlexFuelWriteSandbox.Value.DISABLED, snapshot.value)
        assertEquals(2, snapshot.writeCount)
        assertFalse(snapshot.restorationAvailable)
        assertTrue(snapshot.completed)
    }

    @Test
    fun secondForwardWriteIsRefusedEvenAfterSuccessfulRestore() {
        val session = FlexFuelWriteSandbox.Session.create()
        session.apply(FlexFuelWriteSandbox.Value.DISABLED, FlexFuelWriteSandbox.Value.ENABLED)
        session.restore(FlexFuelWriteSandbox.Value.ENABLED)

        assertEquals(
            FlexFuelWriteSandbox.Outcome.REFUSED,
            session.apply(
                FlexFuelWriteSandbox.Value.DISABLED,
                FlexFuelWriteSandbox.Value.ENABLED
            )
        )
        assertEquals(2, session.snapshot().writeCount)
    }

    @Test
    fun restoreCannotBeRedirectedToAnotherValue() {
        val session = FlexFuelWriteSandbox.Session.create()
        session.apply(FlexFuelWriteSandbox.Value.DISABLED, FlexFuelWriteSandbox.Value.ENABLED)

        // The API accepts only the reviewed current value; the restore target
        // is the immutable original captured by the session.
        assertEquals(
            FlexFuelWriteSandbox.Outcome.RESTORED_AND_READ_BACK,
            session.restore(FlexFuelWriteSandbox.Value.ENABLED)
        )
        assertEquals(FlexFuelWriteSandbox.Value.DISABLED, session.snapshot().value)
    }

    @Test
    fun sandboxHasNoVehicleTransportSurface() {
        val methods = FlexFuelWriteSandbox.Session::class.java.methods.map { it.name }.toSet()

        assertFalse(methods.contains("writeDataByIdentifier"))
        assertFalse(methods.contains("writeGmlanDataByIdentifier"))
        assertFalse(methods.contains("connect"))
        assertFalse(methods.contains("send"))
    }
}
