"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path'),crypto=require('node:crypto');
const {openPrivateContributionStore}=require('./private-contribution-store.cjs');
const {createContributionService,createContributionWorker}=require('./contribution-service.cjs');
const {createGitHubPublicationQueue,envelopeCodec}=require('./github-publication-queue.cjs');
const {NOTICE_VERSION}=require('./participation-policy.cjs');
const {makeCandidate,digestCandidate}=require('./publication-privacy.cjs');
const {validateProposal}=require('./contribution-flow.cjs');
const subject='private-subject-fixture',actor={subject,verified:true,enabled:true,entitled:true};
const payload=()=>({schema:'camarodiag-contribution-v2',requestId:crypto.randomUUID(),kind:'repair_confirmed',userConfirmed:true,
 vehicle:{make:'Fixture',model:'X',year:2013,engine:'LFX',market:'Europe',module:'ECM'},dtcs:['P0300'],
 referenceIds:['fixture.ref'],observation:'Private fixture observation',resolution:'Private fixture resolution'});
const mapping={kind:'repair_confirmed',variantId:'fixture.variant',dtcs:['P0300'],findingId:'fixture.finding',resolutionId:'fixture.resolution',referenceIds:['fixture.ref']};
const catalog={variantIds:new Set([mapping.variantId]),findingIds:new Set([mapping.findingId]),resolutionIds:new Set([mapping.resolutionId]),referenceIds:new Set(mapping.referenceIds)};
const assessment={trustedEvaluator:true,risk:'low',uncertain:false,conflict:false,scopeEstablished:true,evidenceCorroborated:true,consistentWithReferences:true,privacyCleared:true,rightsCleared:true,noExecutableInstructions:true,notDuplicateOrAbusive:true};
const publicationAssessment={trustedEvaluator:true,candidateDigest:digestCandidate(makeCandidate(mapping,catalog)),noPersonalData:true,reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};
const evaluator={evaluate:async({payloadDigest})=>({payloadDigest,assessment,mapping,publicationAssessment})};
const initial={schema:'camarodiag-knowledge-seed-v1',revision:9,sources:[{id:'fixture.ref'}],entries:[{id:'fixture.entry',source_ids:['fixture.ref'],execution_authorized:false,text:'fixture'}]};
function queueFixture(){
 let head=0,lost=false,denied=false,before=null;
 const files=new Map([['knowledge.enc',Buffer.from(JSON.stringify(initial))]]);
 const repository={readSnapshot:async()=>({sha:head,rows:new Map(files)}),readFile:async(s,p)=>s.rows.get(p),
  readPackage:async s=>({'knowledge.enc':s.rows.get('knowledge.enc')}),
  commitCAS:async(s,edits)=>{if(before){const f=before;before=null;await f();}if(s.sha!==head)return null;
   if(denied)throw Error('offline');for(const [p,b] of Object.entries(edits)){if(b===null)files.delete(p);else files.set(p,b);}
   head++;if(lost){lost=false;throw Object.assign(Error('lost'),{code:'ambiguous_publish'});}return String(head);}};
 const codec={open:async f=>{const corpus=JSON.parse(f['knowledge.enc']);return {corpus,manifest:{sequence:corpus.revision}};},
  seal:async corpus=>({'knowledge.enc':Buffer.from(JSON.stringify(corpus)),'manifest.json':Buffer.from('fixture'),'manifest.sig':Buffer.from('fixture')})};
 const envelopes=envelopeCodec(crypto.randomBytes(32)),queue=createGitHubPublicationQueue({repository,envelopes});
 return {queue,codec,files,envelopes,lost:()=>{lost=true},offline:v=>{denied=v},before:f=>{before=f},corpus:()=>JSON.parse(files.get('knowledge.enc'))};
}
async function harness(t){
 const directory=await fs.mkdtemp(path.join(os.tmpdir(),'camarodiag-private-fixture-'));
 const key=crypto.randomBytes(32),q=queueFixture();let entitled=true,otherEntitled=true,now=1000,store,service,entitlementHook=null;
 const authenticate=async credential=>credential==='owner'?{...actor,entitled}:credential==='other'?{...actor,subject:'other-fixture',entitled:otherEntitled}:null;
 const opts={directory,key,assertEntitled:async s=>{if(entitlementHook)await entitlementHook(s);return s===subject?entitled:s==='other-fixture'&&otherEntitled;},cancelQueue:id=>q.queue.cancel(id)};
 async function open(create=false){store=await openPrivateContributionStore({...opts,create});service=createContributionService({store,authenticate,clock:()=>now});return store;}
 await open(true);
 t.after(async()=>{await store?.close().catch(()=>{});key.fill(0);await fs.rm(directory,{recursive:true,force:true});});
 return {q,opts,directory,get store(){return store;},get service(){return service;},
  async reopen(){await store.close();await open();},worker:(e=evaluator)=>createContributionWorker({store,evaluator:e,catalog,queue:q.queue,codec:q.codec}),
  setEntitled:v=>{entitled=v},setEntitlementHook:f=>{entitlementHook=f;},setTime:v=>{now=v},enable:()=>service.changeParticipation('owner',{choice:'enable',noticeVersion:NOTICE_VERSION}),
  disable:()=>service.changeParticipation('owner',{choice:'disable',noticeVersion:NOTICE_VERSION})};
}
test('private encrypted storage survives restart, rejects competing process and deduplicates intake',async t=>{
 const h=await harness(t),p=payload();
 await assert.rejects(h.service.submit('owner',p),/participation_disabled/);
 await h.enable();
 const rows=await Promise.all([h.service.submit('owner',p),h.service.submit('owner',p),h.service.submit('owner',p)]);
 assert(rows.every(r=>r.id===rows[0].id));assert.equal((await h.service.reviews('owner')).length,1);
 await assert.rejects(h.service.submit('owner',{...p,resolution:'Different'}),/idempotency_conflict/);
 await assert.rejects(openPrivateContributionStore(h.opts),{code:'EEXIST'});
 const raw=await fs.readFile(path.join(h.directory,'contributions.enc'));
 for(const privateText of [subject,p.requestId,p.observation,p.resolution])assert(!raw.includes(Buffer.from(privateText)));
 assert.equal((await h.enable()).revision,1);
 await h.reopen();assert.equal((await h.service.submit('owner',p)).id,rows[0].id);
 assert.deepEqual(await h.service.reviews('other'),[]);
 await assert.rejects(h.service.withdraw('other',{proposalId:rows[0].id,revision:1}),/stale_private_record/);
 await assert.rejects(h.service.submit('invalid',p),/not_authorized/);
});
test('daily rate limit remains effective across restarts and idempotent retries',async t=>{
 const h=await harness(t);await h.enable();const p=payload();
 await h.service.submit('owner',p);
 for(let i=1;i<20;i++)await h.service.submit('owner',payload());
 await h.reopen();assert.equal((await h.service.reviews('owner')).length,20);
 await assert.rejects(h.service.submit('owner',payload()),/rate_limit/);
 await h.service.submit('owner',p);
 h.setTime(86400000+1);await h.service.submit('owner',payload());assert.equal((await h.service.reviews('owner')).length,21);
});
test('aborted serialized evaluation leaves original revision pending and store reusable',async t=>{
 const h=await harness(t);await h.enable();const row=await h.service.submit('owner',payload());
 const abort=new AbortController();
 const {reviewAndStage}=require('./contribution-publication-bridge.cjs');
 const record=(await h.store.pendingEvaluations())[0];
 h.setEntitlementHook(()=>abort.abort());
 await assert.rejects(reviewAndStage({record,store:h.store,evaluator,catalog,signal:abort.signal}),{name:'AbortError'});
 h.setEntitlementHook(null);
 assert.deepEqual(await h.store.pendingEvaluations(),[record]);
 assert.deepEqual(await h.store.listOutbox(),[]);
 await h.reopen();
 assert.equal((await h.store.pendingEvaluations())[0].id,row.id);
 assert.equal((await h.worker().runOnce()).published,1);
});
test('aborted documentary reconciliation leaves private baseline unchanged across reopen',async t=>{
 const h=await harness(t);await h.enable();
 const a='asset-ref.'+'a'.repeat(64),b='asset-ref.'+'b'.repeat(64);
 const service=createContributionService({store:h.store,authenticate:async credential=>credential==='owner'?actor:null,
  clock:()=>1000,assertTableTarget:async()=>({sequence:10,referenceBindingId:a,candidateBindingId:b,pairId:null,tableIds:[],sourceIds:[]})});
 await service.submit('owner',{schema:'camarodiag-table-review-request-v1',requestId:crypto.randomUUID(),
  kind:'table_review_request',userConfirmed:true,referenceBindingId:a,candidateBindingId:b});
 await h.worker().runOnce();
 const before=(await service.reviews('owner'))[0],abort=new AbortController();
 await assert.rejects(h.store.reconcileTableReviews(()=>{abort.abort();return {sequence:11,addedTableCount:1};},20,{signal:abort.signal}),{name:'AbortError'});
 assert.deepEqual((await service.reviews('owner'))[0],before);
 await h.reopen();assert.equal(await h.store.hasTableReviewBaselines(),true);
 assert.deepEqual(await h.store.reconcileTableReviews(()=>({sequence:11,addedTableCount:1})),{resolved:1});
 assert.equal(await h.store.hasTableReviewBaselines(),false);
});
test('worker evaluates, stages and publishes only generalized reviewed records',async t=>{
 const h=await harness(t);await h.enable();const p=payload(),row=await h.service.submit('owner',p);
 h.q.lost();const counts=await h.worker().runOnce();
 assert.equal(counts.accepted,1);assert.equal(counts.published,1);assert.equal(counts.failed,0);
 const corpus=h.q.corpus();assert.equal(corpus.revision,10);assert.equal(corpus.community_entries.length,1);
 const shared=JSON.stringify(corpus.community_entries);
 for(const value of [subject,row.id,p.requestId,p.observation,p.resolution])assert(!shared.includes(value));
 assert.equal((await h.service.reviews('owner'))[0].status,'published');
 assert.equal((await h.worker().runOnce()).published,0);
 assert.equal(await h.store.readReview(subject,row.id),null);
 assert.equal((await h.disable()).cancellation.published,0);assert.equal(h.q.corpus().revision,10);
});
test('withdrawal persists before remote tombstone and survives interrupted cancellation',async t=>{
 const h=await harness(t);await h.enable();const p=payload();const r=await h.service.submit('owner',p);
 const {reviewAndStage,flushReviewed}=require('./contribution-publication-bridge.cjs');
 await reviewAndStage({record:(await h.store.pendingEvaluations())[0],store:h.store,evaluator,catalog});
 const tkt=(await h.store.listOutbox())[0];
 await flushReviewed({outboxId:tkt.id,store:h.store,queue:h.q.queue});
 const remotePath=[...h.q.files.keys()].find(p=>p.startsWith('pending/community/'));
 const remoteId=path.basename(remotePath,'.enc');
 assert.equal((await h.q.queue.processOne(remoteId,h.q.codec)).status,'deferred');
 h.q.offline(true);await assert.rejects(h.disable(),/offline/);
 assert.equal((await h.service.participation('owner')).enabled,false);
 assert.equal((await h.store.listOutbox())[0].status,'cancel_required');
 assert.equal((await h.service.reviews('owner'))[0].status,'withdrawal_pending');
 await h.reopen();await assert.rejects(h.enable(),/participation_not_admitted/);
 h.q.offline(false);const result=await h.worker().runOnce();assert.equal(result.cancelled,1);
 assert.equal((await h.service.reviews('owner'))[0].status,'withdrawn');
 assert.equal((await h.q.queue.processOne(remoteId,h.q.codec)).status,'cancelled');
 assert.equal(h.q.corpus().revision,9);
 assert.equal((await h.disable()).revision,2);await h.enable();assert.equal((await h.worker().runOnce()).published,0);
 assert.equal((await h.service.submit('owner',p)).status,'withdrawn');
});
test('entitlement loss stops actual publication, but does not prevent explicit withdrawal',async t=>{
 const h=await harness(t);await h.enable();const row=await h.service.submit('owner',payload());
 const {reviewAndStage,flushReviewed}=require('./contribution-publication-bridge.cjs');
 await reviewAndStage({record:(await h.store.pendingEvaluations())[0],store:h.store,evaluator,catalog});
 const tkt=(await h.store.listOutbox())[0];
 await flushReviewed({outboxId:tkt.id,store:h.store,queue:h.q.queue});
 h.setEntitled(false);assert.equal((await h.worker().runOnce()).published,0);
 const current=(await h.service.reviews('owner'))[0];
 assert.equal((await h.service.withdraw('owner',{proposalId:row.id,revision:current.revision})).status,'withdrawn');
 assert.equal(h.q.corpus().revision,9);
});
test('technical confirmation only requeues independent evaluation, privacy cannot be waived',async t=>{
 const h=await harness(t);await h.enable();const p=payload();await h.service.submit('owner',p);
 const uncertain={evaluate:async({payloadDigest})=>({payloadDigest,assessment:{...assessment,uncertain:true}})};
 assert.equal((await h.worker(uncertain).runOnce()).review,1);
 let row=(await h.service.reviews('owner'))[0];
 assert.equal(row.decision.userApprovalCanResolve,true);
 assert.equal((await h.service.confirm('owner',{proposalId:row.id,revision:row.revision})).status,'pending_validation');
 assert.equal((await h.store.listOutbox()).length,0);
 await h.worker({evaluate:async({payloadDigest})=>({payloadDigest,assessment:{...assessment,privacyCleared:false}})}).runOnce();
 row=(await h.service.reviews('owner'))[0];assert.equal(row.decision.reviewRoute,'privacy_remediation');
 await assert.rejects(h.service.confirm('owner',{proposalId:row.id,revision:row.revision}),/independent_review_required/);
 assert.equal((await h.service.withdraw('owner',{proposalId:row.id,revision:row.revision})).status,'withdrawn');
});
test('wrong key and tampered snapshot fail closed, never initialize empty database',async t=>{
 const h=await harness(t);await h.enable();await h.service.submit('owner',payload());await h.store.close();
 const file=path.join(h.directory,'contributions.enc'),raw=await fs.readFile(file);
 await assert.rejects(openPrivateContributionStore({...h.opts,key:crypto.randomBytes(32)}),/invalid_private_store/);
 await assert.rejects(openPrivateContributionStore({...h.opts,create:true}),/private_store_exists_or_invalid/);
 raw[raw.length-1]^=1;await fs.writeFile(file,raw);
 await assert.rejects(openPrivateContributionStore(h.opts),/invalid_private_store/);
});
test('private quarantine is rejected inside a Git worktree',async t=>{
 const h=await harness(t);const sub=path.join(h.directory,'checkout');await fs.mkdir(sub,{mode:0o700});
 await fs.mkdir(path.join(sub,'.git'),{mode:0o700});const folder=path.join(sub,'private');await fs.mkdir(folder,{mode:0o700});
 await assert.rejects(openPrivateContributionStore({...h.opts,directory:folder,create:true}),/private_directory_must_be_outside_git/);
});

