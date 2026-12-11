"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const {createHash}=require("node:crypto");
const {validateProposal,submitProposal,finalizeEvaluation}=require("./contribution-flow.cjs");
const {NOTICE_VERSION,PURPOSE}=require("./participation-policy.cjs");
const proposal={schema:"camarodiag-contribution-v2",requestId:"e028bbfd-2779-4ad8-b933-ef84ab4c4123",
  kind:"repair_confirmed",userConfirmed:true,vehicle:{make:"Chevrolet",model:"Camaro",year:2012,engine:"LFX",market:"Europe",module:"ECM"},
  dtcs:["P0300"],referenceIds:["fixture.reference"],observation:"Synthetic observation",resolution:"Synthetic resolution"};
const actor={subject:"fixture",verified:true,enabled:true,entitled:true};
const permission={subject:actor.subject,noticeVersion:NOTICE_VERSION,purpose:PURPOSE,enabled:true,revision:1,acceptedAt:1};
const checks={trustedEvaluator:true,risk:"low",uncertain:false,conflict:false,scopeEstablished:true,
  evidenceCorroborated:true,consistentWithReferences:true,privacyCleared:true,
  rightsCleared:true,noExecutableInstructions:true,notDuplicateOrAbusive:true};
test("intake rejects additional private fields, identifiers, absent consent and client approvals",()=>{
  assert.throws(()=>validateProposal({...proposal,vehicle:{...proposal.vehicle,vin:"fixture"}}));
  assert.throws(()=>validateProposal({...proposal,observation:"VIN 1G1ABCDEFG1234567"}));
  assert.throws(()=>validateProposal({...proposal,observation:"test@example.invalid"}));
  assert.throws(()=>validateProposal({...proposal,userConfirmed:false}));
  assert.throws(()=>validateProposal({...proposal,shareConsent:true}));
  assert.throws(()=>validateProposal({...proposal,assessment:checks}));
});
test("private admission uses deterministic idempotency digest; unentitled actor cannot reach store",async()=>{
  const calls=[];
  const store={readParticipation:async()=>permission,acceptOnce:async r=>{calls.push(r);return {status:r.status};}};
  await assert.rejects(submitProposal(proposal,{...actor,entitled:false},store,1));
  assert.equal(calls.length,0);
  await submitProposal(proposal,actor,store,1);
  await submitProposal(proposal,actor,store,2);
  assert.equal(calls[0].digest,calls[1].digest);
  assert.equal(calls[0].status,"pending_validation");
  assert.equal(calls[0].dailyLimit,20);
  assert.equal(calls[0].expectedParticipationRevision,1);
  await assert.rejects(submitProposal(proposal,actor,{...store,readParticipation:async()=>null},3),{code:"participation_disabled"});
  assert.equal(calls.length,2);
});
test("only conclusive evaluation queues publication; doubtful contributions remain private",async()=>{
  const store={readParticipation:async()=>permission,transitionEvaluation:async r=>r};
  const record={id:proposal.requestId,status:"pending_validation",revision:1,subject:actor.subject,participationRevision:1,digest:createHash("sha256").update(JSON.stringify(validateProposal(proposal))).digest("hex"),payload:proposal};
  const accepted=await finalizeEvaluation(record,checks,store);
  assert.equal(accepted.queuePublication,true);
  assert.equal(accepted.decision.executionAuthorized,false);
  const review=await finalizeEvaluation(record,{...checks,uncertain:true},store);
  assert.equal(review.queuePublication,false);
  assert.equal(review.decision.decision,"approval_required");
  for(const changed of [{...permission,enabled:false},{...permission,revision:2},null]){
    const result=await finalizeEvaluation(record,checks,{...store,readParticipation:async()=>changed});
    assert.equal(result.queuePublication,false);
    assert.equal(result.decision.decision,"rejected");
  }
  await assert.rejects(finalizeEvaluation({...record,status:"auto_accepted"},checks,store));
  await assert.rejects(finalizeEvaluation({...record,payload:{...proposal,resolution:"Changed"}},checks,store),{code:"payload_changed"});
});
