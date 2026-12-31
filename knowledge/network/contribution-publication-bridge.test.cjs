"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),c=require('node:crypto');
const {reviewAndStage,flushReviewed,cancelReviewed}=require('./contribution-publication-bridge.cjs');
const {validateProposal}=require('./contribution-flow.cjs');
const {makeCandidate,digestCandidate}=require('./publication-privacy.cjs');
const {envelopeCodec,createGitHubPublicationQueue}=require('./github-publication-queue.cjs');
const subject='private-subject-fixture',payload={schema:'camarodiag-contribution-v2',requestId:c.randomUUID(),kind:'repair_confirmed',userConfirmed:true,vehicle:{make:'Fixture',model:'X',year:2013,engine:'LFX',market:'Europe',module:'ECM'},dtcs:['P0300'],referenceIds:['fixture.ref'],observation:'Private observation',resolution:'Private resolution'};
const record={id:c.randomUUID(),status:'pending_validation',revision:1,subject,participationRevision:1,digest:c.createHash('sha256').update(JSON.stringify(validateProposal(payload))).digest('hex'),payload};
const mapping={kind:payload.kind,variantId:'fixture.variant',dtcs:['P0300'],findingId:'fixture.finding',resolutionId:'fixture.resolution',referenceIds:['fixture.ref']};
const catalog={variantIds:new Set([mapping.variantId,'unused.variant']),findingIds:new Set([mapping.findingId]),resolutionIds:new Set([mapping.resolutionId]),referenceIds:new Set(mapping.referenceIds)};
const assessment={trustedEvaluator:true,risk:'low',uncertain:false,conflict:false,scopeEstablished:true,evidenceCorroborated:true,consistentWithReferences:true,privacyCleared:true,rightsCleared:true,noExecutableInstructions:true,notDuplicateOrAbusive:true};
const pub={trustedEvaluator:true,candidateDigest:digestCandidate(makeCandidate(mapping,catalog)),noPersonalData:true,reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};
const review={payloadDigest:record.digest,assessment,mapping,publicationAssessment:pub};
function fixture(){let permission={subject,noticeVersion:'community-sharing-v1',purpose:'confirmed_technical_knowledge',enabled:true,revision:1,acceptedAt:1},transition,ticket;const outboxId=c.randomUUID(),queueId=c.randomUUID();let head=0;const files=new Map([['knowledge.enc',Buffer.from(JSON.stringify({schema:'camarodiag-knowledge-seed-v1',revision:9,sources:[{id:'fixture.ref'}],entries:[{id:'fixture.entry',source_ids:['fixture.ref'],execution_authorized:false,text:'fixture'}]}))]]);
 const repository={readSnapshot:async()=>({sha:head,rows:new Map(files)}),readFile:async(s,p)=>s.rows.get(p),readPackage:async s=>({'knowledge.enc':s.rows.get('knowledge.enc')}),commitCAS:async(s,edits)=>{if(s.sha!==head)return null;for(const [p,b] of Object.entries(edits)){if(b===null)files.delete(p);else files.set(p,b);}return String(++head);}};
 const codec={open:async f=>{const corpus=JSON.parse(f['knowledge.enc']);return {corpus,manifest:{sequence:corpus.revision}};},seal:async corpus=>({'knowledge.enc':Buffer.from(JSON.stringify(corpus)),'manifest.json':Buffer.from('fixture'),'manifest.sig':Buffer.from('fixture')})};
 const envelopes=envelopeCodec(c.randomBytes(32)),queue=createGitHubPublicationQueue({repository,envelopes});
 const store={readParticipation:async()=>permission,transitionEvaluation:async t=>{transition=t;if(t.queuePublication){assert.equal(permission.enabled,true);assert.equal(permission.revision,t.expectedParticipationRevision);ticket={queueId,change:t.publicationChange};}return t;},withPublicationAdmission:async(id,fn)=>{assert.equal(id,outboxId);if(!permission.enabled||!ticket)throw Error('not admitted');return fn(ticket);},withCancellationAdmission:async(id,fn)=>{assert.equal(id,outboxId);const r=await fn(queueId);permission={...permission,enabled:false,revision:2};return r;}};
 return {store,queue,codec,outboxId,queueId,envelopes,files,transition:()=>transition,revoke:()=>{permission={...permission,enabled:false,revision:2};},corpus:()=>JSON.parse(files.get('knowledge.enc'))};}