test('independent held review can be retried only by trusted exact CAS, never by participant approval',async t=>{
 const h=await harness(t);await h.enable();const row=await h.service.submit('owner',payload());
 const missing={evaluate:async({payloadDigest})=>({payloadDigest,assessment:null})};
 assert.equal((await h.worker(missing).runOnce()).review,1);
 const pending=(await h.store.independentReviews())[0];
 assert.equal(pending.id,row.id);assert.equal(pending.route,'independent_assessment');
 assert.deepEqual(Object.keys(pending).sort(),['digest','id','revision','route']);
 await assert.rejects(h.service.confirm('owner',{proposalId:pending.id,revision:pending.revision}),/independent_review_required/);
 await assert.rejects(h.store.requeueIndependent({...pending,digest:'0'.repeat(64)}),/stale_private_record/);
 await h.reopen();
 assert.equal((await h.store.requeueIndependent(pending)).status,'pending_validation');
 await assert.rejects(h.store.requeueIndependent(pending),/stale_private_record/);
 assert.equal((await h.store.listOutbox()).length,0);
 assert.equal((await h.worker().runOnce()).published,1);
 assert.equal((await h.store.independentReviews()).length,0);
});

test('table review requests stay private, deduplicate detached targets, and respect withdrawal',async t=>{
 const h=await harness(t);await h.enable();
 const a='asset-ref.'+'a'.repeat(64),b='asset-ref.'+'b'.repeat(64);
 const request={schema:'camarodiag-table-review-request-v1',requestId:crypto.randomUUID(),
  kind:'table_review_request',userConfirmed:true,referenceBindingId:b,candidateBindingId:a};
 await assert.rejects(h.service.submit('owner',request),/table_review_unavailable/);
 const service=createContributionService({store:h.store,authenticate:async credential=>credential==='owner'?actor:
  credential==='other'?{...actor,subject:'other-fixture'}:null,clock:()=>1000,
  assertTableTarget:async p=>{assert.equal(p.referenceBindingId,a);assert.equal(p.candidateBindingId,b);}});
 await service.changeParticipation('other',{choice:'enable',noticeVersion:NOTICE_VERSION});
 const first=await service.submit('owner',request);
 const replay=await service.submit('owner',{...request,referenceBindingId:a,candidateBindingId:b});
 assert.equal(replay.id,first.id);
 await service.submit('other',{...request,requestId:crypto.randomUUID()});
 assert.deepEqual(await h.store.tableReviewTargets(),[]);
 let invoked=0;
 const counts=await h.worker({evaluate:async()=>{invoked++;throw Error('unexpected');}}).runOnce();
 assert.equal(invoked,0);assert.equal(counts.review,2);assert.equal(counts.accepted,0);assert.equal(counts.failed,0);
 assert.deepEqual(await h.store.listOutbox(),[]);
 assert.deepEqual(await h.store.independentReviews(),[]);
 assert.deepEqual(await h.store.tableReviewTargets(),[{referenceBindingId:a,candidateBindingId:b}]);
 assert.equal(h.q.corpus().revision,9);
 const row=(await service.reviews('owner'))[0],other=(await service.reviews('other'))[0];
 assert.equal(row.decision.reviewRoute,'documentary_table_review');
 await assert.rejects(service.confirm('owner',{proposalId:row.id,revision:row.revision}),/independent_review_required/);
 await service.withdraw('owner',{proposalId:row.id,revision:row.revision});
 assert.equal((await h.store.tableReviewTargets()).length,1);
 await service.withdraw('other',{proposalId:other.id,revision:other.revision});
 assert.deepEqual(await h.store.tableReviewTargets(),[]);
 assert.deepEqual(await h.store.listOutbox(),[]);
});

