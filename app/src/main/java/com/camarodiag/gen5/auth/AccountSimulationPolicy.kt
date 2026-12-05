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
            // Do not elevate an actually unlicensed administrator to real paid operations.
            AccountSimulationProfile.LICENSED -> if (real == LicenseLevel.FREE)
                LicenseLevel.FREE else LicenseLevel.PREMIUM
        }

    fun restrictionsEnabled(profile: AccountSimulationProfile, rolloutEnabled: Boolean): Boolean =
        rolloutEnabled || profile != AccountSimulationProfile.REAL
}
