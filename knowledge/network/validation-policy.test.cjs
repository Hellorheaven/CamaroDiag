"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const {LEVEL,decideContribution}=require("./validation-policy.cjs");
const proposal={schema:"camarodiag-contribution-v2",kind:"repair_confirmed",userConfirmed:true};
const assessment={trustedEvaluator:true,risk:"low",uncertain:false,conflict:false,scopeEstablished:true,
  evidenceCorroborated:true,consistentWithReferences:true,privacyCleared:true,
  rightsCleared:true,noExecutableInstructions:true,notDuplicateOrAbusive:true};
test("clear low-risk confirmations are accepted automatically as community evidence",()=>{
  for(const kind of ["diagnostic_observation","repair_confirmed","technical_improvement","documentary_correction","usability_improvement"]){
    const r=decideContribution({...proposal,kind},assessment,true);
    assert.equal(r.decision,LEVEL.ACCEPT);
    assert.equal(r.evidenceStatus,"community_observation");
    assert.equal(r.executionAuthorized,false);
  }
});
test("no standing permission, no confirmation or prohibited data cannot be shared",()=>{
  assert.equal(decideContribution(proposal,assessment).decision,LEVEL.REJECT);
  assert.equal(decideContribution(proposal,assessment,false).decision,LEVEL.REJECT);
  for(const p of [{...proposal,userConfirmed:false},{...proposal,schema:"invalid"}])
    assert.equal(decideContribution(p,assessment,true).decision,LEVEL.REJECT);
  for(const field of ["privacyViolation","rightsViolation","abusive"])
    assert.equal(decideContribution(proposal,{...assessment,[field]:true},true).decision,LEVEL.REJECT);
});
test("missing independent evidence or uncertainty requires approval",()=>{
  for(const field of ["trustedEvaluator","scopeEstablished","evidenceCorroborated","consistentWithReferences","privacyCleared","rightsCleared","noExecutableInstructions","notDuplicateOrAbusive"])
    assert.equal(decideContribution(proposal,{...assessment,[field]:false},true).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,{...assessment,uncertain:true},true).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,{...assessment,conflict:true},true).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,{...assessment,conflict:undefined},true).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,{confidence:1},true).decision,LEVEL.REVIEW);
  assert.equal(decideContribution(proposal,undefined,true).decision,LEVEL.REVIEW);
});
test("sensitive changes cannot pass automatic approval",()=>{
  for(const risk of ["ecu_write","calibration","actuation","security","immobilizer","emissions","braking","airbag","steering","high_voltage","odometer","safety_critical","unknown","new_unclassified_risk"])
    assert.equal(decideContribution(proposal,{...assessment,risk},true).decision,LEVEL.REVIEW);
});

test("only technical uncertainty may be presented for user confirmation",()=>{
  for(const field of ["privacyCleared","rightsCleared","noExecutableInstructions","notDuplicateOrAbusive","trustedEvaluator"]){
    const r=decideContribution(proposal,{...assessment,[field]:false},true);
    assert.equal(r.decision,LEVEL.REVIEW);assert.equal(r.userApprovalCanResolve,false);
  }
  for(const extra of [{publicationMappingUnverified:true},{risk:"calibration"},{privacyViolation:true}]){
    const r=decideContribution(proposal,{...assessment,...extra},true);
    assert.equal(r.userApprovalCanResolve,false);
  }
  const r=decideContribution(proposal,{...assessment,uncertain:true},true);
  assert.equal(r.reviewRoute,"technical");assert.equal(r.userApprovalCanResolve,true);
  assert.equal(r.executionAuthorized,false);
});

test("conflicting evidence is routed independently rather than to repeat user confirmation",()=>{
 for(const conflict of [true,undefined,null]){
  const result=decideContribution(proposal,{...assessment,conflict},true);
  assert.equal(result.decision,LEVEL.REVIEW);
  assert.equal(result.reviewRoute,"independent_assessment");
  assert.equal(result.userApprovalCanResolve,false);
  assert.equal(result.executionAuthorized,false);
 }
});
