package com.camarodiag.gen5.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcDetailAccessPolicyTest {
    @Test fun onlyConfirmedRealLicensedAccountsCanOpenDetails() {
        val permits = DtcDetailAccessPolicy::permits
        assertTrue(permits(LicenseLevel.PREMIUM, true, "uid", false))
        assertTrue(permits(LicenseLevel.OWNER, true, "uid", false))
        assertFalse(permits(LicenseLevel.FREE, true, "uid", false))
        assertFalse(permits(LicenseLevel.PREMIUM, null, "uid", false))
        assertFalse(permits(LicenseLevel.PREMIUM, false, "uid", false))
        assertFalse(permits(LicenseLevel.PREMIUM, true, null, false))
        assertFalse(permits(LicenseLevel.OWNER, true, " ", false))
        assertFalse(permits(LicenseLevel.PREMIUM, true, "uid", true))
    }
}
