"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const {standardize}=require('./diagnostic-standard.cjs');
const {digest}=require('./ecu-reference.cjs');
const {canonical,validate,applyReviewedChange}=require('./publication-engine.cjs');
const {makeCandidate,digestCandidate}=require('./publication-privacy.cjs');
const {makeDefinition,definitionBundleDigest,validateCommunityDefinitions}=require('./community-definitions.cjs');
const {createNovelCommunityEvaluator,createTerminologyDraftProvider,ATTESTATION}=require('./novel-community-evaluator.cjs');
const {validateProposal}=require('./contribution-flow.cjs');
const {reviewAndStage}=require('./contribution-publication-bridge.cjs');
const {createOrchestrator}=require('./knowledge-orchestrator.cjs');
const {createKnowledgeChat}=require('./knowledge-chat.cjs');
const {NOTICE_VERSION,PURPOSE}=require('./participation-policy.cjs');
const {createGitHubPublicationQueue,envelopeCodec}=require('./github-publication-queue.cjs');
const {createCodec}=require('./encrypted-codec.cjs');

const source={id:'fixture.ref',url:'https://example.invalid/ref'};
const vehicle={make:'Fixture',model:'X',year:2013,engine:'LFX',market:'Europe',module:'ECM'};
function fixture(){
 const corpus={schema:'camarodiag-knowledge-seed-v1',revision:7,sources:[source],entries:[{id:'fixture.entry',...vehicle,topic:'dtc:P0300',text:'Synthetic documentary lead',source_ids:[source.id],execution_authorized:false}]};
 corpus.entries=standardize(corpus);
 const variantId='variant.'+digest(corpus.entries[0].diagnostic_v2.applicability.variants[0]);
 const p=validateProposal({schema:'camarodiag-contribution-v2',requestId:crypto.randomUUID(),kind:'repair_confirmed',userConfirmed:true,vehicle,
  dtcs:['P0300','P0301'],referenceIds:[source.id],observation:'Synthetic private observation',resolution:'Synthetic private outcome'});
 const draft={variantId,finding:{fr:'Anomalie de contact',en:'Contact fault'},resolution:{fr:'Connexion remise en état',en:'Connection restored'}};
 const catalog={variantIds:new Set([variantId]),findingIds:new Set(),resolutionIds:new Set(),referenceIds:new Set([source.id])};
 const payloadDigest=crypto.createHash('sha256').update(JSON.stringify(p)).digest('hex');
 const pair=crypto.generateKeyPairSync('ed25519'),clock=()=>1000;
 const signedReview=({payloadDigest,bundleDigest,corpusRevision})=>{
  const statement={schema:ATTESTATION,payloadDigest,bundleDigest,corpusRevision,issuedAt:500,expiresAt:2000,risk:'low',
   independentEvidenceVerified:true,scopeEstablished:true,consistentWithReferences:true,noPersonalData:true,
   reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,rightsCleared:true,noExecutableInstructions:true,
   independentReview:true,notDuplicateOrAbusive:true};
  return {statement,signature:crypto.sign(null,Buffer.from(canonical(statement)),pair.privateKey).toString('base64')};
 };
 const config={baseEvaluator:{evaluate:async({payloadDigest})=>({payloadDigest,assessment:null,templateMatched:false})},catalog,
  proposeDraft:async()=>draft,readReview:async x=>signedReview(x),reviewPublicKey:pair.publicKey,
  readCorpusRevision:async()=>corpus.revision,checkPublication:async({bundleDigest})=>({bundleDigest,noPersonalData:true,reidentificationRiskCleared:true,
   catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true}),checkDuplicate:async()=>false,clock};
 const record={id:crypto.randomUUID(),subject:'private-subject-fixture',revision:1,participationRevision:1,status:'pending_validation',payload:p,digest:payloadDigest};
 const store={readParticipation:async()=>({subject:record.subject,noticeVersion:NOTICE_VERSION,purpose:PURPOSE,enabled:true,revision:1,acceptedAt:1}),transitionEvaluation:async t=>t};
 return {corpus,p,catalog,draft,payloadDigest,config,signedReview,record,store};
}
async function stage(f,overrides={}){
 return reviewAndStage({record:f.record,store:f.store,evaluator:createNovelCommunityEvaluator({...f.config,...overrides}),catalog:f.catalog});
}
function restored(change){return {...change,catalog:Object.fromEntries(Object.entries(change.catalog).map(([k,v])=>[k,new Set(v)]))};}
test('novel generalized record and both reviewed definitions publish atomically and replay is idempotent',async()=>{
 const f=fixture(),t=await stage(f);
 assert.equal(t.queuePublication,true);
 const change=t.publicationChange;
 assert.equal(change.definitions.length,2);
 const json=JSON.stringify(change);
 for(const secret of [f.record.subject,f.record.id,f.p.requestId,f.payloadDigest,f.p.observation,f.p.resolution])assert(!json.includes(secret));
 const result=applyReviewedChange(f.corpus,restored(change));
 assert.equal(result.corpus.revision,8);assert.equal(result.corpus.community_entries.length,1);
 assert.equal(result.corpus.community_definitions.length,2);
 assert.equal(validateCommunityDefinitions(result.corpus).size,2);
 assert.equal(applyReviewedChange(result.corpus,restored(change)).changed,false);
 const engine=createOrchestrator(result.corpus),args={vehicle,dtcs:f.p.dtcs,symptoms:''};
 const leads=engine.run('diagnose',args).data.communityLeads;
 assert.equal(leads.length,1);assert.equal(leads[0].finding.fr,f.draft.finding.fr);
 assert.equal(leads[0].resolution.en,f.draft.resolution.en);assert.equal(leads[0].vehicleVerified,false);
 leads[0].finding.fr='Mutated by caller';
 assert.equal(engine.run('diagnose',args).data.communityLeads[0].finding.fr,f.draft.finding.fr);
 assert.equal(engine.run('diagnose',{...args,dtcs:['P0300']}).data.communityLeads.length,0);
 assert.equal(engine.run('diagnose',{...args,vehicle:{...vehicle,year:2014}}).data.communityLeads.length,0);
 const chat=createKnowledgeChat({orchestrator:engine,vehicle});
 const answer=await chat.ask('P0300 P0301');assert.equal(answer.communityLeads.length,1);
 assert.equal(answer.communityLeads[0].status,'community_question_lead');
 assert.deepEqual(answer.communityLeads[0].matchedDtcs,[]);assert.equal(answer.communityLeads[0].conditionMet,false);
 assert.equal(answer.observationConfirmed,false);
 assert.equal((await chat.ask('Sources')).sources[0].id,source.id);
});
test('unsigned, stale, wrong revision, changed bundle, duplicate or uncorroborated output stays in independent review',async()=>{
 const f=fixture();
 for(const override of [
  {readReview:async()=>null},
  {readReview:async x=>({...f.signedReview(x),signature:Buffer.alloc(64).toString('base64')})},
  {readReview:async x=>f.signedReview({...x,bundleDigest:'0'.repeat(64)})},
  {readReview:async x=>f.signedReview({...x,corpusRevision:x.corpusRevision+1})},
  {clock:()=>2000},
  {checkDuplicate:async()=>true},
  {checkPublication:async()=>null},
  {proposeDraft:async()=>({...f.draft,finding:{fr:'test@example.invalid',en:'Private'}})}
 ]){
  const t=await stage(f,override);
  assert.equal(t.queuePublication,false);assert.equal(t.publicationChange,null);
  assert.equal(t.decision.reviewRoute,'independent_assessment');
  assert.equal(t.decision.userApprovalCanResolve,false);
 }
 let called=false;
 const t=await stage(f,{baseEvaluator:{evaluate:async({payloadDigest})=>({payloadDigest,assessment:null,templateMatched:true})},proposeDraft:async()=>{called=true;return f.draft;}});
 assert.equal(t.queuePublication,false);assert.equal(called,false);
});
test('tampering, partial bundles, dangling sources and scope substitutions fail closed',async()=>{
 const f=fixture(),t=await stage(f),change=t.publicationChange;
 const next=applyReviewedChange(f.corpus,restored(change)).corpus;
 for(const modify of [
  c=>{c.community_definitions[0].text.fr='Changed';},
  c=>{c.community_definitions.pop();},
  c=>{delete c.community_definitions;},
  c=>{c.community_definitions=null;},
  c=>{c.community_entries=[];},
  c=>{c.community_definitions[0].uid='private';},
  c=>{c.entries[0].diagnostic_v2.applicability.variants[0].market='Unknown';}
 ]){
  const c=structuredClone(next);modify(c);assert.throws(()=>validate(c));
 }
 assert.throws(()=>applyReviewedChange(f.corpus,restored({...change,definitionAssessment:{...change.definitionAssessment,rightsCleared:false}})),/definition_review_required/);
 const altered=structuredClone(change);altered.definitions[0].text.en='Changed';
 assert.throws(()=>applyReviewedChange(f.corpus,restored(altered)),/invalid_community_definition/);
});
test('terminology draft maps reviewed aliases into a new combination, not arbitrary narrative',async()=>{
 const f=fixture(),proposeDraft=createTerminologyDraftProvider({concepts:[
  {kind:'finding',aliases:[f.p.observation],text:f.draft.finding},
  {kind:'resolution',aliases:[f.p.resolution],text:f.draft.resolution}
 ],resolveVariant:async()=>f.draft.variantId});
 assert.equal((await stage(f,{proposeDraft})).queuePublication,true);
 assert.equal(await proposeDraft({...f.p,observation:'Unknown raw narrative'}),null);
 assert.throws(()=>makeDefinition({kind:'finding',variantId:f.draft.variantId,dtcs:f.p.dtcs,referenceIds:f.p.referenceIds,text:{fr:'2G1FA1E3XC0000001',en:'VIN'}}));
});
test('actual signed encrypted package retains both definitions through guarded queue publication',async()=>{
 const f=fixture(),change=(await stage(f)).publicationChange;
 const pair=crypto.generateKeyPairSync('ed25519'),key=crypto.randomBytes(32),keyId='a'.repeat(32);
 const codec=createCodec({trustedPublicKey:pair.publicKey.export({format:'pem',type:'spki'}),signingPrivateKey:pair.privateKey.export({format:'pem',type:'pkcs8'}),signingKeyId:'fixture',
  allowExistingContentKey:true,resolveKey:async()=>key,newKey:async()=>({id:keyId,key})});
 const previous={schema:'camarodiag-knowledge-encrypted-manifest-v1',sequence:6,release_tag:'v0.6.0',published_at:new Date().toISOString(),signing_key_id:'fixture',content_key_id:keyId,corpus_schema:'camarodiag-knowledge-seed-v1',corpus_revision:6,compression:'zstd',cipher:'aes-256-gcm',nonce:Buffer.alloc(12).toString('base64'),plaintext_size_bytes:1,compressed_size_bytes:1};
 let head=0;const rows=new Map(Object.entries(await codec.seal(f.corpus,previous)));
 const repo={readSnapshot:async()=>({sha:head,rows:new Map(rows)}),readFile:async(s,p)=>s.rows.get(p),readPackage:async s=>Object.fromEntries(['knowledge.enc','manifest.json','manifest.sig'].map(k=>[k,s.rows.get(k)])),
  commitCAS:async(s,edits)=>{if(s.sha!==head)return null;for(const [p,b] of Object.entries(edits)){if(b===null)rows.delete(p);else rows.set(p,b);}return String(++head);}};
 const queue=createGitHubPublicationQueue({repository:repo,envelopes:envelopeCodec(crypto.randomBytes(32))}),id=crypto.randomUUID();
 await queue.enqueueReviewed(id,change);
 assert.equal((await queue.processOne(id,codec)).status,'deferred');
 assert.equal((await queue.processOne(id,codec,{assertCommunityAdmission:async x=>assert.equal(x,id)})).status,'published');
 const published=await codec.open(await repo.readPackage(await repo.readSnapshot()));
 assert.equal(published.corpus.community_definitions.length,2);assert.equal(published.manifest.sequence,8);
});

