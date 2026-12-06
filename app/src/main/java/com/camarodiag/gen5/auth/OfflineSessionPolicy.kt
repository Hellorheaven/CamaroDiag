package com.camarodiag.gen5.auth

/**
 * The grace period applies only to a Firebase session previously validated
 * online on this device. Revocation cannot be checked without connectivity.
 */
internal object OfflineSessionPolicy {
    const val MAX_OFFLINE_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

    /** Old versions persisted privileges. Purge these keys without touching identity
     * validation dates or other app data. Never use them to grant access. */
    fun isLegacyPrivilegeKey(key: String): Boolean =
        key.startsWith("local_owner_") || key.startsWith("local_admin_") ||
            key.startsWith("local_license_")

    /** A server response must contain an explicit, internally consistent grant. */
    fun acceptsOrdinaryLicenseResponse(licensed: Boolean?, source: String?, verified: Boolean): Boolean =
        verified && when (licensed) {
            true -> source in setOf("promotion", "purchase", "administrative")
            false -> source in setOf("none", "mismatch", "administrative")
            null -> false
        }

    fun allowsOfflineAccess(lastValidatedMillis: Long, nowMillis: Long): Boolean =
        lastValidatedMillis > 0L &&
            nowMillis >= lastValidatedMillis &&
            nowMillis - lastValidatedMillis <= MAX_OFFLINE_MILLIS
}
