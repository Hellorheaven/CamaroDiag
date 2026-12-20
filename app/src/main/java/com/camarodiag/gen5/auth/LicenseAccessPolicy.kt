package com.camarodiag.gen5.auth

import java.util.Locale
import java.text.Normalizer

/**
 * CLIENT UX gating only. The server owns billing, grants and revocation.
 * The app only unlocks premium when BOTH a fresh signed Firebase token and
 * an online Firestore license document agree with the same UID + email.
 * Never grant premium based on offline Firestore cache or a client-side flag.
 */
enum class LicenseLevel { FREE, PREMIUM, OWNER }

/** Presentation only: an unavailable license check is not a negative entitlement.
 * Authorization continues to use the account's resolved LicenseLevel. */
internal enum class LicensePresentation { CHECKING, UNAVAILABLE, UNLICENSED, LICENSED, OWNER }

internal object LicensePresentationPolicy {
    fun resolve(level: LicenseLevel, confirmed: Boolean?): LicensePresentation = when {
        level == LicenseLevel.OWNER -> LicensePresentation.OWNER
        confirmed == null -> LicensePresentation.CHECKING
        !confirmed -> LicensePresentation.UNAVAILABLE
        level == LicenseLevel.PREMIUM -> LicensePresentation.LICENSED
        else -> LicensePresentation.UNLICENSED
    }
}

data class ServerLicenseRecord(
    val uid: String,
    val emailLower: String,
    val status: String,
    val kind: String,
    val expiresAtEpochMillis: Long?,
    val verifiedFromServer: Boolean
)

object LicenseAccessPolicy {
    const val PREMIUM_CLAIM = "license_active"

    fun normalizeEmail(email: String?): String? =
        email?.trim()?.let { Normalizer.normalize(it, Normalizer.Form.NFKC) }
            ?.lowercase(Locale.ROOT)?.takeIf { it.contains("@") }

    @Suppress("UNUSED_PARAMETER") // Keep compatibility with existing callers; role is not provider-specific.
    fun resolve(
        uid: String?,
        email: String?,
        emailVerified: Boolean,
        providerIds: Collection<String>,
        signedClaims: Map<String, Any?>,
        license: ServerLicenseRecord?,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): LicenseLevel {
        if (uid.isNullOrBlank() || !emailVerified || normalizeEmail(email) == null)
            return LicenseLevel.FREE
        if (OwnerFunctionalTestPolicy.hasRole(signedClaims))
            return LicenseLevel.OWNER
        val verifiedEmail = normalizeEmail(email) ?: return LicenseLevel.FREE
        val validUntil = license?.expiresAtEpochMillis
        if (signedClaims[PREMIUM_CLAIM] == true &&
            license != null && license.verifiedFromServer &&
            license.uid == uid && license.emailLower == verifiedEmail &&
            license.status == "active" &&
            when (license.kind) {
                "perpetual" -> validUntil == null || validUntil > nowEpochMillis
                "subscription" -> validUntil != null && validUntil > nowEpochMillis
                else -> false
            }
        ) return LicenseLevel.PREMIUM
        return LicenseLevel.FREE
    }
}

/** DTC detail access requires a confirmed real account even when rollout restrictions are disabled. */
internal object DtcDetailAccessPolicy {
    fun permits(level: LicenseLevel, confirmed: Boolean?, uid: String?, simulation: Boolean): Boolean =
        !simulation && confirmed == true && !uid.isNullOrBlank() &&
            (level == LicenseLevel.PREMIUM || level == LicenseLevel.OWNER)
}
