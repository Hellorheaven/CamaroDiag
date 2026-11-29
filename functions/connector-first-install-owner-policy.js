"use strict";
/**
 * Firebase Auth is the only first-install owner authority. This is a
 * read-only eligibility gate, never an operation or USB flash grant.
 */
const { isSessionRevoked, isVerifiedGoogleSession, isRecentAuthTime } =
    require("./account-policy");

const OWNER_CLAIM = "owner_functional_tests";
const MAX_SESSION_AGE_SECONDS = 300;

function eligibleFirebaseOwner({ uid, token, currentUser, nowSeconds }) {
  if (typeof uid !== "string" || !uid || !token || !currentUser ||
      currentUser.uid !== uid ||
      token[OWNER_CLAIM] !== true ||
      currentUser.customClaims?.[OWNER_CLAIM] !== true ||
      currentUser.disabled !== false ||
      currentUser.emailVerified !== true ||
      typeof currentUser.email !== "string" ||
      !currentUser.email.trim()) return false;

  if (!isVerifiedGoogleSession(token) ||
      !Array.isArray(currentUser.providerData) ||
      !currentUser.providerData.some(p => p.providerId === "google.com")) return false;

  if (!Number.isSafeInteger(nowSeconds) ||
      !isRecentAuthTime(token.auth_time, nowSeconds, MAX_SESSION_AGE_SECONDS) ||
      isSessionRevoked(currentUser.tokensValidAfterTime, token.auth_time)) return false;
  return true;
}

module.exports = { eligibleFirebaseOwner, OWNER_CLAIM, MAX_SESSION_AGE_SECONDS };
