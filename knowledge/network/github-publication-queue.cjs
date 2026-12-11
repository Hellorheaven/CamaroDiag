"use strict";
const c=require('node:crypto');
const {digest,applyReviewedChange}=require('./publication-engine.cjs');
const {buildSharedKnowledge}=require('./publication-privacy.cjs');
const {verifyReferenceChange}=require('./ecu-reference-integration.cjs');
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const REVIEW=new Set(['invalid_normalization','record_conflict','missing_source','review_required','invalid_patch','invalid_new_id','publication_privacy_not_cleared','missing_ecu_variant','reference_review_required','invalid_ecu_patch','invalid_ecu_source','invalid_ecu_catalogue']);
const MAX=1024*1024;
function fail(code){throw Object.assign(Error(code),{code});}
const path=(state,id)=>`${state}/${id}.enc`;
function keyBytes(s){if(typeof s!=='string'||! /^[A-Za-z0-9+/]{43}=$/.test(s))fail('invalid_queue_key');const b=Buffer.from(s,'base64');if(b.length!==32||b.toString('base64')!==s)fail('invalid_queue_key');return b;}
function envelopeCodec(key){if(!Buffer.isBuffer(key)||key.length!==32)fail('invalid_queue_key');
  function aad(id,type){if(!UUID.test(id)||!['job','receipt'].includes(type))fail('invalid_queue_id');return Buffer.from('camarodiag-queue-v1:'+type+':'+id);}
  function seal(id,type,value){const a=aad(id,type),plain=Buffer.from(JSON.stringify(value));try{if(plain.length>MAX)fail('queue_payload_too_large');const nonce=c.randomBytes(12),cipher=c.createCipheriv('aes-256-gcm',key,nonce);cipher.setAAD(a);return Buffer.concat([Buffer.from([1]),nonce,cipher.update(plain),cipher.final(),cipher.getAuthTag()]);}finally{plain.fill(0);}}
  function open(id,type,b){const a=aad(id,type);if(!Buffer.isBuffer(b)||b.length<30||b.length>MAX+29||b[0]!==1)fail('invalid_queue_envelope');let p;try{const d=c.createDecipheriv('aes-256-gcm',key,b.subarray(1,13));d.setAAD(a);d.setAuthTag(b.subarray(-16));p=Buffer.concat([d.update(b.subarray(13,-16)),d.final()]);return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(p));}catch{fail('invalid_queue_envelope');}finally{p?.fill(0);}}
  return {seal,open};
}
const CATALOG=['variantIds','findingIds','resolutionIds','referenceIds'];
function restore(change){if(change.kind==='documentary'||change.kind==='ecu_reference')return change;if(change.kind!=='community')fail('invalid_patch');const catalog={};for(const name of CATALOG){if(!Array.isArray(change.catalog?.[name])||change.catalog[name].length>10000)fail('invalid_catalogue');catalog[name]=new Set(change.catalog[name]);}return {...change,catalog};}
// TRUST BOUNDARY: this module is server-only. Never pass a request body or a
// client/model-supplied assessment here. Only independently reviewed technical
// records, never raw proposals, account IDs, VINs, consent receipts or telemetry.
function verifyChange(change){if(!change||typeof change!=='object')fail('invalid_patch');
  if(change.kind==='documentary'){if(Object.keys(change).sort().join(',')!=='assessment,entries,kind,sources'||!Array.isArray(change.entries)||!Array.isArray(change.sources)||!change.entries.length||change.entries.length>500||change.sources.length>500)fail('invalid_patch');const a=change.assessment;if(!a||Object.keys(a).sort().join(',')!=='noExecutableInstructions,patchDigest,privacyCleared,rightsCleared,scopeCleared,trustedEvaluator'||a.trustedEvaluator!==true||a.privacyCleared!==true||a.rightsCleared!==true||a.scopeCleared!==true||a.noExecutableInstructions!==true||a.patchDigest!==digest({entries:change.entries,sources:change.sources}))fail('review_required');}
  else if(change.kind==='ecu_reference'){verifyReferenceChange(change);}
  else if(change.kind==='community'){if(Object.keys(change).sort().join(',')!=='assessment,catalog,input,kind'||Object.keys(change.catalog??{}).sort().join(',')!==CATALOG.slice().sort().join(','))fail('invalid_patch');const restored=restore(change);buildSharedKnowledge(restored.input,restored.catalog,restored.assessment);}
  else fail('invalid_patch');return change;
}
function createGitHubPublicationQueue({repository,envelopes,maxAttempts=8}){
  if(!Number.isInteger(maxAttempts)||maxAttempts<1||maxAttempts>20)fail('invalid_attempts');
  async function retry(fn){for(let i=0;i<maxAttempts;i++){const s=await repository.readSnapshot();try{const r=await fn(s);if(r!==null)return r;}catch(e){if(e.code!=='ambiguous_publish')throw e;}}fail('queue_retry_required');}
  async function read(s,id,state){return envelopes.open(id,state==='receipts'?'receipt':'job',await repository.readFile(s,path(state,id)));}
  async function enqueueReviewed(id,change){if(!UUID.test(id))fail('invalid_queue_id');verifyChange(change);const hash=digest(change),job={schema:1,hash,change};return retry(async s=>{
    for(const state of ['receipts','pending','review'])if(s.rows.has(path(state,id))){const old=await read(s,id,state);if(old.hash!==hash&&!(state==='receipts'&&old.status==='cancelled'&&old.hash===null))fail('idempotency_conflict');return {status:state==='receipts'?old.status:state};}
    const commit=await repository.commitCAS(s,{[path('pending',id)]:envelopes.seal(id,'job',job)});return commit?{status:'pending'}:null;});}
  // Cancellation and publication linearize on the SAME Git ref; cancellation
  // must be called by the trusted admission service. No personal data in Git.
  async function cancel(id){if(!UUID.test(id))fail('invalid_queue_id');return retry(async s=>{if(s.rows.has(path('receipts',id)))return {status:(await read(s,id,'receipts')).status};const state=['pending','review'].find(x=>s.rows.has(path(x,id)));const job=state?await read(s,id,state):null;const commit=await repository.commitCAS(s,{...(state?{[path(state,id)]:null}:{}),[path('receipts',id)]:envelopes.seal(id,'receipt',{hash:job?.hash??null,status:'cancelled'})});return commit?{status:'cancelled'}:null;});}
  async function replaceReviewed(id,expectedHash,change){if(!UUID.test(id)||! /^[a-f0-9]{64}$/.test(expectedHash))fail('invalid_queue_id');verifyChange(change);const hash=digest(change);return retry(async s=>{if(s.rows.has(path('receipts',id)))return {status:(await read(s,id,'receipts')).status};if(!s.rows.has(path('review',id)))fail('not_in_review');const old=await read(s,id,'review');if(old.hash!==expectedHash)fail('record_conflict');const commit=await repository.commitCAS(s,{[path('review',id)]:null,[path('pending',id)]:envelopes.seal(id,'job',{schema:1,hash,change})});return commit?{status:'pending'}:null;});}
  async function processOne(id,codec){if(!UUID.test(id))fail('invalid_queue_id');return retry(async s=>{
    if(s.rows.has(path('receipts',id)))return {status:(await read(s,id,'receipts')).status};
    if(!s.rows.has(path('pending',id)))return {status:s.rows.has(path('review',id))?'review':'not_found'};
    const raw=await repository.readFile(s,path('pending',id));const job=envelopes.open(id,'job',raw);
    if(job.schema!==1||job.hash!==digest(job.change))fail('invalid_queue_envelope');
    const current=await codec.open(await repository.readPackage(s));let result;
    try{verifyChange(job.change);result=applyReviewedChange(current.corpus,restore(job.change));}
    catch(e){if(!REVIEW.has(e.code??e.message))throw e;const commit=await repository.commitCAS(s,{[path('pending',id)]:null,[path('review',id)]:raw});return commit?{status:'review'}:null;}
    let files={},sequence=current.manifest.sequence;
    if(result.changed){files=await codec.seal(result.corpus,current.manifest);const check=await codec.open(files);if(digest(check.corpus)!==digest(result.corpus)||check.manifest.sequence!==sequence+1)fail('package_verification_failed');sequence=check.manifest.sequence;}
    // Receipt, removal, and all three package files are one atomic commit.
    const commit=await repository.commitCAS(s,{...files,[path('pending',id)]:null,[path('receipts',id)]:envelopes.seal(id,'receipt',{hash:job.hash,status:'published',sequence})});return commit?{status:'published',sequence}:null;
  });}
  async function drain(codec,{maxJobs=50}={}){if(!Number.isInteger(maxJobs)||maxJobs<1||maxJobs>500)fail('invalid_batch');const s=await repository.readSnapshot();const ids=[...s.rows.keys()].filter(x=>x.startsWith('pending/')).map(x=>x.slice(8,-4)).sort().slice(0,maxJobs);const counts={published:0,review:0,cancelled:0,not_found:0,failed:0};for(const id of ids){try{const r=await processOne(id,codec);counts[r.status]++;}catch{counts.failed++;}}return counts;}
  return {enqueueReviewed,cancel,replaceReviewed,processOne,drain};
}
module.exports={keyBytes,envelopeCodec,createGitHubPublicationQueue};
