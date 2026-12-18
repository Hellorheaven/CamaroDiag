"use strict";
const crypto=require('node:crypto');
const {createCodec}=require('./encrypted-codec.cjs');
const {createGitHubPackageStore}=require('./github-package-store.cjs');
const {keyBytes,envelopeCodec,createGitHubPublicationQueue}=require('./github-publication-queue.cjs');
const {parseTrustedReviewers}=require('./table-review-attestation.cjs');
async function main(){
  const {KNOWLEDGE_REPO_TOKEN:token,KNOWLEDGE_ENCRYPTION_KEY:contentKey,KNOWLEDGE_SIGNING_PRIVATE_KEY:signingPrivateKey,KNOWLEDGE_CONTENT_KEY_ID:id,KNOWLEDGE_QUEUE_KEY:queueKey}=process.env;
  if(![token,contentKey,signingPrivateKey,id,queueKey].every(Boolean)||! /^[a-f0-9]{32}$/.test(id))throw Error('missing_configuration');
  const content=keyBytes(contentKey),queue=keyBytes(queueKey);
  try{if(crypto.timingSafeEqual(content,queue))throw Error('queue_key_must_be_distinct');
    const pub=crypto.createPublicKey(crypto.createPrivateKey(signingPrivateKey)).export({type:'spki',format:'pem'});
    const codec=createCodec({trustedPublicKey:pub,signingPrivateKey,signingKeyId:'seed-01',allowExistingContentKey:true,
      resolveKey:async keyId=>{if(keyId!==id)throw Error('unknown_content_key');return content;},newKey:async()=>({id,key:content})});
    const repository=createGitHubPackageStore({token});
    const reviewers=parseTrustedReviewers(process.env.KNOWLEDGE_DOCUMENTARY_REVIEWERS,{releasePublicKey:pub});
    const worker=createGitHubPublicationQueue({repository,envelopes:envelopeCodec(queue),trustedReviewers:reviewers});
    const result=await worker.drain(codec,{maxJobs:50});console.log(JSON.stringify(result));if(result.failed)process.exitCode=1;
  }finally{content.fill(0);queue.fill(0);}
}
main().catch(()=>{console.error('Knowledge publication failed; pending files retained.');process.exitCode=1;});