test('documentary reconciliation is terminal, private, retry-safe and respects participation',async t=>{
 const h=await harness(t);await h.enable();
 const a='asset-ref.'+'a'.repeat(64),b='asset-ref.'+'b'.repeat(64);
 const request={schema:'camarodiag-table-review-request-v1',requestId:crypto.randomUUID(),
  kind:'table_review_request',userConfirmed:true,referenceBindingId:b,candidateBindingId:a};
 let currentSequence=10;
 const baseline={sequence:10,referenceBindingId:a,candidateBindingId:b,pairId:null,tableIds:[],sourceIds:[]};
 const service=()=>createContributionService({store:h.store,authenticate:async credential=>credential==='owner'?actor:
  credential==='other'?{...actor,subject:'other-fixture'}:null,clock:()=>1000,
  assertTableTarget:async()=>({...baseline,sequence:currentSequence})});
 let s=service();
 await s.changeParticipation('other',{choice:'enable',noticeVersion:NOTICE_VERSION});
 const first=await s.submit('owner',request);
 const second=await s.submit('other',{...request,requestId:crypto.randomUUID()});
 currentSequence=11;
 assert.equal((await s.submit('owner',request)).id,first.id);
 assert.equal((await h.store.pendingEvaluations()).find(r=>r.id===first.id).tableBaseline.sequence,10);
 await h.worker().runOnce();
 assert.equal(await h.store.hasTableReviewBaselines(),true);
 assert.deepEqual(await h.store.reconcileTableReviews(()=>null),{resolved:0});
 await assert.rejects(h.store.reconcileTableReviews(()=>({sequence:10,addedTableCount:1})),/invalid_coverage_receipt/);
 const other=(await s.reviews('other'))[0];
 await s.withdraw('other',{proposalId:second.id,revision:other.revision});
 h.setEntitled(false);
 assert.deepEqual(await h.store.reconcileTableReviews(()=>({sequence:11,addedTableCount:1})),{resolved:0});
 h.setEntitled(true);
 await h.reopen();s=service();
 assert.deepEqual(await h.store.reconcileTableReviews((base,target)=>{
  assert.deepEqual(base,baseline);assert.deepEqual(target,{referenceBindingId:a,candidateBindingId:b});
  return {sequence:11,addedTableCount:2};
 }),{resolved:1});
 const resolved=(await s.reviews('owner'))[0];
 assert.equal(resolved.status,'documentary_resolved');assert.equal(resolved.decision.addedTableCount,2);
 assert.equal(resolved.decision.sequence,11);assert.equal(resolved.decision.executionAuthorized,false);
 assert.equal(await h.store.readReview(subject,first.id),null);
 assert.deepEqual(await h.store.tableReviewTargets(),[]);assert.deepEqual(await h.store.listOutbox(),[]);
 assert.equal(await h.store.hasTableReviewBaselines(),false);
 assert.deepEqual(await h.store.reconcileTableReviews(()=>{throw Error('unexpected');}),{resolved:0});
 assert.equal((await s.withdraw('owner',{proposalId:first.id,revision:resolved.revision})).status,'documentary_resolved');
 await h.disable();
 assert.equal((await s.reviews('owner'))[0].status,'documentary_resolved');
 assert.equal(h.q.corpus().revision,9);
});

