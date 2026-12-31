"use strict";
// First-use choice, distinct from confirming a repair. No implicit consent.
const NOTICE_VERSION="community-sharing-v1";
const PURPOSE="confirmed_technical_knowledge";
function participationAllowed(record,subject){
  return typeof subject==="string"&&subject.length>0&&record?.subject===subject&&
    record.noticeVersion===NOTICE_VERSION&&record.purpose===PURPOSE&&
    record.enabled===true&&Number.isSafeInteger(record.revision)&&record.revision>0&&
    Number.isSafeInteger(record.acceptedAt)&&record.acceptedAt>0;
}
// Server adapter must persist atomically, recording the shown notice version,
// explicit button choice and server time. Increment revision on each change.
// Revocation cancels unpublished proposals/outbox entries; never auto-resume
// an old proposal merely because the user opts in again.
function participationChange(input,actor,store,now){
  if(!actor?.subject||actor.verified!==true||actor.enabled!==true||
    !Number.isSafeInteger(now)||now<=0)throw new Error("not_authorized");
  if(!input||Object.keys(input).sort().join(",")!=="choice,noticeVersion"||
    !["enable","disable"].includes(input.choice)||
    input.noticeVersion!==NOTICE_VERSION)throw new Error("explicit_choice_required");
  return store.changeParticipation({subject:actor.subject,noticeVersion:NOTICE_VERSION,
    purpose:PURPOSE,enabled:input.choice==="enable",changedAt:now,
    cancelUnpublished:input.choice==="disable"});
}
module.exports={NOTICE_VERSION,PURPOSE,participationAllowed,participationChange};
