package com.camarodiag.gen5.auth

/**
 * The grace period applies only to a Firebase session previously validated
 * online on this device. Revocation cannot be checked without connectivity.
 */
internal object OfflineSessionPolicy {
    const val MAX_OFFLINE_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

    /** An owner role is a signed Auth claim, not a transferable license.
     * Never reinterpret an old owner response as a purchased/promotional entitlement. */
    fun isOrdinaryLicenseSource(source: String?): Boolean =
        source == null || source in setOf("promotion", "purchase", "administrative", "none", "mismatch")

    /** A server response must contain an explicit, internally consistent grant. */
    fun acceptsOrdinaryLicenseResponse(licensed: Boolean?, source: String?, verified: Boolean): Boolean =
        verified && when (licensed) {
            true -> source in setOf("promotion", "purchase", "administrative")
            false -> source in setOf("none", "mismatch", "administrative")
            null -> false
        }

    fun allowsCachedLicense(sameEmail: Boolean, source: String?, lastLookupMillis: Long,
        nowMillis: Long): Boolean =
        sameEmail && isOrdinaryLicenseSource(source) && allowsOfflineAccess(lastLookupMillis, nowMillis)

    fun allowsOfflineAccess(lastValidatedMillis: Long, nowMillis: Long): Boolean =
        lastValidatedMillis > 0L &&
            nowMillis >= lastValidatedMillis &&
            nowMillis - lastValidatedMillis <= MAX_OFFLINE_MILLIS
}