const evaluator=r=>({evaluate:async()=>r});
test('review to private outbox to encrypted Git CAS publication, preserving technical codes only',async()=>{const h=fixture();const t=await reviewAndStage({record,store:h.store,evaluator:evaluator(review),catalog});assert.equal(t.queuePublication,true);const raw=JSON.stringify(t.publicationChange);for(const privateValue of [subject,record.id,payload.requestId,record.digest,payload.observation,payload.resolution,'unused.variant'])assert(!raw.includes(privateValue));assert.equal((await flushReviewed(h)).status,'pending');const pending=h.files.get('pending/community/'+h.queueId+'.enc');assert(pending);const job=h.envelopes.open(h.queueId,'job',pending);assert.deepEqual(job.change,t.publicationChange);assert.equal((await h.queue.processOne(h.queueId,h.codec)).status,'deferred');assert.equal((await h.queue.drain(h.codec)).published,0);assert.equal((await h.queue.processOne(h.queueId,h.codec,{assertCommunityAdmission:async id=>assert.equal(id,h.queueId)})).status,'published');assert.equal(h.corpus().community_entries.length,1);assert.equal((await flushReviewed(h)).status,'published');assert.equal(h.corpus().revision,10);});
test('doubt, stale review, unknown codes, modified DTC, missing rights cannot enter queue',async()=>{for(const r of [{...review,assessment:{...assessment,uncertain:true}},{...review,payloadDigest:'0'.repeat(64)},{...review,mapping:{...mapping,findingId:'unknown'}},{...review,mapping:{...mapping,dtcs:['P0100']}},{...review,publicationAssessment:{...pub,rightsCleared:false}}]){const h=fixture(),t=await reviewAndStage({record,store:h.store,evaluator:evaluator(r),catalog});assert.equal(t.queuePublication,false);assert.equal(t.publicationChange,null);assert.equal(t.decision.decision,'approval_required');assert.equal(h.files.size,1);}});
test('withdrawal before or during evaluation blocks admission',async()=>{const h=fixture();h.revoke();const t=await reviewAndStage({record,store:h.store,evaluator:{evaluate:async()=>assert.fail('evaluation after withdrawal')},catalog});assert.equal(t.decision.decision,'rejected');const h2=fixture();const t2=await reviewAndStage({record,store:h2.store,evaluator:{evaluate:async()=>{h2.revoke();return review;}},catalog});assert.equal(t2.queuePublication,false);assert.equal(t2.publicationChange,null);});
test('cancellation uses shared Git tombstone, delayed replay cannot publish',async()=>{const h=fixture();await reviewAndStage({record,store:h.store,evaluator:evaluator(review),catalog});await flushReviewed(h);assert.equal((await cancelReviewed(h)).status,'cancelled');assert.equal((await h.queue.processOne(h.queueId,h.codec)).status,'cancelled');await assert.rejects(flushReviewed(h));assert.equal(h.corpus().revision,9);});
test('tampered private record never reaches evaluator or transition',async()=>{const h=fixture();await assert.rejects(reviewAndStage({record:{...record,payload:{...payload,resolution:'Changed'}},store:h.store,evaluator:{evaluate:async()=>assert.fail('tampered')},catalog}),/payload_changed/);assert.equal(h.transition(),undefined);});

test('invalid catalogue mapping cannot enter user technical approval',async()=>{
 const h=fixture();const t=await reviewAndStage({record,store:h.store,evaluator:evaluator({...review,mapping:{...mapping,findingId:'unknown'}}),catalog});
 assert.equal(t.queuePublication,false);assert.equal(t.decision.reviewRoute,'privacy_remediation');assert.equal(t.decision.userApprovalCanResolve,false);
});


test('aborted evaluation never becomes a review or publication job',async()=>{
 const h=fixture(),abort=new AbortController();
 await assert.rejects(reviewAndStage({record,store:h.store,catalog,signal:abort.signal,evaluator:{
  evaluate:async input=>{assert.equal(input.signal,abort.signal);abort.abort();return review;}
 }}),{name:'AbortError'});
 assert.equal(h.transition(),undefined);
 assert.equal(h.files.size,1);
 const resumed=await reviewAndStage({record,store:h.store,catalog,evaluator:evaluator(review)});
 assert.equal(resumed.queuePublication,true);
});
test('pre-aborted evaluation does not contact the store or evaluator',async()=>{
 const abort=new AbortController();abort.abort();
 await assert.rejects(reviewAndStage({record,signal:abort.signal,catalog,store:{
  readParticipation:async()=>assert.fail('read after abort')
 },evaluator:{evaluate:async()=>assert.fail('evaluate after abort')}}),{name:'AbortError'});
});
test('worker cancellation releases busy reservation without evaluating a later item',async()=>{
 const {createContributionWorker}=require('./contribution-service.cjs');
 const abort=new AbortController();
 const h=fixture();let evaluated=0;
 const store={...h.store,listOutbox:async()=>[],pendingEvaluations:async()=>[record,record]};
 const worker=createContributionWorker({store,catalog,queue:h.queue,codec:h.codec,evaluator:{
  evaluate:async()=>{evaluated++;abort.abort();return review;}
 }});
 await assert.rejects(worker.runOnce({signal:abort.signal}),{name:'AbortError'});
 assert.equal(evaluated,1);assert.equal(h.transition(),undefined);
 store.pendingEvaluations=async()=>[];
 const result=await worker.runOnce();
 assert.equal(result.failed,0);
});
