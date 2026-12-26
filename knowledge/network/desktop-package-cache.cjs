"use strict";
// Local host-owned cache. No network, model invocation, credentials on disk,
// raw captures or plaintext corpus. The host supplies the authorized key and
// a protected release floor; a malicious OS user can delete/replay local files.
const fs=require('node:fs/promises'),path=require('node:path'),crypto=require('node:crypto');
const {openOrchestrator}=require('./knowledge-orchestrator.cjs');
const MAX_ARTIFACT=16*1024*1024,MAX_RECORD=24*1024*1024;
const SCHEMA='camarodiag-desktop-cache-v1',SHA=/^[a-f0-9]{64}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
function b64(s,max){if(typeof s!=='string'||!s.length||s.length>4*Math.ceil(max/3))fail('invalid_cache');
 const b=Buffer.from(s,'base64');if(!b.length||b.length>max||b.toString('base64')!==s)fail('invalid_cache');return b;}
function floorCheck(head,seq,hash){if(head.sequence<seq||head.sequence===seq&&hash!==undefined&&head.manifestHash!==hash)fail('rollback_detected');}
async function boundedRead(file){
 const h=await fs.open(file,'r');try{const st=await h.stat();if(!st.isFile()||st.size<1||st.size>MAX_RECORD)fail('invalid_cache');
  const bytes=Buffer.alloc(st.size);let offset=0;while(offset<bytes.length){const {bytesRead}=await h.read(bytes,offset,bytes.length-offset,offset);if(!bytesRead)fail('invalid_cache');offset+=bytesRead;}
  if((await h.read(Buffer.alloc(1),0,1,offset)).bytesRead)fail('invalid_cache');
  return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));
 }finally{await h.close();}
}
function createDesktopCache(directory,{trustedPublicKey,signingKeyId,resolveKey,minimumSequence=1,expectedManifestHash}){
 if(typeof directory!=='string'||!directory||typeof resolveKey!=='function'||!Number.isSafeInteger(minimumSequence)||minimumSequence<1||
    expectedManifestHash!==undefined&&(typeof expectedManifestHash!=='string'||!SHA.test(expectedManifestHash)))fail('invalid_release_floor');
 const pub=crypto.createPublicKey(trustedPublicKey);if(pub.asymmetricKeyType!=='ed25519')fail('invalid_cache');
 const dir=path.resolve(directory),file=path.join(dir,'knowledge-cache-v1.json'),lock=path.join(dir,'knowledge-cache-v1.lock');
 const opts={trustedPublicKey,signingKeyId,resolveKey,minimumSequence,expectedManifestHash};
 function verifyHeader(manifest,signature){
  if(!Buffer.isBuffer(manifest)||!manifest.length||manifest.length>65536||!Buffer.isBuffer(signature)||signature.length>256)fail('invalid_cache');
  const sig=b64(signature.toString('utf8').trim(),64);
  if(sig.length!==64||!crypto.verify(null,manifest,pub,sig))fail('invalid_cache_signature');
  const m=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(manifest));
  if(m.schema!=='camarodiag-knowledge-encrypted-manifest-v1'||m.signing_key_id!==signingKeyId||!Number.isSafeInteger(m.sequence)||m.sequence<1||
     m.artifact?.name!=='knowledge.enc'||!Number.isSafeInteger(m.artifact.size_bytes)||m.artifact.size_bytes<17||m.artifact.size_bytes>MAX_ARTIFACT||
     typeof m.artifact.sha256!=='string'||!SHA.test(m.artifact.sha256))fail('invalid_cache');
  return {sequence:m.sequence,manifestHash:sha(manifest),artifactSize:m.artifact.size_bytes,artifactHash:m.artifact.sha256};
 }
 async function state(){
  let r;try{r=await boundedRead(file);}catch(e){if(e.code==='ENOENT')return null;throw e;}
  if(!r||Object.keys(r).sort().join(',')!=='artifact,manifest,schema,signature'||r.schema!==SCHEMA)fail('invalid_cache');
  const manifest=b64(r.manifest,65536),signature=b64(r.signature,256),head=verifyHeader(manifest,signature);
  const artifact=r.artifact===null?null:b64(r.artifact,MAX_ARTIFACT);
  if(artifact&&(artifact.length!==head.artifactSize||sha(artifact)!==head.artifactHash))fail('invalid_cache_artifact');
  return {head,manifest,signature,artifact};
 }
 async function write(s,guard=()=>{}){
  guard();
  const temp=path.join(dir,'.knowledge-'+crypto.randomUUID()+'.tmp');
  let h;try{
   h=await fs.open(temp,'wx',0o600);await h.writeFile(JSON.stringify({schema:SCHEMA,manifest:s.manifest.toString('base64'),signature:s.signature.toString('base64'),artifact:s.artifact?.toString('base64')??null}));await h.sync();await h.close();h=null;
   // Same directory: readers see the previous complete file or the new file.
   guard();await fs.rename(temp,file);
  }finally{await h?.close();await fs.unlink(temp).catch(e=>{if(e.code!=='ENOENT')throw e;});}
 }
 async function locked(action){
  await fs.mkdir(dir,{recursive:true,mode:0o700});
  let h;try{h=await fs.open(lock,'wx',0o600);}catch(e){if(e.code==='EEXIST')fail('cache_busy');throw e;}
  try{return await action();}finally{await h.close();await fs.unlink(lock);}
 }
 const publicState=s=>({sequence:s.head.sequence,manifestHash:s.head.manifestHash,hasArtifact:s.artifact!==null});
 return Object.freeze({
  // Sync may need to advance a valid older cache to a newer external floor.
  // Watermark is metadata only; open/status still enforce the external floor.
  async watermark(){const s=await state();return s?publicState(s):null;},
  async status(){const s=await state();if(!s)return null;floorCheck(s.head,minimumSequence,expectedManifestHash);return publicState(s);},
  async install(files,guard=()=>{},expected=undefined){return locked(async()=>{
   guard();
   // Copy input so the caller cannot mutate bytes after verification.
   const copy={};for(const [name,max] of [['manifest.json',65536],['manifest.sig',256],['knowledge.enc',MAX_ARTIFACT]]){
    const value=files?.[name];if(!Buffer.isBuffer(value)||!value.length||value.length>max)fail('invalid_cache');copy[name]=Buffer.from(value);
   }
   const head=verifyHeader(copy['manifest.json'],copy['manifest.sig']);floorCheck(head,minimumSequence,expectedManifestHash);
   const old=await state();
   // An explicit eviction or another install must not be overwritten by an
   // earlier sync. Compare under the same exclusive lock as publication.
   if(expected!==undefined){
    const actual=old?publicState(old):null;
    if(expected===null?actual!==null:!actual||actual.sequence!==expected.sequence||
       actual.manifestHash!==expected.manifestHash||actual.hasArtifact!==expected.hasArtifact)fail('cache_changed');
   }
   if(old)floorCheck(head,old.head.sequence,old.head.manifestHash);
   guard();const verified=await openOrchestrator(copy,opts);guard();
   if(verified.sequence!==head.sequence||verified.manifestHash!==head.manifestHash)fail('invalid_cache');
   const next={head,manifest:copy['manifest.json'],signature:copy['manifest.sig'],artifact:copy['knowledge.enc']};
   await write(next,guard);return publicState(next);
  });},
  async open(){const s=await state();if(!s||!s.artifact)fail('cache_empty');floorCheck(s.head,minimumSequence,expectedManifestHash);
   return openOrchestrator({'manifest.json':s.manifest,'manifest.sig':s.signature,'knowledge.enc':s.artifact},opts);},
  async evict(){return locked(async()=>{const s=await state();if(!s)return null;floorCheck(s.head,minimumSequence,expectedManifestHash);
   const next={...s,artifact:null};await write(next);return publicState(next);});}
 });
}
module.exports={createDesktopCache};
