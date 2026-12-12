"use strict";
// Private service adapter. Never calls GitHub, Firebase or a model.
// A participant may confirm a technical observation again or withdraw it.
// Confirmation only schedules a fresh independent review; it cannot set
// trusted flags, change the payload, or authorize a publication.
const {createHash}=require('node:crypto');
const {validateProposal}=require('./contribution-flow.cjs');
const {participationAllowed}=require('./participation-policy.cjs');
const UUID=/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
async function respondToTechnicalReview(input,actor,store){
 if(!actor||typeof actor.subject!=='string'||!actor.subject||actor.verified!==true||actor.enabled!==true||actor.entitled!==true)fail('not_authorized');
 if(!input||Object.getPrototypeOf(input)!==Object.prototype||Object.keys(input).sort().join(',')!=='choice,proposalId,revision'||
    typeof input.proposalId!=='string'||!UUID.test(input.proposalId)||!Number.isSafeInteger(input.revision)||input.revision<1||
    !['confirm','withdraw'].includes(input.choice))fail('invalid_review_response');
 const record=await store.readReview(actor.subject,input.proposalId);
 if(!record||record.subject!==actor.subject||record.id!==input.proposalId)fail('not_found');
 if(record.revision!==input.revision||record.status!=='approval_required')fail('stale_review');
 if(!Number.isSafeInteger(record.participationRevision)||record.participationRevision<1)fail('invalid_review');
 const payload=validateProposal(record.payload);
 const digest=createHash('sha256').update(JSON.stringify(payload)).digest('hex');
 if(record.digest!==digest)fail('invalid_review');
 const confirm=input.choice==='confirm';
 if(confirm){
  if(record.decision?.reviewRoute!=='technical'||record.decision.userApprovalCanResolve!==true||
     record.decision.decision!=='approval_required')fail('independent_review_required');
  const permission=await store.readParticipation(actor.subject);
  if(!participationAllowed(permission,actor.subject)||permission.revision!==record.participationRevision)fail('participation_disabled');
 }
 // Store MUST compare subject, revision, digest and status atomically.
 // Confirmation rechecks participation at the original revision, increments
 // proposal revision and queues independent evaluation. Withdrawal increments
 // revision and cancels pending work; neither branch may create an outbox.
 return store.applyTechnicalResponse({
  subject:actor.subject,id:record.id,expectedRevision:record.revision,
  expectedDigest:digest,expectedParticipationRevision:record.participationRevision,
  expectedStatus:'approval_required',choice:input.choice,
  nextStatus:confirm?'pending_validation':'withdrawn',
  queueEvaluation:confirm,queuePublication:false
 });
}
module.exports={respondToTechnicalReview};
