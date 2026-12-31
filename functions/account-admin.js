"use strict";
/**
 * Firebase-only account administration. NEVER trust a client supplied role.
 * Deployment is a separate, explicitly authorised step.
 */
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

const region = "europe-west1";
// Do not require attestation until real debug/release validation succeeds.
const ENFORCE_APP_CHECK = process.env.CAMARODIAG_ENFORCE_APP_CHECK === "true";
const { licenseStatus } = require("./license-status");
const { isSessionRevoked, displayLicenseWithoutLookup, isAccountAdministrator, mayDeleteAccount, mayEditAccount, hasAdministratorRole, updatedAdministratorClaims } = require("./account-policy");

function adminIdentity(request) {
    if (!request.auth?.uid)
        throw new HttpsError("unauthenticated", "Connexion requise.");
    // The current account properties are authoritative in requireCurrentAdmin.
    return request.auth.uid;
}

async function requireCurrentAdmin(uid, authTime) {
    // A revoked custom claim in an older token is insufficient to authorize.
    const user = await getAuth().getUser(uid);
    if (!Number.isSafeInteger(authTime) || authTime <= 0 ||
        authTime > Math.floor(Date.now() / 1000) ||
        isSessionRevoked(user.tokensValidAfterTime, authTime))
        throw new HttpsError("unauthenticated", "Session révoquée. Reconnectez-vous.");
    if (!isAccountAdministrator(user))
        throw new HttpsError("permission-denied", "Compte administrateur non autorisé.");
}

async function visibleAccount(user) {
    // Disabled accounts cannot invoke licenseStatus; admins must still be
    // able to review/reactivate them and inspect their last license choice.
    const localStatus = displayLicenseWithoutLookup(user);
    if (localStatus) return { ...publicUser(user), license: localStatus };
    try {
        const license = await licenseStatus(user.uid, { allowOwnerEntitlement: true });
        return { ...publicUser(user), license };
    } catch (error) {
        // A Firestore/license lookup failure is not an account permission denial.
        // Show the Auth account and an unknown license; don't offer a false NO.
        console.warn("Account administration license lookup failed", error?.code || "unknown");
        return { ...publicUser(user), license: { licensed: null, source: "unavailable", verified: false } };
    }
}

function publicUser(user) {
    return {
        uid: user.uid,
        email: user.email || "",
        emailVerified: user.emailVerified === true,
        disabled: user.disabled === true,
        providers: user.providerData.map(p => p.providerId),
        administrator: hasAdministratorRole(user.customClaims),
        functionalTests: hasAdministratorRole(user.customClaims)
    };
}

// Bounded pages; listing does not grant licenses or expose auth tokens.
exports.adminListAccounts = onCall({ region, enforceAppCheck: ENFORCE_APP_CHECK, minInstances: 0, maxInstances: 3 }, async request => {
    const actor = adminIdentity(request);
    await requireCurrentAdmin(actor, request.auth.token.auth_time);
    const verifyFirestore = request.data?.verifyFirestore;
    if (verifyFirestore !== undefined && typeof verifyFirestore !== "boolean")
        throw new HttpsError("invalid-argument", "Invalid Firestore verification flag.");
    const token = request.data?.pageToken;
    if (token !== undefined && (typeof token !== "string" || !token.length || token.length > 4096))
        throw new HttpsError("invalid-argument", "Invalid page token.");
    const page = await getAuth().listUsers(25, token);
    const accounts = await Promise.all(page.users.map(visibleAccount));
    await requireCurrentAdmin(actor, request.auth.token.auth_time);
    // Explicit owner diagnostic only: a missing document is a successful read.
    // Never create a license or disclose the document contents in this probe.
    let firestoreReadVerified;
    if (verifyFirestore === true) {
        try {
            await getFirestore().collection("licenses").doc(actor).get();
            firestoreReadVerified = true;
        } catch (error) {
            console.warn("Firestore diagnostic read failed", error?.code || "unknown");
            firestoreReadVerified = false;
        }
        await requireCurrentAdmin(actor, request.auth.token.auth_time);
    }
    return { accounts, nextPageToken: page.pageToken || null,
        ...(verifyFirestore === true ? { firestoreReadVerified } : {}) };
});

