"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const { eligibleFirebaseOwner } = require("./connector-first-install-owner-policy");

const nowSeconds = 1795980000;
const uid = "existing-owner-firebase-uid";
const token = {
  owner_functional_tests: true,
  auth_time: nowSeconds - 60,
  email_verified: true,
  firebase: { sign_in_provider: "google.com" }
};
const currentUser = {
  uid, disabled: false, emailVerified: true, email: "owner@example.invalid",
  customClaims: { owner_functional_tests: true },
  providerData: [{ providerId: "google.com" }],
  tokensValidAfterTime: new Date((nowSeconds - 120) * 1000).toISOString()
};
const check = (overrides = {}) =>
  eligibleFirebaseOwner({ uid, token, currentUser, nowSeconds, ...overrides });

test("existing Firebase owner custom claim admits eligibility only", () => {
  assert.equal(check(), true);
  assert.equal(check({ uid: "other" }), false);
});
test("there is no separate two-account allowlist", () => {
  for (const otherUid of ["first-existing-owner", "second-existing-owner"]) {
    assert.equal(check({ uid: otherUid, currentUser: { ...currentUser, uid: otherUid } }), true);
  }
});
test("both historic role claims grant equal eligibility; Premium alone is insufficient", () => {
  assert.equal(check({ token: { ...token, owner_functional_tests: false, admin_accounts: true } }), true);
  assert.equal(check({ currentUser: { ...currentUser, customClaims: { admin_accounts: true } } }), true);
  assert.equal(check({ token: { ...token, owner_functional_tests: false, premium: true } }), false);
  assert.equal(check({ currentUser: { ...currentUser, customClaims: { premium: true } } }), false);
});
test("a stale token cannot reinstate revoked owner claim", () => {
  assert.equal(check({ currentUser: { ...currentUser, customClaims: {} } }), false);
  assert.equal(check({ token: { ...token, owner_functional_tests: false } }), false);
});
test("disabled, unverified or non-Google accounts fail closed", () => {
  assert.equal(check({ currentUser: { ...currentUser, disabled: true } }), false);
  assert.equal(check({ currentUser: { ...currentUser, emailVerified: false } }), false);
  assert.equal(check({ currentUser: { ...currentUser, providerData: [] } }), false);
  assert.equal(check({ token: { ...token, email_verified: false } }), false);
  assert.equal(check({ token: { ...token, firebase: { sign_in_provider: "password" } } }), false);
});
test("old, future, revoked and missing authentication sessions fail closed", () => {
  assert.equal(check({ token: { ...token, auth_time: nowSeconds - 301 } }), false);
  assert.equal(check({ token: { ...token, auth_time: nowSeconds + 1 } }), false);
  assert.equal(check({ token: { ...token, auth_time: undefined } }), false);
  assert.equal(check({ currentUser: { ...currentUser, tokensValidAfterTime: new Date((nowSeconds - 30) * 1000).toISOString() } }), false);
});
