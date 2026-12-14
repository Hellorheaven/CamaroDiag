"use strict";
// Knowledge distribution lives outside Firebase. Host supplies an existing
// account verifier and private key resolver; neither is controlled by clients.
const {createHash}=require('node:crypto');
const {verifyHead}=require('./desktop-sync.cjs');
const ROOT='https://raw.githubusercontent.com/Hellorheaven/CamaroDiag-Knowledge/';
const SHA=/^[a-f0-9]{40}$/,KEY=/^[a-f0-9]{32}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const exact=(obj,keys)=>obj&&Object.getPrototypeOf(obj)===Object.prototype&&Object.keys(obj).sort().join(',')===keys.slice().sort().join(',');
function createRepositoryHeadReader({repository,trustedPublicKey,signingKeyId='seed-01'}){
 if(!repository||typeof repository.readHead!=='function')fail('invalid_release_config');
 let watermark=null;
 return async()=>{
  // Read only public signed metadata at one immutable Git commit. The
  // fallback supports existing injected repositories used by the worker.
  let commit,manifest,sig;
  if(typeof repository.readSnapshot==='function'&&typeof repository.readFile==='function'){
   const snapshot=await repository.readSnapshot();commit=snapshot.sha;
   [manifest,sig]=await Promise.all([repository.readFile(snapshot,'manifest.json'),repository.readFile(snapshot,'manifest.sig')]);
  }else{
   const snapshot=await repository.readHead();commit=snapshot.sha;
   manifest=snapshot.files?.['manifest.json'];sig=snapshot.files?.['manifest.sig'];
  }
  if(!SHA.test(commit??'')||!Buffer.isBuffer(manifest)||manifest.length<1||manifest.length>65536||
     !Buffer.isBuffer(sig)||sig.length<1||sig.length>256)fail('invalid_head');
  const m=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(manifest));
  const result={commit,sequence:m.sequence,manifestSha256:createHash('sha256').update(manifest).digest('hex'),
    manifestBase64:manifest.toString('base64'),signature:sig.toString('utf8').trim(),contentKeyId:m.content_key_id,
    releaseTag:m.release_tag,artifactUrl:ROOT+commit+'/knowledge.enc',artifactSha256:m.artifact?.sha256,artifactSize:m.artifact?.size_bytes};
  const verified=verifyHead(result,{trustedPublicKey,signingKeyId});
  if(watermark&&(verified.sequence<watermark.sequence||
    verified.sequence===watermark.sequence&&verified.manifestHash!==watermark.manifestHash))fail('invalid_head');
  watermark=verified;return result;
 };
}
function createKnowledgeReleaseService({authenticate,readHead,resolveKey,trustedPublicKey,signingKeyId='seed-01'}){
 if(typeof authenticate!=='function'||typeof readHead!=='function'||typeof resolveKey!=='function'||!trustedPublicKey)fail('invalid_release_config');
 async function owner(credential){
  // The host must check signature, issuer, audience, expiry, revocation
  // and current account role/rights. Never trust a client-supplied role.
  const a=await authenticate(credential);
  if(!a||typeof a.subject!=='string'||!a.subject||a.verified!==true||a.enabled!==true||
     a.owner!==true||a.entitled!==true)fail('not_authorized');
  return a.subject;
 }
 async function current(){const head=await readHead();verifyHead(head,{trustedPublicKey,signingKeyId});return head;}
 return Object.freeze({
  async head(credential,body){
   if(!exact(body,[]))fail('invalid_request');
   const subject=await owner(credential),head=await current();
   if(await owner(credential)!==subject)fail('not_authorized');
   return head;
  },
  async key(credential,body){
   if(!exact(body,['sequence','contentKeyId'])||!Number.isSafeInteger(body.sequence)||body.sequence<1||
      typeof body.contentKeyId!=='string'||!KEY.test(body.contentKeyId))fail('invalid_request');
   const subject=await owner(credential),head=await current();
   if(head.sequence!==body.sequence||head.contentKeyId!==body.contentKeyId)fail('not_found');
   if(await owner(credential)!==subject)fail('not_authorized');
   // The resolver returns an owned 32-byte buffer; erase it even on failure.
   const key=await resolveKey(head.contentKeyId,head.sequence);
   try{
    if(!Buffer.isBuffer(key)||key.length!==32)fail('not_found');
    const latest=await current();
    if(latest.sequence!==head.sequence||latest.manifestSha256!==head.manifestSha256)fail('not_found');
    if(await owner(credential)!==subject)fail('not_authorized');
    return {sequence:head.sequence,contentKeyId:head.contentKeyId,key:key.toString('base64')};
   }finally{if(Buffer.isBuffer(key))key.fill(0);}
  }
 });
}
module.exports={createRepositoryHeadReader,createKnowledgeReleaseService};
