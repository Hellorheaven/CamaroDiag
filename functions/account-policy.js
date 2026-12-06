"use strict";

/**
 * Account status is visible to authorized administrators even if an
 * account has never verified its email address.
 * This is not a license grant and cannot unlock Premium.
 */
function displayLicenseWithoutLookup(user) {
  if (user.disabled === true)
    return { licensed: false, source: "disabled", verified: true };
  if (user.emailVerified !== true || !user.email)
    return { licensed: false, source: "unverified", verified: false };
  return null;
}

/** Require a real Firebase authentication epoch, not null/empty coercing to zero. */
function isValidAuthTime(value) {
  return typeof value === "number" && Number.isSafeInteger(value) && value > 0;
}

function isRecentAuthTime(value, nowSeconds, maxAgeSeconds) {
  return isValidAuthTime(value) && value <= nowSeconds && nowSeconds - value <= maxAgeSeconds;
}

/** Compare Firebase auth_time with the Admin SDK revocation boundary. */
function isSessionRevoked(tokensValidAfterTime, authTimeSeconds) {
  if (!tokensValidAfterTime) return false;
  const validAfterSeconds = Date.parse(tokensValidAfterTime) / 1000;
  // A malformed token cannot bypass a known revocation timestamp.
  if (!Number.isFinite(validAfterSeconds)) return true;
  return !isValidAuthTime(authTimeSeconds) || authTimeSeconds < validAfterSeconds;
}

function isVerifiedGoogleSession(token) {
  return token?.email_verified === true &&
    token?.firebase?.sign_in_provider === "google.com";
}

/** One privileged role. The historical owner claim is a compatibility alias,
 * not a second role. New grants use admin_accounts; revocations clear both. */
function hasAdministratorRole(claims) {
  return claims?.admin_accounts === true || claims?.owner_functional_tests === true;
}

function isAccountAdministrator(user) {
  return !!user && user.disabled !== true && user.emailVerified === true &&
    hasAdministratorRole(user.customClaims);
}

const isAccountOwner = isAccountAdministrator;

// A peer administrator may revoke the role of another administrator,
// regardless of which legacy claim granted it. Self-modification is forbidden.
function mayEditAccount(actorUid, target) {
  return typeof actorUid === "string" && !!actorUid && typeof target?.uid === "string" &&
    !!target.uid && target.uid !== actorUid;
}

function mayDeleteAccount(actorUid, target) {
  return mayEditAccount(actorUid, target) && !hasAdministratorRole(target.customClaims);
}

function updatedAdministratorClaims(previous, enabled) {
  const claims = { ...(previous || {}) };
  delete claims.owner_functional_tests;
  delete claims.admin_accounts;
  if (enabled === true) claims.admin_accounts = true;
  return claims;
}

module.exports = { hasAdministratorRole, updatedAdministratorClaims, isAccountOwner, isAccountAdministrator, mayEditAccount, mayDeleteAccount, displayLicenseWithoutLookup, isSessionRevoked, isVerifiedGoogleSession, isValidAuthTime, isRecentAuthTime };
