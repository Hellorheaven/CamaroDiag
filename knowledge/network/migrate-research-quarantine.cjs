"use strict";
// Trusted maintainer only. Never copy unreviewed research into the signed
// corpus or the reviewed technical-object release. No source bytes in Git.
const crypto=require('node:crypto'),{spawnSync}=require('node:child_process');
const {envelopeCodec,keyBytes}=require('./github-publication-queue.cjs');
const {createResearchQuarantineStore}=require('./github-asset-store.cjs');
const SNAPSHOT='10407ba24de6630658d5a1ceb858dae2e131d439',MAX_ARCHIVE=64*1024*1024,CHUNK=512*1024;
const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
function researchKey(queueKey){
 if(!Buffer.isBuffer(queueKey)||queueKey.length!==32)throw Error('invalid_queue_key');
 return Buffer.from(crypto.hkdfSync('sha256',queueKey,Buffer.alloc(32),Buffer.from('camarodiag-research-quarantine-v1'),32));
}
function identity(key,archiveDigest,part){
 const hash=crypto.createHmac('sha256',key).update('research:'+archiveDigest+':'+part).digest('hex');
 const id=hash.slice(0,8)+'-'+hash.slice(8,12)+'-4'+hash.slice(13,16)+'-8'+hash.slice(17,20)+'-'+hash.slice(20,32);
 return {id,name:'object-'+hash+'.enc'};
}
async function archiveResearch(archive,queueKey,storage,{snapshot=SNAPSHOT}={}){
 if(!Buffer.isBuffer(archive)||archive.length<1||archive.length>MAX_ARCHIVE||! /^[a-f0-9]{40}$/.test(snapshot))throw Error('invalid_archive');
 const key=researchKey(queueKey),codec=envelopeCodec(key),archiveDigest=sha(archive),parts=[];
 async function put(part,value){
  const {id,name}=identity(key,archiveDigest,part),sealed=codec.seal(id,'job',value);
  try{
   const expected=JSON.stringify(value);
   const receipt=await storage.ensure(name,sealed,bytes=>{
    const opened=codec.open(id,'job',bytes);
    if(JSON.stringify(opened)!==expected)throw Error('research_integrity_failed');
    return {encryptedSize:bytes.length,encryptedSha256:sha(bytes)};
   });
   return {id,name,...receipt};
  }finally{sealed.fill(0);}
 }
 try{
  for(let offset=0,index=0;offset<archive.length;offset+=CHUNK,index++){
   const data=archive.subarray(offset,Math.min(offset+CHUNK,archive.length));
   parts.push(await put('part:'+index,{schema:'camarodiag-research-chunk-v1',index,data:data.toString('base64')}));
  }
  const manifest={schema:'camarodiag-research-archive-v1',snapshot,archiveDigest,archiveSize:archive.length,parts,publicationAuthorized:false};
  const receipt=await put('manifest',manifest);
  // Download and authenticate all stored parts again before reporting success.
  const stored=await storage.read(receipt);
  try{
   const actual=codec.open(receipt.id,'job',stored);
   if(JSON.stringify(actual)!==JSON.stringify(manifest)||sha(stored)!==receipt.encryptedSha256)throw Error('research_integrity_failed');
  }finally{stored.fill(0);}
  const hash=crypto.createHash('sha256');let size=0;
  for(const [index,p] of parts.entries()){
   const bytes=await storage.read(p);
   try{
    if(sha(bytes)!==p.encryptedSha256)throw Error('research_integrity_failed');
    const opened=codec.open(p.id,'job',bytes);
    if(opened.schema!=='camarodiag-research-chunk-v1'||opened.index!==index||typeof opened.data!=='string')throw Error('research_integrity_failed');
    const data=Buffer.from(opened.data,'base64');
    try{if(!data.length||data.length>CHUNK||data.toString('base64')!==opened.data)throw Error('research_integrity_failed');hash.update(data);size+=data.length;}finally{data.fill(0);}
   }finally{bytes.fill(0);}
  }
  if(size!==archive.length||hash.digest('hex')!==archiveDigest)throw Error('research_integrity_failed');
  return {status:'encrypted_archive_verified',snapshot,partCount:parts.length,receipt};
 }finally{key.fill(0);}
}
async function main(){
 if(process.argv.length!==2)throw Error('usage');
 const queueKey=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);let archive;
 try{
  const result=spawnSync('git',['archive','--format=tar.gz',SNAPSHOT,'knowledge/research/'],{maxBuffer:MAX_ARCHIVE,stdio:['ignore','pipe','pipe']});
  archive=result.stdout;
  if(result.status!==0||result.error||!archive?.length)throw Error('research_snapshot_unavailable');
  const storage=createResearchQuarantineStore({token:process.env.KNOWLEDGE_REPO_TOKEN});
  console.log(JSON.stringify(await archiveResearch(archive,queueKey,storage)));
 }finally{archive?.fill(0);queueKey.fill(0);}
}
if(require.main===module)main().catch(()=>{console.error('Research migration not verified. Check protected configuration and the original Git snapshot.');process.exitCode=1;});
module.exports={archiveResearch,researchKey,identity};
