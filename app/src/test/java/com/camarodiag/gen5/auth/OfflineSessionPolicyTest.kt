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
    @Test fun legacyPrivilegesAreRemovedButIdentityValidationIsRetained() {
        for (key in listOf("local_owner_uid", "local_admin_uid", "local_license_uid",
            "local_license_source_uid", "local_license_verified_uid")) {
            assertTrue(OfflineSessionPolicy.isLegacyPrivilegeKey(key))
        }
        for (key in listOf("verified_uid", "verified_email_uid", "vehicle_uid", "language")) {
            assertFalse(OfflineSessionPolicy.isLegacyPrivilegeKey(key))
        }
    }

    @Test fun authGateNeverReadsOrWritesPersistentPrivilegeValues() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/auth/CamaroAuthGate.kt").readText()
        assertFalse(source.contains("local_license_"))
        assertFalse(source.contains("local_owner_"))
        assertFalse(source.contains("local_admin_"))
        assertTrue(source.contains("filter(OfflineSessionPolicy::isLegacyPrivilegeKey)"))
        val fallback = source.substringAfter("fun restoreLocalAccount(): Boolean")
            .substringBefore("fun clearLocalRights()")
        assertTrue(fallback.contains("accessLevel = LicenseLevel.FREE"))
        assertTrue(fallback.contains("accountAdminAllowed = false"))
        assertFalse(fallback.contains("LicenseLevel.PREMIUM"))
        assertFalse(fallback.contains("LicenseLevel.OWNER"))
    }

    @Test fun onlyConsistentVerifiedOrdinaryLicenseResponsesAreAccepted() {
        for (source in listOf("promotion", "purchase", "administrative")) {
            assertTrue(OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(true, source, true))
            assertFalse(OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(true, source, false))
        }
        for (source in listOf("none", "mismatch", "administrative"))
            assertTrue(OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(false, source, true))
        for (source in listOf(null, "owner", "unavailable", "disabled", "unverified", "unknown")) {
            assertFalse(OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(true, source, true))
            assertFalse(OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(false, source, true))
        }
        assertFalse(OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(true, "none", true))
        assertFalse(OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(false, "purchase", true))
        assertFalse(OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(null, "administrative", true))
    }

}
