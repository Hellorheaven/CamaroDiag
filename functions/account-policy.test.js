"use strict";
const assert = require("node:assert/strict");
const test = require("node:test");
const { displayLicenseWithoutLookup, isSessionRevoked, isVerifiedGoogleSession, isValidAuthTime, isRecentAuthTime } = require("./account-policy");

test("administrator can inspect unverified accounts without an entitlement read", () => {
  assert.deepEqual(displayLicenseWithoutLookup({disabled: false, emailVerified: false, email: "u@example.com"}),
    {licensed: false, source: "unverified", verified: false});
  assert.deepEqual(displayLicenseWithoutLookup({disabled: false, emailVerified: true, email: ""}),
    {licensed: false, source: "unverified", verified: false});
});
test("disabled account still appears in administration", () => {
  assert.deepEqual(displayLicenseWithoutLookup({disabled: true, emailVerified: true, email: "u@example.com"}),
    {licensed: false, source: "disabled", verified: true});
  assert.equal(displayLicenseWithoutLookup({disabled: false, emailVerified: true, email: "u@example.com"}), null);
});
test("rejected token cannot outlive the server revocation cutoff", () => {
  const boundary = "2026-11-22T09:00:00.000Z";
  const seconds = Date.parse(boundary) / 1000;
  assert.equal(isSessionRevoked(boundary, seconds - 1), true);
  assert.equal(isSessionRevoked(boundary, seconds), false);
  assert.equal(isSessionRevoked(boundary, seconds + 1), false);
  assert.equal(isSessionRevoked(boundary, undefined), true);
  assert.equal(isSessionRevoked("unparseable", seconds + 10), true);
  assert.equal(isSessionRevoked(undefined, seconds - 1), false);
});

test("Firebase auth_time must be a positive numeric epoch, never coerced from missing values", () => {
  const timestamp = 1795344000;
  assert.equal(isValidAuthTime(timestamp), true);
  for (const invalid of [null, undefined, "", "1795344000", 0, -1, 1.5, NaN, Infinity, {}]) {
    assert.equal(isValidAuthTime(invalid), false);
    assert.equal(isSessionRevoked("2026-11-22T09:00:00.000Z", invalid), true);
  }
});

test("administration requires a verified current Google sign-in, not merely a linked Google provider", () => {
  assert.equal(isVerifiedGoogleSession({
    email_verified: true, firebase: {sign_in_provider: "google.com"}
  }), true);
  assert.equal(isVerifiedGoogleSession({
    email_verified: true, firebase: {sign_in_provider: "password"}
  }), false);
  assert.equal(isVerifiedGoogleSession({
    email_verified: false, firebase: {sign_in_provider: "google.com"}
  }), false);
  assert.equal(isVerifiedGoogleSession({ email_verified: true }), false);
});

test("administration freshness rejects invalid, future and stale authentication epochs", () => {
  const now = 1795344000;
  assert.equal(isRecentAuthTime(now, now, 300), true);
  assert.equal(isRecentAuthTime(now - 300, now, 300), true);
  assert.equal(isRecentAuthTime(now - 301, now, 300), false);
  assert.equal(isRecentAuthTime(now + 1, now, 300), false);
  assert.equal(isRecentAuthTime(String(now), now, 300), false);
});

const { mayDeleteAccount } = require("./account-policy");
test("account deletion protects caller, owner and administrators", () => {
  assert.equal(mayDeleteAccount("actor", {uid: "other"}), true);
  for (const target of [null, {}, {uid: "actor"}, {uid:"other",customClaims:{owner_functional_tests:true}}, {uid:"other",customClaims:{admin_accounts:true}}])
    assert.equal(mayDeleteAccount("actor", target), false);
  assert.equal(mayDeleteAccount("", {uid:"other"}), false);
});

test("verified current account role is independent of OBD and sign-in provider", () => {
  const { isAccountAdministrator } = require("./account-policy");
  for (const role of ["admin_accounts", "owner_functional_tests"]) {
    const user = { disabled: false, emailVerified: true, customClaims: { [role]: true } };
    assert.equal(isAccountAdministrator(user), true);
    assert.equal(isAccountAdministrator({ ...user, disabled: true }), false);
    assert.equal(isAccountAdministrator({ ...user, emailVerified: false }), false);
    assert.equal(isAccountAdministrator({ ...user, customClaims: { [role]: "true" } }), false);
  }
  assert.equal(isAccountAdministrator({ emailVerified: true }), false);
  assert.equal(isAccountAdministrator(null), false);
});

test("owner license and local diagnostics are independent of sign-in provider, unlike remote first install", () => {
  const { isAccountOwner } = require("./account-policy");
  for (const providerId of ["password", "google.com"]) {
    const owner = { emailVerified: true, disabled: false,
      providerData: [{ providerId }], customClaims: { owner_functional_tests: true } };
    assert.equal(isAccountOwner(owner), true);
    assert.equal(isAccountOwner({ ...owner, disabled: true }), false);
    assert.equal(isAccountOwner({ ...owner, emailVerified: false }), false);
  }
  assert.equal(isAccountOwner({ emailVerified: true, customClaims: { admin_accounts: true } }), true);
  assert.equal(isAccountOwner({ emailVerified: true, customClaims: { owner_functional_tests: "true" } }), false);
});

test("peer role management treats both historical role claims identically", () => {
  const { mayEditAccount, hasAdministratorRole, updatedAdministratorClaims } = require("./account-policy");
  assert.equal(mayEditAccount("admin", {uid:"ordinary"}), true);
  for (const role of ["admin_accounts", "owner_functional_tests"]) {
    const target = {uid:"peer", customClaims:{[role]:true}};
    assert.equal(mayEditAccount("admin", target), true);
    assert.equal(mayDeleteAccount("admin", target), false);
    assert.equal(hasAdministratorRole(target.customClaims), true);
    const removed = updatedAdministratorClaims({...target.customClaims, unrelated:true}, false);
    assert.deepEqual(removed, {unrelated:true});
    assert.equal(hasAdministratorRole(removed), false);
  }
  for (const target of [null, {}, {uid:"admin"}])
    assert.equal(mayEditAccount("admin", target), false);
  assert.deepEqual(updatedAdministratorClaims({owner_functional_tests:true,admin_accounts:true,other:7}, false), {other:7});
  assert.deepEqual(updatedAdministratorClaims({owner_functional_tests:true,other:7}, true), {admin_accounts:true,other:7});
  assert.equal(hasAdministratorRole({license_active:true}), false);
});
