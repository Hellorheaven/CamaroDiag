"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const {LEVEL,decideContribution}=require("./validation-policy.cjs");
const proposal={schema:"camarodiag-contribution-v1",kind:"repair_confirmed",shareConsent:true,userConfirmed:true};
const assessment={trustedEvaluator:true,risk:"low",uncertain:false,conflict:false,scopeEstablished:true,
  evidenceCorroborated:true,consistentWithReferences:true,privacyCleared:true,
  rightsCleared:true,noExecutableInstructions:true,notDuplicateOrAbusive:true};
test("clear low-risk confirmations are accepted automatically as community evidence",()=>{
  for(const kind of ["diagnostic_observation","repair_confirmed","technical_improvement","documentary_correction","usability_improvement"]){
    const r=decideContribution({...proposal,kind},assessment);
    assert.equal(r.decision,LEVEL.ACCEPT);
    assert.equal(r.evidenceStatus,"community_observation");
    assert.equal(r.executionAuthorized,false);
  }
});
test("no consent, no confirmation or prohibited data cannot be shared",()=>{
  for(const p of [{...proposal,shareConsent:false},{...proposal,userConfirmed:false},{...proposal,schema:"invalid"}])
    assert.equal(decideContribution(p,assessment).decision,LEVEL.REJECT);
  for(const field of ["privacyViolation","rightsViolation","abusive"])
    assert.equal(decideContribution(proposal,{...assessment,[field]:true}).decision,LEVEL.REJECT);
});
test("missing independent evidence or uncertainty requires approval",()=>{
  for(const field of ["trustedEvaluator","scopeEstablished","evidenceCorroborated","consistentWithReferences","privacyCleared","rightsCleared","noExecutableInstructions","notDuplicateOrAbusive"])
    assert.equal(decideContribution(proposal,{...assessment,[field]:false}).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,{...assessment,uncertain:true}).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,{...assessment,conflict:true}).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,{...assessment,conflict:undefined}).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,{confidence:1}).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,undefined).decision,LEVEL.REVIEW);
});
test("sensitive changes cannot pass automatic approval",()=>{
  for(const risk of ["ecu_write","calibration","actuation","security","immobilizer","emissions","braking","airbag","steering","high_voltage","odometer","safety_critical","unknown","new_unclassified_risk"])
    assert.equal(decideContribution(proposal,{...assessment,risk}).decision,LEVEL.REVIEW);
});
