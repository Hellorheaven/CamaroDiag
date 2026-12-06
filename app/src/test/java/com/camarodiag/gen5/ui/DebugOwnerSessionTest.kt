package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugOwnerSessionTest {
    @Test fun ownerMustMatchVerifiedAndLiveAccount() {
        val owner = DebugOwnerSession("owner")
        assertTrue(owner.permits(owner, "owner", "owner"))
        assertFalse(owner.permits(owner, null, "owner"))
        assertFalse(owner.permits(owner, "other", "owner"))
        assertFalse(owner.permits(owner, "owner", null))
        assertFalse(owner.permits(owner, "owner", "other"))
    }

    @Test fun anonymousAccountCannotAuthorizeAnyAction() {
        val anonymous = DebugOwnerSession(null)
        assertFalse(anonymous.permits(anonymous, null, null))
        assertFalse(anonymous.permits(anonymous, "owner", "owner"))
    }

    @Test fun changingAccountsInvalidatesInFlightCatalogueAndDownload() {
        val first = DebugOwnerSession("first")
        val second = first.withAccount("second")
        assertFalse(first.permits(second, "second", "second"))
        assertFalse(first.permits(second, "first", "first"))
        assertTrue(second.permits(second, "second", "second"))
    }

    @Test fun signOutAndReturnToSameAccountDoesNotRestoreOldAuthorization() {
        val initial = DebugOwnerSession("owner")
        val signedOut = initial.withAccount(null)
        val returned = signedOut.withAccount("owner")
        assertEquals(2L, returned.generation)
        assertFalse(initial.permits(returned, "owner", "owner"))
        assertTrue(returned.permits(returned, "owner", "owner"))
    }

    @Test fun duplicateAuthNotificationDoesNotCancelAnUnchangedSession() {
        val owner = DebugOwnerSession("owner", 5)
        assertEquals(owner, owner.withAccount("owner"))
    }
}
