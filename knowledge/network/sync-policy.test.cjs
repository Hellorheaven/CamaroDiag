"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const {planSynchronization}=require("./sync-policy.cjs");
const hash="a".repeat(64),other="b".repeat(64);
test("events lead to newer signed package verification, never direct install",()=>{
  assert.deepEqual(planSynchronization({sequence:2,manifestSha256:hash},{sequence:3,manifestSha256:other}),
    {action:"fetch_verify_install",sequence:3,manifestSha256:other});
});
test("duplicate events, sequence conflicts, stale or malformed heads are handled safely",()=>{
  const local={sequence:3,manifestSha256:hash};
  assert.equal(planSynchronization(local,{sequence:3,manifestSha256:hash}).action,"none");
  assert.equal(planSynchronization(local,{sequence:3,manifestSha256:other}).reason,"sequence_conflict");
  assert.equal(planSynchronization(local,{sequence:2,manifestSha256:other}).reason,"rollback");
  assert.equal(planSynchronization(local,{sequence:4,manifestSha256:"invalid"}).reason,"invalid_head");
});
