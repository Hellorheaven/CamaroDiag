package com.camarodiag.gen5.auth

/**
 * The owner address is never embedded in the public APK.
 * Only a server-issued signed Firebase claim on a Google-authenticated session is accepted.
 * Publishing SHA-256(email) would allow offline guessing and is NOT an access control.
 */
object OwnerFunctionalTestPolicy {
    const val CLAIM = "owner_functional_tests"

    /** Local diagnostic permissions follow the role resolved at account login.
     * Google-specific requirements for remote Debug/first flash remain separate. */
    fun isLocalAllowed(signedClaims: Map<String, Any?>): Boolean =
        EmailVerificationPolicy.isVerified(signedClaims) && signedClaims[CLAIM] == true

    fun isAllowed(providerIds: Collection<String>, signedClaims: Map<String, Any?>): Boolean {
        val firebase = signedClaims["firebase"] as? Map<*, *>
        return "google.com" in providerIds &&
            firebase?.get("sign_in_provider") == "google.com" &&
            signedClaims[CLAIM] == true
    }
}