test('novel definition bundle survives encrypted private outbox restart with same publication ticket',async t=>{
 const fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
 const {openPrivateContributionStore}=require('./private-contribution-store.cjs');
 const {submitProposal}=require('./contribution-flow.cjs');
 const {flushReviewed}=require('./contribution-publication-bridge.cjs');
 const f=fixture(),directory=await fs.mkdtemp(path.join(os.tmpdir(),'camarodiag-novel-fixture-')),key=crypto.randomBytes(32);
 let store;
 t.after(async()=>{await store?.close().catch(()=>{});key.fill(0);await fs.rm(directory,{recursive:true,force:true});});
 const opts={directory,key,assertEntitled:async()=>true,cancelQueue:async()=>({status:'cancelled'})};
 store=await openPrivateContributionStore({...opts,create:true});
 await store.changeParticipation({subject:f.record.subject,noticeVersion:NOTICE_VERSION,purpose:PURPOSE,enabled:true,changedAt:1});
 await submitProposal(f.p,{subject:f.record.subject,verified:true,enabled:true,entitled:true},store,100);
 const record=(await store.pendingEvaluations())[0];
 const accepted=await reviewAndStage({record,store,evaluator:createNovelCommunityEvaluator(f.config),catalog:f.catalog});
 assert.equal(accepted.status,'auto_accepted');
 const outbox=(await store.listOutbox())[0];
 let first;
 const queue={enqueueReviewed:async(id,change)=>{first??={id,change};assert.deepEqual({id,change},first);return {status:'pending'};}};
 await flushReviewed({outboxId:outbox.id,store,queue});
 await store.close();store=await openPrivateContributionStore(opts);
 assert.equal((await store.listOutbox())[0].id,outbox.id);
 await flushReviewed({outboxId:outbox.id,store,queue});
 assert.equal(first.change.definitions.length,2);
 assert.notEqual(first.id,outbox.id);
 assert.notEqual(first.id,record.id);
 for(const privateValue of [record.subject,record.id,record.digest,f.p.observation,f.p.resolution])assert(!JSON.stringify(first).includes(privateValue));
 assert.equal(applyReviewedChange(f.corpus,restored(first.change)).corpus.community_definitions.length,2);
});
