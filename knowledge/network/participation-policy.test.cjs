"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const {NOTICE_VERSION,PURPOSE,participationAllowed,participationChange}=require("./participation-policy.cjs");
const actor={subject:"fixture",verified:true,enabled:true};
const record={subject:"fixture",noticeVersion:NOTICE_VERSION,purpose:PURPOSE,enabled:true,revision:1,acceptedAt:1};
test("explicit standing authorization is account and notice scoped",()=>{
  assert.equal(participationAllowed(record,actor.subject),true);
  for(const candidate of [null,{...record,enabled:false},{...record,noticeVersion:"old"},{...record,purpose:"other"},{...record,acceptedAt:0},{...record,revision:0}])
    assert.equal(participationAllowed(candidate,actor.subject),false);
  assert.equal(participationAllowed(record,"other"),false);
});
test("first-use choice and revocation are explicit",async()=>{
  const store={changeParticipation:async x=>x};
  assert.throws(()=>participationChange({noticeVersion:NOTICE_VERSION},actor,store,1));
  assert.throws(()=>participationChange({choice:"enable",noticeVersion:"old"},actor,store,1));
  assert.throws(()=>participationChange({choice:"enable",noticeVersion:NOTICE_VERSION},{...actor,verified:false},store,1));
  const enabled=await participationChange({choice:"enable",noticeVersion:NOTICE_VERSION},actor,store,1);
  assert.equal(enabled.enabled,true);
  const revoked=await participationChange({choice:"disable",noticeVersion:NOTICE_VERSION},actor,store,2);
  assert.equal(revoked.enabled,false);
  assert.equal(revoked.cancelUnpublished,true);
});
