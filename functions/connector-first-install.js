"use strict";
/**
 * Owner eligibility preflight shared by Android/Windows/Linux clients.
 * NEVER grants flashing rights or makes USB/ESP32 writes.
 */
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getAuth } = require("firebase-admin/auth");
const { eligibleFirebaseOwner } = require("./connector-first-install-owner-policy");

const checkConnectorFirstInstallOwner = onCall(
  {
    region: "europe-west1",
    minInstances: 0,
    maxInstances: 3,
    // Desktop Linux and Windows clients may not carry Android App Check.
    // Authenticated Firebase ID tokens and freshly read owner claims are mandatory.
    enforceAppCheck: false
  },
  async request => {
    if (!request.auth?.uid)
      throw new HttpsError("unauthenticated", "Firebase sign-in required.");
    let user;
    try {
      user = await getAuth().getUser(request.auth.uid);
    } catch (error) {
      if (error?.code === "auth/user-not-found")
        throw new HttpsError("permission-denied", "Owner account required.");
      throw error;
    }
    if (!eligibleFirebaseOwner({
      uid: request.auth.uid, token: request.auth.token,
      currentUser: user, nowSeconds: Math.floor(Date.now() / 1000)
    })) throw new HttpsError("permission-denied", "Owner account required.");

    return {
      ownerEligibilityVerified: true,
      firstInstallFlashAuthorized: false,
      reason: "LOCAL_USB_AND_IMAGE_CHECKS_REQUIRED"
    };
  }
);

module.exports = { checkConnectorFirstInstallOwner };