test('accepted documentary request is recoverable after catalogue change without changing private baseline',async t=>{
 const h=await harness(t);await h.enable();
 const a='asset-ref.'+'a'.repeat(64),b='asset-ref.'+'b'.repeat(64),c='asset-ref.'+'c'.repeat(64);
 const request={schema:'camarodiag-table-review-request-v1',requestId:crypto.randomUUID(),kind:'table_review_request',
  userConfirmed:true,referenceBindingId:b,candidateBindingId:a};
 let unavailable=false,checks=0;
 const service=()=>createContributionService({store:h.store,authenticate:async credential=>credential==='owner'?actor:
  credential==='other'?{...actor,subject:'other-fixture'}:null,clock:()=>1000,
  assertTableTarget:async()=>{checks++;if(unavailable)throw Error('missing_table_reference');
   return {sequence:10,referenceBindingId:a,candidateBindingId:b,pairId:null,tableIds:[],sourceIds:[]};}});
 let s=service();
 const accepted=await s.submit('owner',request);assert.equal(checks,1);
 unavailable=true;
 await h.reopen();s=service();
 assert.equal((await s.submit('owner',{...request,referenceBindingId:a,candidateBindingId:b})).id,accepted.id);
 assert.equal(checks,1);
 await assert.rejects(s.submit('owner',{...request,candidateBindingId:c}),/idempotency_conflict/);
 assert.equal(checks,1);
 await assert.rejects(s.submit('owner',{...request,requestId:crypto.randomUUID()}),/missing_table_reference/);
 assert.equal(checks,2);
 await s.changeParticipation('other',{choice:'enable',noticeVersion:NOTICE_VERSION});
 await assert.rejects(s.submit('other',request),/missing_table_reference/);
 assert.deepEqual(await s.reviews('other'),[]);
 const pending=await h.store.pendingEvaluations();assert.equal(pending.length,1);assert.equal(pending[0].tableBaseline.sequence,10);
 await h.disable();
 await assert.rejects(s.submit('owner',request),/participation_disabled/);
 await h.enable();
 const withdrawn=await s.submit('owner',request);
 assert.equal(withdrawn.status,'withdrawn');assert.equal(withdrawn.id,accepted.id);
 assert.equal((await h.store.pendingEvaluations()).length,0);
});
