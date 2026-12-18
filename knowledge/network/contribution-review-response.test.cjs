"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const {respondToTechnicalReview}=require('./contribution-review-response.cjs');
const {validateProposal}=require('./contribution-flow.cjs');
const {NOTICE_VERSION,PURPOSE}=require('./participation-policy.cjs');
const actor={subject:'fixture',verified:true,enabled:true,entitled:true};
const payload=validateProposal({schema:'camarodiag-contribution-v2',requestId:crypto.randomUUID(),kind:'repair_confirmed',userConfirmed:true,
 vehicle:{make:'Fixture',model:'X',year:2013,engine:'LFX',market:'Europe',module:'ECM'},dtcs:['P0300'],referenceIds:['fixture.ref'],observation:'Synthetic observation',resolution:'Synthetic resolution'});
const original={id:crypto.randomUUID(),subject:actor.subject,status:'approval_required',revision:2,participationRevision:1,payload,
 digest:crypto.createHash('sha256').update(JSON.stringify(payload)).digest('hex'),
 decision:{decision:'approval_required',reviewRoute:'technical',userApprovalCanResolve:true}};
const request={proposalId:original.id,revision:2,choice:'confirm'};
function fixture(){
 let record=structuredClone(original),permission={subject:actor.subject,noticeVersion:NOTICE_VERSION,purpose:PURPOSE,enabled:true,revision:1,acceptedAt:1},writes=0;
 const store={readReview:async()=>structuredClone(record),readParticipation:async()=>permission,
  applyTechnicalResponse:async x=>{assert.equal(x.expectedDigest,record.digest);assert.equal(x.expectedRevision,record.revision);assert.equal(x.queuePublication,false);
    if(x.queueEvaluation)assert.equal(permission.revision,x.expectedParticipationRevision);
    writes++;record={...record,revision:record.revision+1,status:x.nextStatus};return {status:record.status,revision:record.revision};}};
 return {store,writes:()=>writes,change:x=>{record={...record,...x};},permission:x=>{permission={...permission,...x};}};
}
test('confirmation only queues a fresh evaluation and stale responses cannot replay',async()=>{
 const h=fixture();assert.deepEqual(await respondToTechnicalReview(request,actor,h.store),{status:'pending_validation',revision:3});
 await assert.rejects(respondToTechnicalReview(request,actor,h.store),/stale_review/);assert.equal(h.writes(),1);
});
test('privacy and rights holds cannot be waived, withdrawal remains possible',async()=>{
 const h=fixture();h.change({decision:{decision:'approval_required',reviewRoute:'privacy_remediation',userApprovalCanResolve:false}});
 await assert.rejects(respondToTechnicalReview(request,actor,h.store),/independent_review_required/);
 h.permission({enabled:false});
 assert.deepEqual(await respondToTechnicalReview({...request,choice:'withdraw'},actor,h.store),{status:'withdrawn',revision:3});
});
test('foreign actors, modified payload, revoked participation and injected flags never write',async()=>{
 const h=fixture();await assert.rejects(respondToTechnicalReview(request,{...actor,subject:'other'},h.store),/not_found/);
 await assert.rejects(respondToTechnicalReview({...request,assessment:{trustedEvaluator:true}},actor,h.store),/invalid_review_response/);
 h.permission({revision:2});await assert.rejects(respondToTechnicalReview(request,actor,h.store),/participation_disabled/);
 h.change({payload:{...payload,resolution:'Changed'}});await assert.rejects(respondToTechnicalReview(request,actor,h.store),/invalid_review/);
 assert.equal(h.writes(),0);
});
