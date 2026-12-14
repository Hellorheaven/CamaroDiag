"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const {createCatalogueEvaluator,technicalTemplate}=require('./catalogue-evaluator.cjs');
const {validateProposal}=require('./contribution-flow.cjs');
const {makeCandidate,digestCandidate}=require('./publication-privacy.cjs');
const {decideContribution,LEVEL}=require('./validation-policy.cjs');
const hash=x=>crypto.createHash('sha256').update(JSON.stringify(x)).digest('hex');
const p=validateProposal({schema:'camarodiag-contribution-v2',requestId:crypto.randomUUID(),kind:'repair_confirmed',userConfirmed:true,
 vehicle:{make:'Fixture',model:'X',year:2013,engine:'LFX',market:'Europe',module:'ECM'},dtcs:['P0300'],referenceIds:['fixture.ref'],observation:'Synthetic observation',resolution:'Synthetic resolution'});
const template=technicalTemplate(p),mapping={kind:p.kind,variantId:'fixture.variant',dtcs:p.dtcs,findingId:'fixture.finding',resolutionId:'fixture.resolution',referenceIds:p.referenceIds};
const catalog={variantIds:new Set([mapping.variantId]),findingIds:new Set([mapping.findingId]),resolutionIds:new Set([mapping.resolutionId]),referenceIds:new Set(mapping.referenceIds)};
const candidate=makeCandidate(mapping,catalog),candidateDigest=digestCandidate(candidate);
const attestation={trustedEvaluator:true,risk:'low',templateDigest:hash(template),candidateDigest,
 scopeEstablished:true,evidenceCorroborated:true,consistentWithReferences:true,privacyCleared:true,rightsCleared:true,noExecutableInstructions:true};
const pub={trustedEvaluator:true,candidateDigest,noPersonalData:true,reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};
const config={catalog,rules:[{template,mapping,attestation}],checkPublication:async x=>{assert.deepEqual(x,candidate);assert(!JSON.stringify(x).includes(p.requestId));assert(!JSON.stringify(x).includes(p.observation));return pub;},checkDuplicate:async()=>false,checkObservation:async({technical,payloadDigest})=>{assert.deepEqual(technical,template);assert(!JSON.stringify(technical).includes(p.requestId));return {payloadDigest,independentEvidenceVerified:true,scopeEstablished:true};}};
test('exact reviewed template can be automatically accepted after fresh publication checks',async()=>{
 const e=createCatalogueEvaluator(config),r=await e.evaluate({payload:p,payloadDigest:hash(p)});
 assert.equal(r.payloadDigest,hash(p));assert.equal(decideContribution(p,r.assessment,true).decision,LEVEL.ACCEPT);
 assert.deepEqual(r.mapping,mapping);assert.equal(r.publicationAssessment.candidateDigest,candidateDigest);
 const newRequest={...p,requestId:crypto.randomUUID()};assert.equal((await e.evaluate({payload:newRequest,payloadDigest:hash(newRequest)})).assessment.uncertain,false);
});
test('unknown observations or vehicle variants never inherit trust from similar template',async()=>{
 const e=createCatalogueEvaluator({...config,checkPublication:async()=>assert.fail('unknown template')});
 for(const change of [{observation:'Different'},{vehicle:{...p.vehicle,year:2014}},{dtcs:['P0301']}]) {
  const payload={...p,...change};const r=await e.evaluate({payload,payloadDigest:hash(payload)});
  assert.equal(r.assessment,null);assert.equal(decideContribution(payload,r.assessment,true).userApprovalCanResolve,false);
 }
 await assert.rejects(e.evaluate({payload:p,payloadDigest:'0'.repeat(64)}),/payload_changed/);
});
test('duplicate, missing privacy review or unavailable checker never automatically accepts',async()=>{
 for(const extra of [{checkObservation:async()=>null},{checkObservation:async()=>({payloadDigest:'0'.repeat(64),independentEvidenceVerified:true,scopeEstablished:true})},{checkDuplicate:async()=>true},{checkPublication:async()=>({...pub,reidentificationRiskCleared:false})},{checkPublication:async()=>{throw Error('offline');}}]){
  const r=await createCatalogueEvaluator({...config,...extra}).evaluate({payload:p,payloadDigest:hash(p)});
  const d=decideContribution(p,r.assessment,true);assert.notEqual(d.decision,LEVEL.ACCEPT);assert.equal(d.userApprovalCanResolve,false);assert.equal(r.mapping,undefined);
 }
});
test('unverified or conflicting catalogue rules cannot be configured',()=>{
 for(const bad of [{...attestation,templateDigest:'0'.repeat(64)},{...attestation,privacyCleared:false},{...attestation,risk:'unknown'}])
  assert.throws(()=>createCatalogueEvaluator({...config,rules:[{template,mapping,attestation:bad}]}),/invalid_evaluator_rule/);
 assert.throws(()=>createCatalogueEvaluator({...config,rules:[...config.rules,...config.rules]}),/invalid_evaluator_rule/);
});

test('a configured template is not independent proof of a reported repair',async()=>{
 const e=createCatalogueEvaluator({...config,checkObservation:async()=>({payloadDigest:hash(p),independentEvidenceVerified:false,scopeEstablished:true})});
 const result=await e.evaluate({payload:p,payloadDigest:hash(p)});
 assert.equal(result.mapping,undefined);
 assert.equal(decideContribution(p,result.assessment,true).userApprovalCanResolve,false);
 assert.throws(()=>createCatalogueEvaluator({...config,checkObservation:undefined}),/invalid_evaluator_config/);
 assert.throws(()=>createCatalogueEvaluator({...config,rules:[{template:{...template,requestId:p.requestId},mapping,attestation}]}),/invalid_evaluator_rule/);
});


test('cancelled catalogue checks do not proceed to private observation or return an assessment',async()=>{
 const abort=new AbortController();
 const e=createCatalogueEvaluator({...config,
  checkPublication:async()=>{abort.abort();return pub;},
  checkDuplicate:async()=>assert.fail('duplicate check after cancellation'),
  checkObservation:async()=>assert.fail('observation check after cancellation')
 });
 await assert.rejects(e.evaluate({payload:p,payloadDigest:hash(p),signal:abort.signal}),{name:'AbortError'});
});
test('pre-aborted catalogue checks never access external review dependencies',async()=>{
 const abort=new AbortController();abort.abort();
 const e=createCatalogueEvaluator({...config,checkPublication:async()=>assert.fail('check after cancellation')});
 await assert.rejects(e.evaluate({payload:p,payloadDigest:hash(p),signal:abort.signal}),{name:'AbortError'});
});
