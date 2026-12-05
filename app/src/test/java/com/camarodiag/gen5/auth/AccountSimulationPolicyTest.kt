package com.camarodiag.gen5.auth

import org.junit.Assert.*
import org.junit.Test

class AccountSimulationPolicyTest {
    @Test fun entitlementCannotSurviveDifferentAccountOrMissingFirebaseSession() {
        val owner = AccountAccessSnapshot.fromGate("owner",LicenseLevel.OWNER,AccountSimulationProfile.REAL,true)
        assertTrue(owner.forAccount("owner","owner").permitsPremium(true))
        for ((active,firebase) in listOf("other" to "other","owner" to "other",
            "other" to "owner","owner" to null,null to "owner",null to null)) {
            val rejected = owner.forAccount(active,firebase)
            assertEquals(LicenseLevel.FREE,rejected.level)
            assertEquals(AccountSimulationProfile.REAL,rejected.profile)
            assertNull(rejected.confirmed)
            assertFalse(rejected.permitsPremium(true))
            assertFalse(rejected.permitsPremium(false))
        }
    }

    @Test fun simulationSnapshotCannotAccidentallyRetainOwnerPrivilege() {
        val standard = AccountAccessSnapshot.fromGate("owner",LicenseLevel.OWNER,AccountSimulationProfile.STANDARD,true)
        assertEquals(LicenseLevel.FREE,standard.level)
        assertFalse(standard.permitsPremium(false))
        val licensed = AccountAccessSnapshot.fromGate("owner",LicenseLevel.OWNER,AccountSimulationProfile.LICENSED,true)
        assertEquals(LicenseLevel.PREMIUM,licensed.level)
        assertTrue(licensed.permitsPremium(true))
        assertEquals(AccountAccessSnapshot(),
            AccountAccessSnapshot.fromGate(null,LicenseLevel.OWNER,AccountSimulationProfile.REAL,true))
    }

    @Test fun unauthorizedAccountCannotEnterAnySimulation() {
        for(profile in AccountSimulationProfile.entries)
            assertEquals(AccountSimulationProfile.REAL,
                AccountSimulationPolicy.effectiveProfile(profile,false))
    }

    @Test fun authorizedPreviewUsesExplicitRestrictionsWithoutOwnerPrivilege() {
        for(real in LicenseLevel.entries) {
            assertEquals(real,AccountSimulationPolicy.effectiveLevel(real,AccountSimulationProfile.REAL))
            assertEquals(LicenseLevel.FREE,
                AccountSimulationPolicy.effectiveLevel(real,AccountSimulationProfile.STANDARD))
            assertEquals(LicenseLevel.PREMIUM,
                AccountSimulationPolicy.effectiveLevel(real,AccountSimulationProfile.LICENSED))
        }
        assertTrue(AccountSimulationPolicy.restrictionsEnabled(AccountSimulationProfile.STANDARD,false))
        assertTrue(AccountSimulationPolicy.restrictionsEnabled(AccountSimulationProfile.LICENSED,false))
        assertFalse(AccountSimulationPolicy.restrictionsEnabled(AccountSimulationProfile.REAL,false))
    }
}