exports.adminGetAccount = onCall({ region, enforceAppCheck: ENFORCE_APP_CHECK, minInstances: 0, maxInstances: 3 }, async request => {
    const actor = adminIdentity(request);
    await requireCurrentAdmin(actor, request.auth.token.auth_time);
    const email = request.data?.email;
    if (typeof email !== "string" || email.length > 254 ||
        !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))
        throw new HttpsError("invalid-argument", "Adresse e-mail invalide.");
    try {
        const user = await getAuth().getUserByEmail(email.trim().toLowerCase());
        const account = await visibleAccount(user);
        await requireCurrentAdmin(actor, request.auth.token.auth_time);
        return { account };
    } catch (e) {
        if (e.code === "auth/user-not-found")
            throw new HttpsError("not-found", "Compte introuvable.");
        throw e;
    }
});

exports.adminUpdateAccount = onCall({ region, enforceAppCheck: ENFORCE_APP_CHECK, minInstances: 0, maxInstances: 3 }, async request => {
    const actor = adminIdentity(request);
    await requireCurrentAdmin(actor, request.auth.token.auth_time);
    const { uid, action, value } = request.data || {};
    if (typeof uid !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(uid))
        throw new HttpsError("invalid-argument", "UID invalide.");
    if (!["disable", "revoke_sessions", "administrator", "license", "delete"].includes(action))
        throw new HttpsError("invalid-argument", "Action non autorisée.");
    if (uid === actor)
        throw new HttpsError("failed-precondition", "Modification de son propre compte interdite.");
    const auth = getAuth();
    // Recheck the actor immediately before retrieving current target roles.
    // Do not infer either role from the client or the older list response.
    await requireCurrentAdmin(actor, request.auth.token.auth_time);
    const target = await auth.getUser(uid);
    if (!mayEditAccount(actor, target))
        throw new HttpsError("permission-denied", "Modification de son propre compte interdite.");
    if (action === "delete") {
        if (value !== true || !mayDeleteAccount(actor, target))
            throw new HttpsError("failed-precondition", "Suppression non autorisée.");
        await requireCurrentAdmin(actor, request.auth.token.auth_time);
        // Re-read target claims before deleting; no client-provided role is trusted.
        const latest = await auth.getUser(uid);
        if (!mayDeleteAccount(actor, latest))
            throw new HttpsError("failed-precondition", "Compte protégé.");
        await auth.deleteUser(uid);
        // Keep the historical license document (including purchase records).
        // Authentication is deleted; this does not erase local vehicle data.
        return { deletedUid: uid };
    } else if (action === "license") {
        if (typeof value !== "boolean")
            throw new HttpsError("invalid-argument", "Valeur booléenne requise.");
        if (hasAdministratorRole(target.customClaims))
            throw new HttpsError("failed-precondition", "Un administrateur dispose déjà de tous les droits.");
        if (value && (target.disabled || !target.emailVerified || !target.email))
            throw new HttpsError("failed-precondition", "Un compte actif avec e-mail vérifié est requis.");
        await getFirestore().collection("licenses").doc(uid).set({
            uid,
            emailLower: (target.email || "").trim().toLowerCase(),
            manualOverride: value,
            manualChangedBy: actor,
            manualChangedAt: FieldValue.serverTimestamp()
        }, { merge: true });
    } else if (action === "disable") {
        if (typeof value !== "boolean")
            throw new HttpsError("invalid-argument", "Valeur booléenne requise.");
        if (hasAdministratorRole(target.customClaims) && value)
            throw new HttpsError("failed-precondition", "Retirez le rôle administrateur au préalable.");
        await auth.updateUser(uid, { disabled: value });
        if (value) await auth.revokeRefreshTokens(uid);
    } else if (action === "revoke_sessions") {
        await auth.revokeRefreshTokens(uid);
    } else {
        if (typeof value !== "boolean")
            throw new HttpsError("invalid-argument", "Valeur booléenne requise.");
        if (value && (target.disabled || !target.emailVerified))
            throw new HttpsError("failed-precondition", "Compte vérifié requis.");
        const claims = updatedAdministratorClaims(target.customClaims, value);
        await auth.setCustomUserClaims(uid, claims);
        // Removing a privilege invalidates outstanding sessions. Granting it
        // does not force a sign-out: the recipient can refresh their rights.
        if (!value) await auth.revokeRefreshTokens(uid);
    }
    return { account: await visibleAccount(await auth.getUser(uid)) };
});
