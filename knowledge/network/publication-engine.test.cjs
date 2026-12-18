"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),c=require('node:crypto');
const {digest,applyReviewedChange,publishJob}=require('./publication-engine.cjs');const {createCodec}=require('./encrypted-codec.cjs');const {createGitHubPackageStore}=require('./github-package-store.cjs');const {makeCandidate,digestCandidate}=require('./publication-privacy.cjs');
const source={id:'fixture.source',url:'https://example.invalid/fixture'};
const row=(id,text)=>({id,text,source_ids:[source.id],execution_authorized:false});
const root={schema:'camarodiag-knowledge-seed-v1',revision:7,entries:[row('fixture.old','old')],sources:[source]};
function patch(record,expectedDigest=null){const data={entries:[{record,expectedDigest}],sources:[]};return {kind:'documentary',...data,assessment:{trustedEvaluator:true,privacyCleared:true,rightsCleared:true,scopeCleared:true,noExecutableInstructions:true,patchDigest:digest(data)}};}
const A=patch(row('fixture.a','A')),B=patch(row('fixture.b','B'));
test('additive merge and idempotent retry preserve prior data',()=>{const a=applyReviewedChange(root,A);const b=applyReviewedChange(a.corpus,B);assert.equal(b.corpus.entries.length,3);assert.equal(b.corpus.revision,9);assert.deepEqual(applyReviewedChange(b.corpus,A),{changed:false,corpus:b.corpus});assert.deepEqual(root.entries,[row('fixture.old','old')]);});
test('stale corrections never overwrite; exact retry succeeds',()=>{const d=digest(root.entries[0]);const a=patch(row('fixture.old','new'),d);const b=patch(row('fixture.old','different'),d);const next=applyReviewedChange(root,a).corpus;assert.throws(()=>applyReviewedChange(next,b),{code:'record_conflict'});assert.equal(applyReviewedChange(next,a).changed,false);});
test('review digest cannot be reused for altered data',()=>{const p=structuredClone(A);p.entries[0].record.text='tampered';assert.throws(()=>applyReviewedChange(root,p),{code:'review_required'});});
test('legacy IDs stay unchanged; new IDs normalized',()=>{const old={...root,entries:[row('legacy V6','old')]};assert.equal(applyReviewedChange(old,A).corpus.entries[0].id,'legacy V6');assert.throws(()=>applyReviewedChange(old,patch(row('new V6','bad'))),{code:'invalid_new_id'});});
test('community output excludes raw metadata and does not replace documentary knowledge',()=>{const input={kind:'repair_confirmed',variantId:'fixture.variant',dtcs:['P0300'],findingId:'fixture.finding',resolutionId:'fixture.resolution',referenceIds:[source.id]};const catalog={variantIds:new Set([input.variantId]),findingIds:new Set([input.findingId]),resolutionIds:new Set([input.resolutionId]),referenceIds:new Set([source.id])};const assessment={trustedEvaluator:true,candidateDigest:digestCandidate(makeCandidate(input,catalog)),noPersonalData:true,reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};const job={kind:'community',input,catalog,assessment};const result=applyReviewedChange(root,job).corpus;assert.deepEqual(result.entries,root.entries);assert.equal(result.community_entries[0].executionAuthorized,false);assert.equal(applyReviewedChange(result,job).changed,false);assert.throws(()=>applyReviewedChange(root,{...job,input:{...input,uid:'private'}}));});
function harness(){let state={sha:'initial',files:{corpus:root,manifest:{sequence:7,corpus_revision:7}}},lost=false,conflict=false;return {state:()=>state,lose:()=>{lost=true},conflict:()=>{conflict=true},store:{withPublication:async(id,fn)=>fn({change:id}),assertPublicationAllowed:async()=>{}},codec:{open:async files=>files,seal:async(corpus,m)=>({corpus,manifest:{sequence:m.sequence+1,corpus_revision:corpus.revision}})},repository:{readHead:async()=>state,publishCAS:async(expected,files)=>{if(conflict){conflict=false;const next=applyReviewedChange(state.files.corpus,B).corpus;state={sha:'external',files:{corpus:next,manifest:{sequence:8,corpus_revision:8}}};return null;}if(state.sha!==expected)return null;state={sha:'commit-'+files.manifest.sequence,files};if(lost){lost=false;throw Object.assign(Error('lost'),{code:'ambiguous_publish'});}return state.sha;}}};}
test('CAS loss to another publisher is rebased without dropping either change',async()=>{const h=harness();h.conflict();const r=await publishJob(A,h);assert.equal(r.sequence,9);assert.equal(h.state().files.corpus.entries.length,3);});
test('lost response after commit recovers without new revision',async()=>{const h=harness();h.lose();const r=await publishJob(A,h);assert.equal(r.status,'already_integrated');assert.equal(r.sequence,8);assert.equal(h.state().files.corpus.entries.length,2);});
test('admission revoked immediately before write prevents publication',async()=>{const h=harness();let n=0;h.store.assertPublicationAllowed=async()=>{if(++n===2)throw Error('revoked');};await assert.rejects(publishJob(A,h),/revoked/);assert.equal(h.state().sha,'initial');});
test('codec roundtrip, fresh key and signed tamper rejection',async()=>{const kp=c.generateKeyPairSync('ed25519'),keys=new Map();const oldId='0'.repeat(32);const codec=createCodec({trustedPublicKey:kp.publicKey.export({format:'pem',type:'spki'}),signingPrivateKey:kp.privateKey.export({format:'pem',type:'pkcs8'}),signingKeyId:'fixture',resolveKey:async id=>keys.get(id),newKey:async()=>{const id=c.randomBytes(16).toString('hex'),key=c.randomBytes(32);keys.set(id,key);return {id,key};}});const prev={schema:'camarodiag-knowledge-encrypted-manifest-v1',sequence:6,release_tag:'v0.6.0',published_at:new Date().toISOString(),signing_key_id:'fixture',content_key_id:oldId,corpus_schema:root.schema,corpus_revision:6,compression:'zstd',cipher:'aes-256-gcm',nonce:Buffer.alloc(12).toString('base64'),plaintext_size_bytes:1,compressed_size_bytes:1};const files=await codec.seal(root,prev);const x=await codec.open(files);assert.deepEqual(x.corpus,root);assert.notEqual(x.manifest.content_key_id,oldId);const corrupt=Buffer.from(files['knowledge.enc']);corrupt[0]^=1;await assert.rejects(codec.open({...files,'knowledge.enc':corrupt}));await assert.rejects(codec.open({...files,'manifest.sig':Buffer.alloc(88)}));});
test('Git adapter refuses stale head without any write',async()=>{const calls=[];const store=createGitHubPackageStore({token:'fixture',fetchImpl:async(url,opts)=>{calls.push(opts.method);return {ok:true,json:async()=>({object:{sha:'a'.repeat(40)}})};}});assert.equal(await store.publishCAS('b'.repeat(40),{}),null);assert.deepEqual(calls,['GET']);});

