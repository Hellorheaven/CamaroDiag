"use strict";
const fs=require('node:fs');const crypto=require('node:crypto');
const {createCodec}=require('./encrypted-codec.cjs');
const {createGitHubPackageStore}=require('./github-package-store.cjs');
const {createGitHubAssetStore}=require('./github-asset-store.cjs');
const {MAX,createObjectCodec,stageReviewedAsset}=require('./ecu-asset-library.cjs');
const {keyBytes,envelopeCodec,createGitHubPublicationQueue}=require('./github-publication-queue.cjs');
// Only a trusted maintainer, after independent review of the exact generic bytes
// and sharing rights, may invoke this CLI. No client flags, no private dumps.
async function main(){const [id,reviewFile,binaryFile]=process.argv.slice(2);if(!id||!reviewFile||!binaryFile||process.argv.length!==5||! /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(id))throw Error('usage');if(fs.statSync(reviewFile).size>65536||fs.statSync(binaryFile).size>MAX)throw Error('file_too_large');const input=JSON.parse(fs.readFileSync(reviewFile,'utf8'));if(Object.keys(input).sort().join(',')!=='assessment,descriptor,referenceIds')throw Error('invalid_review');
 const content=keyBytes(process.env.KNOWLEDGE_ENCRYPTION_KEY),queue=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);let bytes;
 try{if(crypto.timingSafeEqual(content,queue))throw Error('invalid_keys');const idKey=process.env.KNOWLEDGE_CONTENT_KEY_ID,signingPrivateKey=process.env.KNOWLEDGE_SIGNING_PRIVATE_KEY;const pub=crypto.createPublicKey(crypto.createPrivateKey(signingPrivateKey)).export({type:'spki',format:'pem'});const codec=createCodec({trustedPublicKey:pub,signingPrivateKey,signingKeyId:'seed-01',allowExistingContentKey:true,resolveKey:async x=>{if(x!==idKey)throw Error('unknown_key');return content;},newKey:async()=>({id:idKey,key:content})});
 const repository=createGitHubPackageStore({token:process.env.KNOWLEDGE_REPO_TOKEN}),storage=createGitHubAssetStore({token:process.env.KNOWLEDGE_REPO_TOKEN});const before=await codec.open((await repository.readHead()).files);bytes=fs.readFileSync(binaryFile);if(bytes.length>MAX)throw Error('file_too_large');const change=await stageReviewedAsset({...input,bytes,corpus:before.corpus,objectCodec:createObjectCodec(content,idKey),storage});const q=createGitHubPublicationQueue({repository,envelopes:envelopeCodec(queue)});console.log((await q.enqueueReviewed(id,change)).status);
 }finally{bytes?.fill(0);content.fill(0);queue.fill(0);}}
main().catch(()=>{console.error('Reviewed technical object not queued. Check protected configuration and retry with same UUID.');process.exitCode=1;});
