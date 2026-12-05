package com.camarodiag.gen5.auth

/** Local, deliberately non-persistent role preview. Never alter Firebase claims. */
enum class AccountSimulationProfile { REAL, LICENSED, STANDARD }

object AccountSimulationPolicy {
    fun effectiveProfile(requested: AccountSimulationProfile, authorized: Boolean): AccountSimulationProfile =
        if (authorized) requested else AccountSimulationProfile.REAL

    fun effectiveLevel(real: LicenseLevel, profile: AccountSimulationProfile): LicenseLevel =
        when (profile) {
            AccountSimulationProfile.REAL -> real
            AccountSimulationProfile.STANDARD -> LicenseLevel.FREE
            // Authorized local simulation only: no purchase, grant or server claim.
            AccountSimulationProfile.LICENSED -> LicenseLevel.PREMIUM
        }

    fun restrictionsEnabled(profile: AccountSimulationProfile, rolloutEnabled: Boolean): Boolean =
        rolloutEnabled || profile != AccountSimulationProfile.REAL
}

/** One immutable publication for the UI and background diagnostic operations.
 * An entitlement is never transferable to another authenticated account. */
internal data class AccountAccessSnapshot(
    val uid: String? = null,
    val level: LicenseLevel = LicenseLevel.FREE,
    val profile: AccountSimulationProfile = AccountSimulationProfile.REAL,
    val confirmed: Boolean? = null
) {
    fun forAccount(activeUid: String?, firebaseUid: String?): AccountAccessSnapshot =
        if (uid != null && uid == activeUid && uid == firebaseUid) this else AccountAccessSnapshot()

    fun permitsPremium(rolloutEnabled: Boolean): Boolean =
        uid != null && (!AccountSimulationPolicy.restrictionsEnabled(profile, rolloutEnabled) ||
            level != LicenseLevel.FREE)

    companion object {
        fun fromGate(uid: String?, level: LicenseLevel, profile: AccountSimulationProfile,
            confirmed: Boolean?): AccountAccessSnapshot {
            if (uid.isNullOrBlank()) return AccountAccessSnapshot()
            // Never retain owner privileges in a preview, even if an inconsistent
            // caller supplied the real role rather than the effective role.
            val effective = AccountSimulationPolicy.effectiveLevel(level, profile)
            return AccountAccessSnapshot(uid, effective, profile, confirmed)
        }
    }
}
