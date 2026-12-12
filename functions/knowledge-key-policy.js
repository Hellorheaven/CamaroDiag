"use strict";
// Planned owner-only release-key service; no Firebase export or secret provision
// is performed by this module. No keys, tokens or vehicle data are logged.
const { isSessionRevoked, isValidAuthTime, isAccountOwner } = require("./account-policy");
const KEY_ID = /^[a-f0-9]{32}$/;
function failure(code) {
  const err = new Error("Knowledge key unavailable");
  err.code = code;
  throw err;
}
function canonicalKey(value) {
  if (typeof value !== "string" || !/^[A-Za-z0-9+/]{43}=$/.test(value)) return false;
  const bytes = Buffer.from(value,"base64");
  try { return bytes.length === 32 && bytes.toString("base64") === value; }
  finally { bytes.fill(0); }
}
/** Dependency injected for tests. Configure with authenticated callable + enforced App Check. */
async function resolveKnowledgeKey(request, {getUser,readKeyConfig,nowSeconds}) {
  if (!request?.app || !request.auth?.uid) failure("unauthenticated");
  const authTime = request.auth.token?.auth_time;
  const now = nowSeconds();
  if (!isValidAuthTime(authTime) || authTime > now) failure("unauthenticated");
  const data = request.data;
  if (!data || typeof data !== "object" || Array.isArray(data) ||
      Object.keys(data).sort().join(",") !== "contentKeyId,sequence" ||
      typeof data.contentKeyId !== "string" || !KEY_ID.test(data.contentKeyId) ||
      !Number.isSafeInteger(data.sequence) || data.sequence <= 0) failure("invalid-argument");
  const user = await getUser(request.auth.uid);
  if (!user || user.uid !== request.auth.uid || user.disabled ||
      !user.emailVerified || !user.email || !isAccountOwner(user) ||
      isSessionRevoked(user.tokensValidAfterTime,authTime)) failure("permission-denied");
  // Only release keys explicitly admitted by the maintainer; no wildcard keys.
  // Read only after authorization; no license auto-grant or Firestore write.
  const config = await readKeyConfig();
  const matches = Array.isArray(config?.releases) ? config.releases.filter(r =>
    r && r.active === true && r.contentKeyId === data.contentKeyId && r.sequence === data.sequence) : [];
  if (matches.length !== 1 || !canonicalKey(matches[0].key)) failure("not-found");
  return {contentKeyId:data.contentKeyId,sequence:data.sequence,key:matches[0].key};
}
module.exports = {resolveKnowledgeKey};
