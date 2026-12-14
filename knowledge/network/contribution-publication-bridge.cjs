"use strict";
// Trusted worker only. This module is not a callable client endpoint and does
// not implement the private durable store, evaluator, or consent UI. The model
// advice API cannot call it. Never persist raw proposals or user IDs in GitHub.
const {createHash}=require('node:crypto');
const {SCHEMA:TABLE_SCHEMA}=require('./table-review-request.cjs');
const {validateProposal,finalizeEvaluation}=require('./contribution-flow.cjs');
const {participationAllowed}=require('./participation-policy.cjs');
const {LEVEL,decideContribution}=require('./validation-policy.cjs');
const {makeCandidate,buildSharedKnowledge,digestCandidate}=require('./publication-privacy.cjs');
const {validateDefinition,validateDefinitionPatch}=require('./community-definitions.cjs');
const UUID=/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const digest=p=>createHash('sha256').update(JSON.stringify(p)).digest('hex');
const REVIEW_FLAGS=['trustedEvaluator','noPersonalData','reidentificationRiskCleared','catalogueDescriptionsCleared','technicalScopeCleared','rightsCleared','noExecutableInstructions'];
function exact(x,keys){if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).sort().join(',')!==keys.slice().sort().join(','))fail('invalid_review_mapping');}
function minimalChange(payload,review,catalog){
 const input=review.mapping;
 const novel=Object.hasOwn(review,'definitions')||Object.hasOwn(review,'definitionAssessment');
 let effectiveCatalog=catalog;
 if(novel){
  if(!Array.isArray(review.definitions)||review.definitions.length!==2)fail('invalid_review_mapping');
  const [f,r]=review.definitions.map(validateDefinition);
  if(f.kind!=='finding'||r.kind!=='resolution'||input?.findingId!==f.id||input?.resolutionId!==r.id)fail('invalid_review_mapping');
  // Only definitions verified against the exact bundle may extend catalogue
  // membership. Vehicle and documentary source membership never broaden here.
  effectiveCatalog={...catalog,findingIds:new Set([...catalog.findingIds,f.id]),resolutionIds:new Set([...catalog.resolutionIds,r.id])};
 }
 const candidate=makeCandidate(input,effectiveCatalog);
 if(novel&&JSON.stringify(candidate.referenceIds)!==JSON.stringify(payload.referenceIds))fail('invalid_review_mapping');
 if(candidate.kind!==payload.kind||JSON.stringify(candidate.dtcs)!==JSON.stringify(payload.dtcs)||!candidate.referenceIds.length)fail('invalid_review_mapping');
 const assessment=review.publicationAssessment;
 if(!assessment||assessment.candidateDigest!==digestCandidate(candidate))fail('invalid_review_mapping');
 const projected={candidateDigest:assessment.candidateDigest};for(const flag of REVIEW_FLAGS){if(assessment[flag]!==true)fail('invalid_review_mapping');projected[flag]=true;}
 // Only the catalogue memberships actually used by the generalized record are
 // carried to the queue. No raw text, participant ID, proposal ID or digest.
 const minimal={variantIds:[candidate.variantId],findingIds:[candidate.findingId],resolutionIds:[candidate.resolutionId],referenceIds:candidate.referenceIds};
 const mapped={kind:candidate.kind,variantId:candidate.variantId,dtcs:candidate.dtcs,findingId:candidate.findingId,resolutionId:candidate.resolutionId,referenceIds:candidate.referenceIds};
 buildSharedKnowledge(mapped,Object.fromEntries(Object.entries(minimal).map(([k,v])=>[k,new Set(v)])),projected);
 const change={kind:'community',input:mapped,catalog:minimal,assessment:projected};
 if(novel){change.definitions=validateDefinitionPatch(candidate,review.definitions,review.definitionAssessment);change.definitionAssessment=structuredClone(review.definitionAssessment);}
 return change;
}
// The independently configured evaluator must bind its result to the exact
// private proposal digest. A failed or doubtful mapping never enters GitHub.
// The store MUST CAS the private record and participation revision and persist
// the accepted change + a new random unrelated queue UUID in ONE transaction.
async function reviewAndStage({record,store,evaluator,catalog,signal}){
 signal?.throwIfAborted();
 if(record?.status!=='pending_validation'||!UUID.test(record.id)||typeof record.subject!=='string'||!Number.isSafeInteger(record.revision)||record.revision<1||!Number.isSafeInteger(record.participationRevision)||record.participationRevision<1)fail('invalid_record');
 const payload=validateProposal(record.payload);if(digest(payload)!==record.digest)fail('payload_changed');
 const p=await store.readParticipation(record.subject);const allowed=participationAllowed(p,record.subject)&&p.revision===record.participationRevision;
 signal?.throwIfAborted();
 let assessment,change=null;
 if(allowed&&payload.schema!==TABLE_SCHEMA){
  try{const review=await evaluator.evaluate({payload:structuredClone(payload),payloadDigest:record.digest,signal});
   signal?.throwIfAborted();
   if(review?.payloadDigest===record.digest){assessment=review.assessment;if(decideContribution(payload,assessment,true).decision===LEVEL.ACCEPT){try{change=minimalChange(payload,review,catalog);}catch{assessment={...assessment,uncertain:true,publicationMappingUnverified:true};}}}
  }catch{signal?.throwIfAborted();assessment=undefined;}
 }
 signal?.throwIfAborted();
 return finalizeEvaluation(record,assessment,{readParticipation:subject=>store.readParticipation(subject),transitionEvaluation:transition=>{
  signal?.throwIfAborted();
  if(transition.queuePublication&&!change)fail('missing_publication_mapping');
  return store.transitionEvaluation({...transition,publicationChange:transition.queuePublication?change:null},{signal});
 }});
}
// The private store owns the durable outbox. withPublicationAdmission MUST
// serialize against withdrawal, verify current entitlement and participation,
// retain the same random queue UUID on retry, and record the queue result.
// A withdrawal must cancel/tombstone that UUID on the shared Git ref before
// acknowledging revocation. A previously published receipt cannot be recalled.
async function flushReviewed({outboxId,store,queue,signal}){
 signal?.throwIfAborted();
 if(!UUID.test(outboxId))fail('invalid_outbox');
 return store.withPublicationAdmission(outboxId,async ticket=>{
  signal?.throwIfAborted();
  exact(ticket,['queueId','change']);if(!UUID.test(ticket.queueId)||ticket.queueId===outboxId||ticket.change?.kind!=='community')fail('invalid_outbox');
  // This ticket must originate exclusively from the above reviewed outbox,
  // never from an HTTP body; the queue validates its publication assessment.
  return queue.enqueueReviewed(ticket.queueId,ticket.change);
 });
}
async function cancelReviewed({outboxId,store,queue}){
 if(!UUID.test(outboxId))fail('invalid_outbox');
 return store.withCancellationAdmission(outboxId,async queueId=>{if(!UUID.test(queueId)||queueId===outboxId)fail('invalid_outbox');return queue.cancel(queueId);});
}
module.exports={reviewAndStage,flushReviewed,cancelReviewed};
