"use strict";
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getAuth } = require("firebase-admin/auth");
const { getStorage } = require("firebase-admin/storage");
const { allowedOwner, target, prefix, manifest, objectName, chunkRequest, chunkRange, CHUNK_BYTES } =
  require("./debug-distribution-policy");

// No signed download URL, public GitHub URL or bearer storage token is returned.
// A fresh server-side owner decision is mandatory for every metadata or range call.
const options = { region:"europe-west1", enforceAppCheck:false, timeoutSeconds:30, maxInstances:5 };
const now = () => Math.floor(Date.now() / 1000);
async function authorize(request) {
  if (!request.auth?.uid) throw new HttpsError("unauthenticated", "Owner sign-in required.");
  let current;
  try { current = await getAuth().getUser(request.auth.uid); }
  catch (error) {
    if (error?.code === "auth/user-not-found") throw new HttpsError("permission-denied", "Owner required.");
    throw new HttpsError("unavailable", "Owner verification unavailable.");
  }
  if (!allowedOwner(request.auth.uid, request.auth.token, current, now()))
    throw new HttpsError("permission-denied", "Owner required.");
}
function invalid(fn) {
  try { return fn(); } catch { throw new HttpsError("invalid-argument", "Invalid Debug request."); }
}
async function load(t) {
  const bucket = getStorage().bucket();
  const latest = bucket.file(prefix(t) + "manifest.json");
  let metadata;
  try { [metadata] = await latest.getMetadata(); }
  catch (e) {
    if (Number(e?.code) === 404) return null;
    throw new HttpsError("unavailable", "Debug catalogue unavailable.");
  }
  try {
    const n = Number(metadata.size);
    if (!Number.isSafeInteger(n) || n <= 0 || n > 16384) throw Error("manifest size");
    const fixed = bucket.file(latest.name, { generation:metadata.generation });
    const [bytes] = await fixed.download();
    if (bytes.length !== n) throw Error("manifest size changed");
    const m = manifest(JSON.parse(bytes.toString("utf8")), t, now());
    const file = bucket.file(objectName(t,m), { generation:m.generation });
    const [actual] = await file.getMetadata();
    if (String(actual.generation) !== m.generation || Number(actual.size) !== m.size ||
        actual.metadata?.sha256 !== m.sha256 ||
        actual.metadata?.firebaseStorageDownloadTokens)
      throw Error("object metadata mismatch");
    return { m, file };
  } catch { throw new HttpsError("unavailable", "No verified private Debug build available."); }
}
const getPrivateDebugBuild = onCall(options, async request => {
  await authorize(request);
  const t = invalid(() => target(request.data));
  const result = await load(t);
  await authorize(request);
  return result ? { status:"available", build:result.m, chunkBytes:CHUNK_BYTES } : { status:"empty" };
});
const readPrivateDebugChunk = onCall(options, async request => {
  await authorize(request);
  const query = invalid(() => chunkRequest(request.data));
  const result = await load(query.target);
  if (!result) throw new HttpsError("not-found", "Debug build unavailable.");
  const range = invalid(() => chunkRange(query, result.m));
  try {
    const [bytes] = await result.file.download({ start:range.start, end:range.end, validation:false });
    if (bytes.length !== range.end-range.start+1) throw Error("range length mismatch");
    await authorize(request);
    return { offset:range.start, length:bytes.length, generation:result.m.generation,
      data:bytes.toString("base64"), complete:range.end+1===result.m.size };
  } catch (error) {
    if (error instanceof HttpsError) throw error;
    throw new HttpsError("unavailable", "Debug download interrupted.");
  }
});
module.exports = { getPrivateDebugBuild, readPrivateDebugChunk };