test('new documentary records receive deterministic v2 projection and retries do not duplicate',()=>{
 const raw={...row('fixture.new','synthetic'),make:'Fixture',model:'A',year:2012,topic:'dtc:P0299'};
 const job=patch(raw);const r=applyReviewedChange(root,job).corpus;
 const entry=r.entries.find(x=>x.id===raw.id);
 assert.equal(entry.diagnostic_v2.schema,'camarodiag-diagnostic-record-v2');
 assert.equal(entry.diagnostic_v2.applicability.variants[0].model_year.from,2012);
 assert.equal(applyReviewedChange(r,job).changed,false);
});
test('a reviewed patch cannot smuggle a contradictory projection',()=>{
 const raw={...row('fixture.new','synthetic'),make:'Fixture',model:'A',year:2012};
 const r=applyReviewedChange(root,patch(raw)).corpus.entries.find(x=>x.id===raw.id);
 r.diagnostic_v2.applicability.variants[0].model='B';
 assert.throws(()=>applyReviewedChange(root,patch(r)),{code:'invalid_normalization'});
});

test('equivalent community records do not multiply when references differ',()=>{
 const corpus={...root,sources:[source,{id:'fixture.second',url:'https://example.invalid/second'}]};
 function job(referenceIds,resolutionId='fixture.resolution',dtcs=['P0300']){
  const input={kind:'repair_confirmed',variantId:'fixture.variant',dtcs,findingId:'fixture.finding',resolutionId,referenceIds};
  const catalog={variantIds:new Set([input.variantId]),findingIds:new Set([input.findingId]),resolutionIds:new Set([resolutionId]),referenceIds:new Set(corpus.sources.map(x=>x.id))};
  const assessment={trustedEvaluator:true,candidateDigest:digestCandidate(makeCandidate(input,catalog)),noPersonalData:true,
   reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};
  return {kind:'community',input,catalog,assessment};
 }
 const first=applyReviewedChange(corpus,job([source.id,'fixture.second'])).corpus;
 assert.deepEqual(applyReviewedChange(first,job([source.id])),{changed:false,corpus:first});
 assert.deepEqual(applyReviewedChange(first,job(['fixture.second',source.id])),{changed:false,corpus:first});
 const single=applyReviewedChange(corpus,job([source.id])).corpus;
 // A historical package may contain redundant rows created before this rule.
 const legacy={...first,community_entries:[single.community_entries[0],first.community_entries[0]]};
 const incoming=job(['fixture.second']);
 assert.deepEqual(applyReviewedChange(legacy,incoming),{changed:false,corpus:legacy});
 const reversed={...legacy,community_entries:legacy.community_entries.slice().reverse()};
 assert.deepEqual(applyReviewedChange(reversed,incoming),{changed:false,corpus:reversed});
 assert.throws(()=>applyReviewedChange(single,job(['fixture.second'])),{code:'community_reference_reconciliation_required'});
 assert.throws(()=>applyReviewedChange(single,job([source.id,'fixture.second'])),{code:'community_reference_reconciliation_required'});
 // Different repairs or code combinations can be legitimate distinct cases.
 assert.equal(applyReviewedChange(single,job([source.id],'fixture.alternative')).corpus.community_entries.length,2);
 assert.equal(applyReviewedChange(single,job([source.id],'fixture.resolution',['P0301'])).corpus.community_entries.length,2);
 assert.equal(single.community_entries.length,1);
});
