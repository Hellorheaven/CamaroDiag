"use strict";
// Trusted maintainer only. Never copy unreviewed research into the signed
// corpus or the reviewed technical-object release. No source bytes in Git.
const crypto=require('node:crypto'),{spawnSync}=require('node:child_process');
const {envelopeCodec,keyBytes}=require('./queue-envelope-codec.cjs');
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
async function restoreResearch(receipt,queueKey,storage){
 const validReceipt=p=>p&&Object.getPrototypeOf(p)===Object.prototype&&Object.keys(p).sort().join(',')==='assetId,encryptedSha256,encryptedSize,id,name,releaseId'&&
  /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-8[0-9a-f]{3}-[0-9a-f]{12}$/.test(p.id)&&/^object-[0-9a-f]{64}\.enc$/.test(p.name)&&
  /^[0-9a-f]{64}$/.test(p.encryptedSha256)&&Number.isSafeInteger(p.encryptedSize)&&p.encryptedSize>=30&&p.encryptedSize<=1024*1024+29&&
  [p.releaseId,p.assetId].every(n=>Number.isSafeInteger(n)&&n>0);
 if(!validReceipt(receipt))throw Error('invalid_research_receipt');
 const key=researchKey(queueKey),codec=envelopeCodec(key);let archive;
 async function read(p){
  if(!validReceipt(p)||p.releaseId!==receipt.releaseId)throw Error('invalid_research_receipt');
  const bytes=await storage.read(p);
  try{
   if(bytes.length!==p.encryptedSize||sha(bytes)!==p.encryptedSha256)throw Error('research_integrity_failed');
   return codec.open(p.id,'job',bytes);
  }finally{bytes.fill(0);}
 }
 try{
  const m=await read(receipt);
  if(m?.schema!=='camarodiag-research-archive-v1'||m.publicationAuthorized!==false||
   !/^[a-f0-9]{40}$/.test(m.snapshot)||! /^[a-f0-9]{64}$/.test(m.archiveDigest)||
   !Number.isSafeInteger(m.archiveSize)||m.archiveSize<1||m.archiveSize>MAX_ARCHIVE||
   !Array.isArray(m.parts)||m.parts.length!==Math.ceil(m.archiveSize/CHUNK))throw Error('invalid_research_manifest');
  const id=identity(key,m.archiveDigest,'manifest');
  if(id.id!==receipt.id||id.name!==receipt.name)throw Error('research_integrity_failed');
  archive=Buffer.alloc(m.archiveSize);
  for(const [index,p] of m.parts.entries()){
   const expected=identity(key,m.archiveDigest,'part:'+index);
   if(p?.id!==expected.id||p.name!==expected.name)throw Error('research_integrity_failed');
   const chunk=await read(p);
   if(chunk?.schema!=='camarodiag-research-chunk-v1'||chunk.index!==index||typeof chunk.data!=='string')throw Error('research_integrity_failed');
   const data=Buffer.from(chunk.data,'base64');
   try{
    if(data.toString('base64')!==chunk.data||data.length!==Math.min(CHUNK,archive.length-index*CHUNK))throw Error('research_integrity_failed');
    data.copy(archive,index*CHUNK);
   }finally{data.fill(0);}
  }
  if(sha(archive)!==m.archiveDigest)throw Error('research_integrity_failed');
  const result=archive;archive=null;return result;
 }finally{archive?.fill(0);key.fill(0);}
}
// Recover the receipt directly from authenticated remote ciphertext, even
// after the CI artifact expires or the original Git history is removed.
async function recoverResearchReceipt(queueKey,storage,{snapshot=SNAPSHOT}={}){
 if(!/^[a-f0-9]{40}$/.test(snapshot)||typeof storage?.listResearchObjects!=='function')throw Error('invalid_research_recovery');
 const key=researchKey(queueKey),codec=envelopeCodec(key);
 try{
  const rows=await storage.listResearchObjects();
  if(!Array.isArray(rows)||rows.length>899)throw Error('invalid_research_recovery');
  const candidates=[];let total=0;
  for(const row of rows){
   if(!/^object-[0-9a-f]{64}\.enc$/.test(row?.name??'')||!Number.isSafeInteger(row.encryptedSize)||row.encryptedSize<30||
      ![row.releaseId,row.assetId].every(n=>Number.isSafeInteger(n)&&n>0))throw Error('invalid_research_recovery');
   // A manifest has at most 128 chunk receipts; larger objects cannot
   // be valid manifests. Bound aggregate downloads even for hostile stores.
   if(row.encryptedSize>128*1024)continue;
   total+=row.encryptedSize;if(total>32*1024*1024)throw Error('research_recovery_budget');
   const h=row.name.slice(7,71),id=h.slice(0,8)+'-'+h.slice(8,12)+'-4'+h.slice(13,16)+'-8'+h.slice(17,20)+'-'+h.slice(20,32);
   const encrypted=await storage.read(row);
   try{
    if(encrypted.length!==row.encryptedSize)throw Error('research_integrity_failed');
    let m;try{m=codec.open(id,'job',encrypted);}catch(e){if(e.code==='invalid_queue_envelope')continue;throw e;}
    if(m?.schema!=='camarodiag-research-archive-v1'||m.snapshot!==snapshot)continue;
    if(!/^[0-9a-f]{64}$/.test(m.archiveDigest??''))throw Error('invalid_research_manifest');
    const expected=identity(key,m.archiveDigest,'manifest');
    if(expected.id!==id||expected.name!==row.name)throw Error('research_integrity_failed');
    candidates.push({snapshot,receipt:{...row,id,encryptedSha256:sha(encrypted)}});
   }finally{encrypted.fill(0);}
  }
  if(candidates.length!==1)throw Error(candidates.length?'ambiguous_research_manifest':'research_manifest_not_found');
  const {receipt}=candidates[0],archive=await restoreResearch(receipt,queueKey,storage);
  try{return {status:'encrypted_archive_verified',snapshot,partCount:Math.ceil(archive.length/CHUNK),receipt};}
  finally{archive.fill(0);}
 }finally{key.fill(0);}
}
async function main(){
 const args=process.argv.slice(2);
 if(args.length!==0&&!(args.length===3&&args[0]==='restore')&&!(args.length===1&&args[0]==='recover-receipt'))throw Error('usage');
 const queueKey=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);let archive;
 try{
  const storage=createResearchQuarantineStore({token:process.env.KNOWLEDGE_REPO_TOKEN});
  if(args[0]==='recover-receipt'){console.log(JSON.stringify(await recoverResearchReceipt(queueKey,storage)));return;}
  if(args[0]==='restore'){
   const fs=require('node:fs/promises'),path=require('node:path');
   const out=path.resolve(args[2]),dir=await fs.realpath(path.dirname(out));
   // Restore only into an existing private directory outside a checkout.
   const st=await fs.stat(dir);
   if(!st.isDirectory()||(process.platform!=='win32'&&(st.mode&0o077)!==0))throw Error('invalid_restore_directory');
   for(let p=dir;;p=path.dirname(p)){
    if(await fs.lstat(path.join(p,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;}))throw Error('invalid_restore_directory');
    if(path.dirname(p)===p)break;
   }
   const f=await fs.open(args[1],'r');let receipt;
   try{const st=await f.stat();if(!st.isFile()||st.size<1||st.size>8192)throw Error('invalid_research_receipt');
    receipt=JSON.parse(await f.readFile('utf8')).receipt;
   }finally{await f.close();}
   archive=await restoreResearch(receipt,queueKey,storage);
   const target=path.join(dir,path.basename(out)),h=await fs.open(target,'wx',0o600);
   try{await h.writeFile(archive);await h.sync();}catch(e){await h.close();await fs.unlink(target);throw e;}finally{await h.close().catch(()=>{});}
   console.log(JSON.stringify({status:'research_archive_restored'}));return;
  }
  const result=spawnSync('git',['archive','--format=tar.gz',SNAPSHOT,'knowledge/research/'],{maxBuffer:MAX_ARCHIVE,stdio:['ignore','pipe','pipe']});
  archive=result.stdout;
  if(result.status!==0||result.error||!archive?.length)throw Error('research_snapshot_unavailable');
  console.log(JSON.stringify(await archiveResearch(archive,queueKey,storage)));
 }finally{archive?.fill(0);queueKey.fill(0);}
}
if(require.main===module)main().catch(()=>{console.error('Research migration or restoration not verified. Check protected configuration and the original Git snapshot or receipt.');process.exitCode=1;});
module.exports={archiveResearch,restoreResearch,recoverResearchReceipt,researchKey,identity};
