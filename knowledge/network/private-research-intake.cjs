"use strict";
// Server/maintainer local intake only. Unreviewed material stays on a private
// filesystem, never in Git, release assets, client APIs or the signed corpus.
const fs=require('node:fs/promises'),path=require('node:path'),crypto=require('node:crypto');
const {constants}=require('node:fs');
const MAX=64*1024*1024,MAX_RECORD=16384,MAX_ITEMS=10000;
const HEX=/^[a-f0-9]{64}$/;
const KINDS=new Set(['unknown','documentation','pid','dtc','protocol','firmware','calibration','definition']);
const fail=code=>{throw Object.assign(Error(code),{code});};
const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
const privateMode=s=>process.platform==='win32'||(s.mode&0o077)===0;
const id=x=>{if(typeof x!=='string'||!HEX.test(x))fail('invalid_intake_id');return x;};
async function privateDir(p,create=false){
 if(create)await fs.mkdir(p,{mode:0o700}).catch(e=>{if(e.code!=='EEXIST')throw e;});
 const s=await fs.lstat(p);
 if(!s.isDirectory()||s.isSymbolicLink()||!privateMode(s))fail('invalid_intake_directory');
 return s;
}
async function outsideGit(root){
 for(let d=root;;d=path.dirname(d)){
  if(await fs.lstat(path.join(d,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;}))fail('intake_must_be_outside_git');
  if(path.dirname(d)===d)break;
 }
}
async function readFile(file,max,{privateOnly=false}={}){
 const before=await fs.lstat(file);
 if(!before.isFile()||before.isSymbolicLink()||before.nlink!==1||before.size<1||before.size>max||
    (privateOnly&&!privateMode(before)))fail('invalid_intake_file');
 const h=await fs.open(file,constants.O_RDONLY|(constants.O_NOFOLLOW??0));
 let bytes;
 try{
  const s=await h.stat();
  if(!s.isFile()||s.nlink!==1||s.dev!==before.dev||s.ino!==before.ino||s.size!==before.size||
    (privateOnly&&!privateMode(s)))fail('changed_intake_file');
  bytes=Buffer.alloc(s.size);let pos=0;
  while(pos<bytes.length){const r=await h.read(bytes,pos,bytes.length-pos,pos);if(!r.bytesRead)fail('changed_intake_file');pos+=r.bytesRead;}
  const end=await h.stat();
  if(end.size!==s.size||end.mtimeMs!==s.mtimeMs||end.ctimeMs!==s.ctimeMs||end.nlink!==1||
    (await h.read(Buffer.alloc(1),0,1,pos)).bytesRead)fail('changed_intake_file');
  const result=bytes;bytes=null;return result;
 }finally{bytes?.fill(0);await h.close();}
}
function parse(bytes){return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));}
async function createOnce(dir,name,bytes){
 const temp=path.join(dir,'.tmp-'+crypto.randomUUID()),target=path.join(dir,name);
 let h,created=false;
 try{
  h=await fs.open(temp,'wx',0o600);await h.writeFile(bytes);await h.sync();await h.close();h=null;
  try{await fs.link(temp,target);created=true;}catch(e){if(e.code!=='EEXIST')throw e;}
  await fs.unlink(temp);
  if(!created){
   const old=await readFile(target,bytes.length,{privateOnly:true});
   try{if(!old.equals(bytes))fail('intake_conflict');}finally{old.fill(0);}
  }
  if(process.platform!=='win32'){const d=await fs.open(dir,'r');try{await d.sync();}finally{await d.close();}}
  return created;
 }finally{await h?.close().catch(()=>{});await fs.unlink(temp).catch(()=>{});}
}
function metadata(input){
 if(!exact(input,['kindHint','sourceRef','origin'])||!KINDS.has(input.kindHint)||
    !['public_document','authorized_generic','manual_review'].includes(input.origin)||
    typeof input.sourceRef!=='string'||input.sourceRef.trim()!==input.sourceRef||input.sourceRef.length<1||
    input.sourceRef.length>512||/[\p{C}]/u.test(input.sourceRef))fail('invalid_intake_metadata');
 return {kindHint:input.kindHint,origin:input.origin,sourceRef:input.sourceRef};
}
function classify(bytes){
 // A format hint is not semantic identity, provenance or redistribution approval.
 const prefix=bytes.subarray(0,Math.min(4096,bytes.length)).toString('utf8').trimStart();
 let format='unknown';
 if(bytes.subarray(0,5).toString('ascii')==='%PDF-')format='pdf';
 else if(bytes[0]===0x50&&bytes[1]===0x4b&&bytes[2]===3&&bytes[3]===4)format='zip';
 else if(bytes[0]===0x1f&&bytes[1]===0x8b)format='gzip';
 else if(prefix.startsWith('{')||prefix.startsWith('['))format='json_candidate';
 else if(/^:[0-9A-Fa-f]{10,}/.test(prefix))format='intel_hex_candidate';
 else if(/^S[0-9][0-9A-Fa-f]{8,}/.test(prefix))format='srecord_candidate';
 else if(prefix.startsWith('<?xml'))format='xml_candidate';
 return format;
}
async function openPrivateIntake(root){
 if(process.platform==='win32')fail('posix_private_intake_required'); // ACLs not independently validated.
 if(typeof root!=='string'||!path.isAbsolute(root))fail('invalid_intake_directory');
 const original=await privateDir(root),real=await fs.realpath(root);
 await outsideGit(real);
 const dirs={objects:path.join(real,'objects'),records:path.join(real,'records'),receipts:path.join(real,'receipts'),intents:path.join(real,'intents')};
 const identities={};for(const [k,p] of Object.entries(dirs))identities[k]=await privateDir(p,true);
 let busy=false;
 async function check(){
  const s=await privateDir(real);
  if(s.dev!==original.dev||s.ino!==original.ino)fail('changed_intake_directory');
  await outsideGit(real);
  for(const [k,p] of Object.entries(dirs)){const a=await privateDir(p),b=identities[k];if(a.dev!==b.dev||a.ino!==b.ino)fail('changed_intake_directory');}
 }
 async function serial(fn){if(busy)fail('intake_busy');busy=true;try{await check();return await fn();}finally{busy=false;}}
 async function readJson(dir,name){const bytes=await readFile(path.join(dir,name),MAX_RECORD,{privateOnly:true});try{return parse(bytes);}finally{bytes.fill(0);}}
 async function record(recordId){
  id(recordId);const r=await readJson(dirs.records,recordId+'.json');
  if(!exact(r,['schema','recordId','objectId','sizeBytes','formatHint','metadata','status'])||
     r.schema!=='camarodiag-private-intake-v1'||r.recordId!==recordId||r.status!=='awaiting_review'||
     !Number.isSafeInteger(r.sizeBytes)||r.sizeBytes<1||r.sizeBytes>MAX)fail('invalid_intake_record');
  id(r.objectId);const m=metadata(r.metadata);
  if(sha(JSON.stringify({objectId:r.objectId,metadata:m}))!==recordId)fail('invalid_intake_record');
  return r;
 }
 async function receipt(recordId){
  const r=await readJson(dirs.receipts,id(recordId)+'.json').catch(e=>{if(e.code==='ENOENT')return null;throw e;});
  if(r&&(!exact(r,['schema','recordId','jobId','reviewDigest'])||r.schema!=='camarodiag-intake-receipt-v1'||r.recordId!==recordId||
    !/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(r.jobId)||!HEX.test(r.reviewDigest)))fail('invalid_intake_receipt');
  return r;
 }
 async function intent(recordId){
  const r=await readJson(dirs.intents,id(recordId)+'.json').catch(e=>{if(e.code==='ENOENT')return null;throw e;});
  if(r&&(!exact(r,['schema','recordId','jobId','reviewDigest','changeDigest'])||r.schema!=='camarodiag-intake-intent-v1'||r.recordId!==recordId||
    !/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(r.jobId)||!HEX.test(r.reviewDigest)||!HEX.test(r.changeDigest)))fail('invalid_intake_intent');
  return r;
 }
 async function state(recordId){return (await receipt(recordId))?'submitted_for_publication':(await intent(recordId))?'submission_prepared':'awaiting_review';}
 async function admit(bytes,input){
   const m=metadata(input);
   if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX)fail('invalid_intake_file');
   const objectId=sha(bytes),recordId=sha(JSON.stringify({objectId,metadata:m}));
   const r={schema:'camarodiag-private-intake-v1',recordId,objectId,sizeBytes:bytes.length,formatHint:classify(bytes),metadata:m,status:'awaiting_review'};
   const existing=await fs.lstat(path.join(dirs.records,recordId+'.json')).catch(e=>{if(e.code==='ENOENT')return null;throw e;});
   if(!existing&&(await fs.readdir(dirs.records)).filter(n=>/^[a-f0-9]{64}\.json$/.test(n)).length>=MAX_ITEMS)fail('intake_capacity');
   const objectCreated=await createOnce(dirs.objects,objectId+'.bin',bytes);
   const recordCreated=await createOnce(dirs.records,recordId+'.json',Buffer.from(JSON.stringify(r)));
   return {recordId,formatHint:r.formatHint,sizeBytes:r.sizeBytes,duplicateObject:!objectCreated,duplicateRecord:!recordCreated,status:await state(recordId)};
 }
 return Object.freeze({
  importFile(file,input){return serial(async()=>{
   metadata(input);const bytes=await readFile(file,MAX);
   try{return await admit(bytes,input);}finally{bytes.fill(0);}
  });},
  importBytes(bytes,input){return serial(async()=>{
   if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX)fail('invalid_intake_file');
   const copy=Buffer.from(bytes);
   try{return await admit(copy,input);}finally{copy.fill(0);}
  });},
  inspect(recordId){return serial(async()=>({...await record(recordId),publication:await receipt(recordId),intent:await intent(recordId)}));},
  list({offset=0,limit=50}={}){return serial(async()=>{
   if(!Number.isInteger(offset)||offset<0||offset>MAX_ITEMS||!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_intake_page');
   const names=(await fs.readdir(dirs.records)).filter(n=>/^[a-f0-9]{64}\.json$/.test(n)).sort();
   if(names.length>MAX_ITEMS)fail('intake_capacity');
   const items=[];for(const name of names.slice(offset,offset+limit)){
    const r=await record(name.slice(0,-5));items.push({recordId:r.recordId,sizeBytes:r.sizeBytes,formatHint:r.formatHint,kindHint:r.metadata.kindHint,status:await state(r.recordId)});
   }
   return {items,nextOffset:offset+items.length<names.length?offset+items.length:null};
  });},
  withBytes(recordId,consume){return serial(async()=>{
   if(typeof consume!=='function')fail('invalid_intake_consumer');
   const r=await record(recordId),bytes=await readFile(path.join(dirs.objects,r.objectId+'.bin'),MAX,{privateOnly:true});
   try{if(bytes.length!==r.sizeBytes||sha(bytes)!==r.objectId)fail('intake_integrity_failed');return await consume(bytes,structuredClone(r),await receipt(recordId),await intent(recordId));}
   finally{bytes.fill(0);}
  });},
  prepareSubmission(recordId,{jobId,reviewDigest,changeDigest}){return serial(async()=>{
   await record(recordId);
   if(typeof jobId!=='string'||! /^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(jobId)||
      typeof reviewDigest!=='string'||!HEX.test(reviewDigest)||typeof changeDigest!=='string'||!HEX.test(changeDigest))fail('invalid_intake_intent');
   const r={schema:'camarodiag-intake-intent-v1',recordId,jobId,reviewDigest,changeDigest};
   await createOnce(dirs.intents,recordId+'.json',Buffer.from(JSON.stringify(r)));return r;
  });},
  markSubmitted(recordId,{jobId,reviewDigest}){return serial(async()=>{
   await record(recordId);
   if(typeof jobId!=='string'||! /^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(jobId)||!HEX.test(reviewDigest))fail('invalid_intake_receipt');
   const prepared=await intent(recordId),old=await receipt(recordId);
   if(!old&&(!prepared||prepared.jobId!==jobId||prepared.reviewDigest!==reviewDigest))fail('intake_intent_required');
   const r={schema:'camarodiag-intake-receipt-v1',recordId,jobId,reviewDigest};
   await createOnce(dirs.receipts,recordId+'.json',Buffer.from(JSON.stringify(r)));return r;
  });}
 });
}
module.exports={openPrivateIntake,readFile,classify,MAX};
