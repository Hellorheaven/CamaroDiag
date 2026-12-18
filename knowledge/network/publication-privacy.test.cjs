"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const {makeCandidate,digestCandidate,buildSharedKnowledge,validateSharedKnowledge}=require("./publication-privacy.cjs");
const catalogue={
  variantIds:new Set(["fixture.vehicle"]),
  findingIds:new Set(["fixture.finding"]),
  resolutionIds:new Set(["fixture.resolution"]),
  referenceIds:new Set(["fixture.reference"])
};
const input={kind:"repair_confirmed",variantId:"fixture.vehicle",dtcs:["P0300"],
  findingId:"fixture.finding",resolutionId:"fixture.resolution",referenceIds:["fixture.reference"]};
function cleared(value=input){
  return {trustedEvaluator:true,candidateDigest:digestCandidate(makeCandidate(value,catalogue)),
    noPersonalData:true,reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,
    technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};
}
test("shared knowledge is a newly constructed technical record, not a contributor record",()=>{
  const output=buildSharedKnowledge(input,catalogue,cleared());
  assert.deepEqual(Object.keys(output).sort(),["id","schema","kind","variantId","dtcs","findingId",
    "resolutionId","referenceIds","evidenceStatus","executionAuthorized"].sort());
  assert.equal(output.executionAuthorized,false);
  assert.deepEqual(output,buildSharedKnowledge({...input,dtcs:["P0300","P0300"]},catalogue,cleared()));
});
test("reject personal, pseudonymous, session, raw and free-text fields even when encrypted publication is planned",()=>{
  for(const field of ["name","email","vin","vinHash","uid","uidHash","requestId","subject","deviceId","ip",
    "plate","location","timestamp","observation","resolution","rawData","attachment","metadata"]){
    assert.throws(()=>buildSharedKnowledge({...input,[field]:"fixture"},catalogue,cleared()));
  }
  assert.throws(()=>makeCandidate({...input,variantId:"unknown.variant"},catalogue));
  assert.throws(()=>makeCandidate({...input,referenceIds:["unknown.reference"]},catalogue));
});
test("no publication when independent anonymity checks are incomplete or bound to other content",()=>{
  for(const field of ["trustedEvaluator","noPersonalData","reidentificationRiskCleared",
      "catalogueDescriptionsCleared","technicalScopeCleared","rightsCleared","noExecutableInstructions"]){
    assert.throws(()=>buildSharedKnowledge(input,catalogue,{...cleared(),[field]:false}));
  }
  assert.throws(()=>buildSharedKnowledge({...input,dtcs:["P0301"]},catalogue,cleared()));
  assert.throws(()=>buildSharedKnowledge(input,catalogue,undefined));
});

test("published row validation checks complete shape, content digest and source links",()=>{
 const row=buildSharedKnowledge(input,catalogue,cleared());
 assert.deepEqual(validateSharedKnowledge(row,catalogue.referenceIds),row);
 for(const bad of [{...row,uid:"private"},{...row,id:"community."+"0".repeat(64)},{...row,dtcs:["P0301"]},{...row,dtcs:["P0300","P0300"]},{...row,referenceIds:[]}])
  assert.throws(()=>validateSharedKnowledge(bad,catalogue.referenceIds));
 assert.throws(()=>validateSharedKnowledge(row,new Set()));
 assert.throws(()=>makeCandidate({...input,referenceIds:[]},catalogue));
});

test("obvious vehicle identifiers are rejected even if present in a configured catalogue",()=>{
 const vin="2g1fa1e3xc0000001";
 assert.throws(()=>makeCandidate({...input,variantId:vin},{...catalogue,variantIds:new Set([vin])}));
});
