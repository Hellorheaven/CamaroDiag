"use strict";
const c=require('node:crypto'),assert=require('node:assert/strict');
const {standardize}=require('./diagnostic-standard.cjs');
const {digest}=require('./publication-engine.cjs');
const {createCodec}=require('./encrypted-codec.cjs');
const {createGitHubPackageStore}=require('./github-package-store.cjs');
const {keyBytes,envelopeCodec,createGitHubPublicationQueue}=require('./github-publication-queue.cjs');
// One-time trusted structural migration: no new source material or diagnosis.
async function main(){const e=process.env,content=keyBytes(e.KNOWLEDGE_ENCRYPTION_KEY),queue=keyBytes(e.KNOWLEDGE_QUEUE_KEY);try{
 assert(!c.timingSafeEqual(content,queue));const pub=c.createPublicKey(c.createPrivateKey(e.KNOWLEDGE_SIGNING_PRIVATE_KEY)).export({type:'spki',format:'pem'}),keyId=e.KNOWLEDGE_CONTENT_KEY_ID;
 const codec=createCodec({trustedPublicKey:pub,signingPrivateKey:e.KNOWLEDGE_SIGNING_PRIVATE_KEY,signingKeyId:'seed-01',allowExistingContentKey:true,resolveKey:async id=>{assert.equal(id,keyId);return content;},newKey:async()=>({id:keyId,key:content})});
 const repo=createGitHubPackageStore({token:e.KNOWLEDGE_REPO_TOKEN}),q=createGitHubPublicationQueue({repository:repo,envelopes:envelopeCodec(queue)});
 const before=await codec.open((await repo.readHead()).files);const normalized=standardize(before.corpus);
 const entries=normalized.flatMap((record,i)=>{const old=before.corpus.entries[i];const {diagnostic_v2,...original}=record;const {diagnostic_v2:ignored,...oldOriginal}=old;assert.deepEqual(original,oldOriginal);return digest(record)===digest(old)?[]:[{record,expectedDigest:digest(old)}];});
 if(!entries.length){console.log(JSON.stringify({alreadyNormalized:true,sequence:before.manifest.sequence,entries:normalized.length}));return;}
 assert(entries.length<=500);const patch={entries,sources:[]};
 // This review covers the mechanically verified additive migration only. It
 // does not certify the underlying technical facts or introduce any new rights.
 const change={kind:'documentary',...patch,assessment:{trustedEvaluator:true,privacyCleared:true,rightsCleared:true,scopeCleared:true,noExecutableInstructions:true,patchDigest:digest(patch)}};
 const id='f8206b53-e420-4bc4-a14c-515a8f3a9552';await q.enqueueReviewed(id,change);const result=await q.processOne(id,codec);assert.equal(result.status,'published');
 const snap=await repo.readSnapshot(),after=await codec.open(await repo.readPackage(snap));assert(!snap.rows.has('pending/'+id+'.enc')&&snap.rows.has('receipts/'+id+'.enc'));
 assert.equal(after.corpus.entries.length,before.corpus.entries.length);assert.equal(digest(after.corpus.sources),digest(before.corpus.sources));assert.equal(digest(after.corpus.entries),digest(normalized));assert.equal(after.manifest.sequence,before.manifest.sequence+1);assert.deepEqual(standardize(after.corpus),after.corpus.entries);
 console.log(JSON.stringify({verified:true,before:before.manifest.sequence,after:after.manifest.sequence,entries:after.corpus.entries.length,sources:after.corpus.sources.length,variants:normalized.reduce((n,r)=>n+r.diagnostic_v2.applicability.variants.length,0),originalsPreserved:true}));
 }finally{content.fill(0);queue.fill(0);}}
main().catch(()=>{console.error('Standardization failed; no diagnostic payload logged.');process.exitCode=1;});
