package com.camarodiag.gen5.auth

import org.junit.Assert.*
import org.junit.Test

class AccountSimulationPolicyTest {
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
