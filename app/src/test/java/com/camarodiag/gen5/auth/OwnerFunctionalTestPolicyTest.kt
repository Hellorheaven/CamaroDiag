package com.camarodiag.gen5.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerFunctionalTestPolicyTest {
    private val google = mapOf<String, Any?>("email_verified" to true,
        "firebase" to mapOf("sign_in_provider" to "google.com"))
    @Test fun signedGoogleClaimRequired() {
        assertFalse(OwnerFunctionalTestPolicy.isAllowed(listOf("google.com"), google))
        assertTrue(OwnerFunctionalTestPolicy.isAllowed(
            listOf("google.com"), google + (OwnerFunctionalTestPolicy.CLAIM to true)
        ))
        assertFalse(OwnerFunctionalTestPolicy.isAllowed(
            listOf("google.com"), google + (OwnerFunctionalTestPolicy.CLAIM to "true")
        ))
    }
    @Test fun localDiagnosticsFollowVerifiedOwnerClaimNotProvider() {
        val claims = mapOf<String,Any?>("email_verified" to true,
            OwnerFunctionalTestPolicy.CLAIM to true,
            "firebase" to mapOf("sign_in_provider" to "password"))
        assertTrue(OwnerFunctionalTestPolicy.isLocalAllowed(claims))
        assertFalse(OwnerFunctionalTestPolicy.isLocalAllowed(claims + ("email_verified" to false)))
        assertFalse(OwnerFunctionalTestPolicy.isLocalAllowed(claims - OwnerFunctionalTestPolicy.CLAIM))
        assertFalse(OwnerFunctionalTestPolicy.isLocalAllowed(claims + (OwnerFunctionalTestPolicy.CLAIM to "true")))
        assertFalse(OwnerFunctionalTestPolicy.isAllowed(listOf("password"),claims))
    }
    @Test fun bothHistoricalClaimsGrantExactlyTheSameRole() {
        for (claim in listOf(OwnerFunctionalTestPolicy.CLAIM, OwnerFunctionalTestPolicy.ADMIN_CLAIM)) {
            val granted = google + (claim to true)
            assertTrue(OwnerFunctionalTestPolicy.isLocalAllowed(granted))
            assertTrue(AccountAdminAccessPolicy.isAllowed(granted))
            assertTrue(OwnerFunctionalTestPolicy.isAllowed(listOf("google.com"), granted))
            assertTrue(OwnerFunctionalTestPolicy.isLocalAllowed(granted +
                ("firebase" to mapOf("sign_in_provider" to "password"))))
            assertFalse(OwnerFunctionalTestPolicy.isLocalAllowed(granted + ("email_verified" to false)))
        }
        assertFalse(OwnerFunctionalTestPolicy.isLocalAllowed(google + ("license_active" to true)))
        assertFalse(OwnerFunctionalTestPolicy.isAllowed(listOf("google.com"),
            google + (OwnerFunctionalTestPolicy.ADMIN_CLAIM to true) + ("email_verified" to false)))
    }
    @Test fun passwordOrUnlinkedSessionDenied() {
        val granted = google + (OwnerFunctionalTestPolicy.CLAIM to true)
        assertFalse(OwnerFunctionalTestPolicy.isAllowed(listOf("password"), granted))
        assertFalse(OwnerFunctionalTestPolicy.isAllowed(
            listOf("google.com"), granted + ("firebase" to mapOf("sign_in_provider" to "password"))
        ))
        assertFalse(OwnerFunctionalTestPolicy.isAllowed(
            listOf("google.com"), mapOf(OwnerFunctionalTestPolicy.CLAIM to true)
        ))
    }
}