"use strict";
// Server-side composition, not a public endpoint. Authentication and current
// account rights come from the host, never from request bodies or model output.
const {submitProposal}=require('./contribution-flow.cjs');
const {participationChange,NOTICE_VERSION,participationAllowed}=require('./participation-policy.cjs');
const {respondToTechnicalReview}=require('./contribution-review-response.cjs');
const {reviewAndStage,flushReviewed,cancelReviewed}=require('./contribution-publication-bridge.cjs');
const UUID=/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
function createContributionService({store,authenticate,clock=Date.now,assertTableTarget}){
 if(!store||typeof authenticate!=='function'||typeof clock!=='function')fail('invalid_service_config');
 async function actor(credential,entitled=true){
  const a=await authenticate(credential);
  if(!a||typeof a.subject!=='string'||!a.subject||a.verified!==true||a.enabled!==true||(entitled&&a.entitled!==true))fail('not_authorized');
  return {subject:a.subject,verified:true,enabled:true,entitled:a.entitled===true};
 }
 const now=()=>{const t=clock();if(!Number.isSafeInteger(t)||t<=0)fail('invalid_server_time');return t;};
 function projectPermission(p,subject){
  return {enabled:participationAllowed(p,subject),noticeVersion:NOTICE_VERSION,revision:p?.revision??0};
 }
 return Object.freeze({
  async participation(credential){const a=await actor(credential,false),p=await store.participationStatus(a.subject);return {...projectPermission(p.record,a.subject),cancellationPending:p.cancellationPending};},
  async changeParticipation(credential,body){
   if(!exact(body,['choice','noticeVersion'])||!['enable','disable'].includes(body.choice))fail('invalid_participation');
   const a=await actor(credential,body.choice==='enable');
   const p=await participationChange(body,a,store,now());return {...projectPermission(p,a.subject),cancellationPending:0,cancellation:p.cancellation};
  },
  async submit(credential,body){return submitProposal(body,await actor(credential),store,now(),{assertTableTarget});},
  async reviews(credential){const a=await actor(credential,false);return store.listReviews(a.subject);},
  async reviewPage(credential,body){
   if(!exact(body,['offset','limit'])||!Number.isInteger(body.offset)||body.offset<0||body.offset>10000||!Number.isInteger(body.limit)||body.limit<1||body.limit>100)fail('invalid_page');
   const a=await actor(credential,false),rows=await store.listReviews(a.subject);
   const items=rows.slice(body.offset,body.offset+body.limit),end=body.offset+items.length;
   return {items,nextOffset:end<rows.length?end:null};
  },
  async reviewDetail(credential,body){
   if(!exact(body,['proposalId'])||!UUID.test(body.proposalId))fail('invalid_review_response');
   const a=await actor(credential,false),record=await store.readReview(a.subject,body.proposalId);
   if(!record)fail('not_found');
   const {requestId,schema,userConfirmed,...technical}=record.payload;
   return {id:record.id,revision:record.revision,status:record.status,decision:record.decision,technical};
  },
  async confirm(credential,body){
   if(!exact(body,['proposalId','revision'])||!UUID.test(body.proposalId)||!Number.isSafeInteger(body.revision)||body.revision<1)fail('invalid_review_response');
   return respondToTechnicalReview({...body,choice:'confirm'},await actor(credential),store);
  },
  async withdraw(credential,body){
   if(!exact(body,['proposalId','revision'])||!UUID.test(body.proposalId)||!Number.isSafeInteger(body.revision)||body.revision<1)fail('invalid_review_response');
   const a=await actor(credential,false);
   return store.withdraw(a.subject,body.proposalId,body.revision);
  }
 });
}
function createContributionWorker({store,evaluator,catalog,queue,codec}){
 if(!store||typeof evaluator?.evaluate!=='function'||!catalog||typeof queue?.enqueueReviewed!=='function'||typeof queue?.processOne!=='function'||typeof queue?.cancel!=='function'||!codec)fail('invalid_worker_config');
 let busy=false;
 return Object.freeze({async runOnce({limit=20,signal}={}){
  const check=()=>signal?.throwIfAborted();
  check();
  if(busy)fail('worker_busy');
  if(!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_limit');
  busy=true;
  const counts={evaluated:0,accepted:0,review:0,rejected:0,queued:0,published:0,cancelled:0,held:0,failed:0};
  try{
   // Prioritize tombstones after an interrupted withdrawal. Do not retry
   // publishing a cancelled job or resume one on renewed participation.
   for(const t of await store.listOutbox(limit,['cancel_required'])){
    check();
    try{const result=await cancelReviewed({outboxId:t.id,store,queue});counts[result.status]++;}catch{check();counts.failed++;}
   }
   check();
   for(const r of await store.pendingEvaluations(limit)){
    check();
    try{
     const result=await reviewAndStage({record:r,store,evaluator,catalog,signal});counts.evaluated++;
     if(result.status==='auto_accepted')counts.accepted++;
     else if(result.status==='approval_required')counts.review++;
     else if(result.status==='rejected')counts.rejected++;
    }catch{check();counts.failed++;}
   }
   check();
   for(const t of await store.listOutbox(limit,['ready','pending'])){
    check();
    try{
     let state=t.status;
     if(state==='ready'){
      const r=await flushReviewed({outboxId:t.id,store,queue,signal});state=r.status;
      if(state==='pending')counts.queued++;
      else if(state==='published'||state==='cancelled')counts[state]++;
      else if(state==='review')counts.held++;
     }
     if(state==='pending'){
      check();
      const r=await store.withProcessingAdmission(t.id,(queueId,guard)=>
       queue.processOne(queueId,codec,{assertCommunityAdmission:async id=>{check();if(id!==queueId)fail('invalid_queue_id');await guard();check();}}));
      if(r.status==='published'||r.status==='cancelled')counts[r.status]++;
      else if(r.status==='review')counts.held++;
      else if(r.status==='not_found')counts.failed++;
     }
    }catch{check();counts.failed++;}
   }
   check();return counts;
  }finally{busy=false;}
 }});
}
module.exports={createContributionService,createContributionWorker};
