package com.camarodiag.gen5.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSessionPolicyTest {
    @Test fun neverAcceptsAFirstTimeUnvalidatedSession() {
        assertFalse(OfflineSessionPolicy.allowsOfflineAccess(0L, 1_000L))
        assertFalse(OfflineSessionPolicy.allowsOfflineAccess(-1L, 1_000L))
    }

    @Test fun acceptsRecentlyValidatedSessionDuringNetworkLoss() {
        val now = 1_800_000_000_000L
        assertTrue(OfflineSessionPolicy.allowsOfflineAccess(now - 60_000L, now))
        assertTrue(OfflineSessionPolicy.allowsOfflineAccess(
            now - OfflineSessionPolicy.MAX_OFFLINE_MILLIS, now
        ))
    }

    @Test fun rejectsExpiredOrFutureValidation() {
        val now = 1_800_000_000_000L
        assertFalse(OfflineSessionPolicy.allowsOfflineAccess(
            now - OfflineSessionPolicy.MAX_OFFLINE_MILLIS - 1L, now
        ))
        assertFalse(OfflineSessionPolicy.allowsOfflineAccess(now + 1L, now))
    }
    @Test fun aFormerOwnerResponseCannotBecomeAnOrdinaryCachedLicense() {
        val now = 1_800_000_000_000L
        assertFalse(OfflineSessionPolicy.allowsCachedLicense(true,"owner",now,now))
        assertFalse(OfflineSessionPolicy.allowsCachedLicense(false,"promotion",now,now))
        for (source in listOf("promotion","purchase","administrative",null)) {
            assertTrue(OfflineSessionPolicy.allowsCachedLicense(true,source,now,now))
            assertFalse(OfflineSessionPolicy.allowsCachedLicense(true,source,
                now - OfflineSessionPolicy.MAX_OFFLINE_MILLIS - 1L,now))
        }
    }

    @Test fun recentAuthenticationDoesNotRenewAnExpiredLicenseLookup() {
        val now = 1_800_000_000_000L
        val authentication = now - 60_000L
        val licenseLookup = now - OfflineSessionPolicy.MAX_OFFLINE_MILLIS - 1L
        assertTrue(OfflineSessionPolicy.allowsOfflineAccess(authentication, now))
        assertFalse(OfflineSessionPolicy.allowsOfflineAccess(licenseLookup, now))
        // Only a new authoritative license lookup renews the license grace.
        assertTrue(OfflineSessionPolicy.allowsOfflineAccess(now, now))
    }

    @Test fun aLicenseLookupCanExpireWhileARefreshIsPending() {
        val lookup = 1_800_000_000_000L
        val deadline = lookup + OfflineSessionPolicy.MAX_OFFLINE_MILLIS
        assertTrue(OfflineSessionPolicy.allowsOfflineAccess(lookup, deadline))
        assertFalse(OfflineSessionPolicy.allowsOfflineAccess(lookup, deadline + 1L))
    }
}
