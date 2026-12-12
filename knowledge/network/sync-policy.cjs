"use strict";
// Shared transport contract: SSE/WebSocket events are wake-up hints, never
// authority to install a release. Authenticated HTTPS retrieves the signed head.
function planSynchronization(local,head){
  const validSequence=v=>Number.isSafeInteger(v)&&v>=0;
  if(!local||!head||!validSequence(local.sequence)||!validSequence(head.sequence)||
    typeof head.manifestSha256!=="string"||!/^[a-f0-9]{64}$/.test(head.manifestSha256))
    return {action:"keep_last_valid",reason:"invalid_head"};
  if(local.sequence>head.sequence)
    return {action:"keep_last_valid",reason:"rollback"};
  if(local.sequence===head.sequence)
    return local.manifestSha256===head.manifestSha256
      ?{action:"none",reason:"up_to_date"}
      :{action:"keep_last_valid",reason:"sequence_conflict"};
  return {action:"fetch_verify_install",sequence:head.sequence,manifestSha256:head.manifestSha256};
}
// The transport must authenticate session and entitlement; the installer must
// independently verify the signed manifest, expected hash, key authorization,
// AES-GCM tag, size bounds and schema before atomic import. No content in events.
module.exports={planSynchronization};
