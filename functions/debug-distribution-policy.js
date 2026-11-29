"use strict";
const { isRecentAuthTime, isSessionRevoked, isVerifiedGoogleSession } = require("./account-policy");

const MAX_BYTES = 512 * 1024 * 1024;
const CHUNK_BYTES = 512 * 1024;
const MAX_SESSION_AGE = 3600;
const TARGETS = Object.freeze({
  android: Object.freeze(["universal"]),
  windows: Object.freeze(["x64", "x86"]),
  linux: Object.freeze(["amd64", "arm64", "armhf"])
});
const isRecord = v => v !== null && typeof v === "object" && !Array.isArray(v);
const exactKeys = (obj, keys) => isRecord(obj) &&
  Object.keys(obj).length === keys.length && keys.every(k => Object.hasOwn(obj, k));
const sha = v => typeof v === "string" && /^[a-f0-9]{64}$/.test(v);
const commit = v => typeof v === "string" && /^[a-f0-9]{40}$/.test(v);
const generation = v => typeof v === "string" && /^[1-9][0-9]{0,19}$/.test(v);
const version = v => typeof v === "string" && /^(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})$/.test(v);

function allowedOwner(uid, token, currentUser, now) {
  return typeof uid === "string" && uid.length > 0 && currentUser?.uid === uid &&
    currentUser.disabled === false && currentUser.emailVerified === true &&
    token?.owner_functional_tests === true && currentUser.customClaims?.owner_functional_tests === true &&
    isVerifiedGoogleSession(token) && Array.isArray(currentUser.providerData) &&
    currentUser.providerData.some(p => p.providerId === "google.com") &&
    Number.isSafeInteger(now) && isRecentAuthTime(token.auth_time, now, MAX_SESSION_AGE) &&
    !isSessionRevoked(currentUser.tokensValidAfterTime, token.auth_time);
}

function target(input) {
  if (!exactKeys(input, ["platform", "architecture"]) ||
      !Object.hasOwn(TARGETS, input.platform) || !TARGETS[input.platform].includes(input.architecture))
    throw new Error("Unsupported platform or architecture.");
  return { platform: input.platform, architecture: input.architecture };
}
function prefix(t) {
  return "private-debug/v1/" + t.platform + "/" + t.architecture + "/";
}
function expectedName(t, v) {
  if (t.platform === "android") return "CamaroDiag-debug.apk";
  if (t.platform === "windows") return "CamaroDiag-J2534-Bridge-Setup-debug-win-" + t.architecture + ".exe";
  return "camarodiag-native-j1979-desktop_" + v + "_" + t.architecture + ".deb";
}

function manifest(raw, t, now) {
  if (!exactKeys(raw, ["schema", "channel", "platform", "architecture", "version", "versionCode",
    "commit", "name", "size", "sha256", "generation", "createdAt", "expiresAt"]) ||
    raw.schema !== "CD-DEBUG-1" || raw.channel !== "debug" ||
    raw.platform !== t.platform || raw.architecture !== t.architecture ||
    !version(raw.version) || !commit(raw.commit) || !sha(raw.sha256) || !generation(raw.generation) ||
    raw.name !== expectedName(t, raw.version) ||
    !Number.isSafeInteger(raw.size) || raw.size <= 0 || raw.size > MAX_BYTES ||
    (t.platform === "android" ? !Number.isSafeInteger(raw.versionCode) || raw.versionCode <= 0 ||
      raw.versionCode > 2100000000 : raw.versionCode !== null) ||
    !Number.isSafeInteger(raw.createdAt) || !Number.isSafeInteger(raw.expiresAt) ||
    raw.createdAt > now || raw.createdAt <= 0 || raw.expiresAt <= now ||
    raw.expiresAt <= raw.createdAt || raw.expiresAt - raw.createdAt > 30 * 86400)
    throw new Error("Invalid or expired private Debug manifest.");
  return Object.freeze({ ...raw });
}
function objectName(t, m) { return prefix(t) + m.commit + "/" + m.name; }
function chunkRequest(input) {
  if (!exactKeys(input, ["platform", "architecture", "commit", "generation", "offset"]) ||
      !commit(input.commit) || !generation(input.generation) ||
      !Number.isSafeInteger(input.offset) || input.offset < 0 || input.offset % CHUNK_BYTES !== 0)
    throw new Error("Invalid private Debug range.");
  return { target: target({platform:input.platform, architecture:input.architecture}),
    commit:input.commit, generation:input.generation, offset:input.offset };
}
function chunkRange(request, m) {
  if (request.commit !== m.commit || request.generation !== m.generation || request.offset >= m.size)
    throw new Error("Private Debug build changed or range invalid.");
  return { start:request.offset, end:Math.min(request.offset + CHUNK_BYTES, m.size) - 1 };
}
module.exports = { allowedOwner, target, prefix, manifest, objectName, chunkRequest, chunkRange, CHUNK_BYTES };
