"use strict";
// Trusted reviewer-host only. Verify explicitly provisioned documentary
// files against a signed attestation. Never search user files or fetch URLs.
const fs=require('node:fs/promises'),path=require('node:path');
const {constants}=require('node:fs');
const {createHash}=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const MAX_DOCUMENT=32*1024*1024,MAX_TOTAL=128*1024*1024;
const SHA=/^[a-f0-9]{64}$/;
const ID=/^[A-Za-z0-9][A-Za-z0-9 ._+/-]{0,95}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
function documentFileName(sourceId){
 if(typeof sourceId!=='string'||!ID.test(sourceId))fail('invalid_documentary_source');
 return 'source-'+digest(sourceId)+'.bin';
}
async function createDocumentEvidenceVerifier(directory){
 if(typeof directory!=='string'||!path.isAbsolute(directory))fail('invalid_documentary_directory');
 const original=await fs.lstat(directory);
 if(!original.isDirectory()||original.isSymbolicLink()||(process.platform!=='win32'&&(original.mode&0o077)!==0))fail('invalid_documentary_directory');
 const root=await fs.realpath(directory);
 for(let d=root;;d=path.dirname(d)){
  if(await fs.lstat(path.join(d,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;}))fail('documentary_directory_must_be_outside_git');
  if(path.dirname(d)===d)break;
 }
 return async function verifyDocuments(evidence,{signal}={}){
  signal?.throwIfAborted();
  const current=await fs.lstat(root);
  if(!current.isDirectory()||current.isSymbolicLink()||current.dev!==original.dev||current.ino!==original.ino||
     (process.platform!=='win32'&&(current.mode&0o077)!==0))fail('invalid_documentary_directory');
  if(!Array.isArray(evidence)||evidence.length<1||evidence.length>8)fail('invalid_documentary_evidence');
  const seen=new Set(),rows=[];
  let total=0;
  // Validate the entire packet before touching any document.
  for(const e of evidence){
   if(!e||Object.getPrototypeOf(e)!==Object.prototype||Object.keys(e).sort().join(',')!=='catalogueDigest,documentDigest,sourceId'||
      typeof e.documentDigest!=='string'||!SHA.test(e.documentDigest)||typeof e.catalogueDigest!=='string'||!SHA.test(e.catalogueDigest)||
      seen.has(e.sourceId))fail('invalid_documentary_evidence');
   documentFileName(e.sourceId);seen.add(e.sourceId);
  }
  for(const e of evidence){
   signal?.throwIfAborted();
   const file=path.join(root,documentFileName(e.sourceId));
   const before=await fs.lstat(file).catch(err=>{if(err.code==='ENOENT')return null;throw err;});
   if(!before){rows.push({sourceId:e.sourceId,status:'missing_document'});continue;}
   if(!before.isFile()||before.isSymbolicLink()||before.nlink!==1||(process.platform!=='win32'&&(before.mode&0o077)!==0))fail('invalid_documentary_file');
   if(before.size<1||before.size>MAX_DOCUMENT||total+before.size>MAX_TOTAL)fail('documentary_evidence_budget');
   const h=await fs.open(file,constants.O_RDONLY|(constants.O_NOFOLLOW??0));
   const buf=Buffer.alloc(64*1024);
   try{
    const st=await h.stat();
    if(!st.isFile()||st.nlink!==1||st.dev!==before.dev||st.ino!==before.ino||st.size!==before.size||
       (process.platform!=='win32'&&(st.mode&0o077)!==0))fail('changed_documentary_file');
    const hash=createHash('sha256');let n=0;
    while(n<st.size){
     signal?.throwIfAborted();
     const {bytesRead}=await h.read(buf,0,Math.min(buf.length,st.size-n),n);
     if(!bytesRead)fail('changed_documentary_file');
     hash.update(buf.subarray(0,bytesRead));n+=bytesRead;
    }
    const last=await h.stat();
    if(last.size!==st.size||last.mtimeMs!==st.mtimeMs||last.ctimeMs!==st.ctimeMs||last.nlink!==1||
       (await h.read(buf,0,1,n)).bytesRead)fail('changed_documentary_file');
    total+=n;
    rows.push({sourceId:e.sourceId,status:hash.digest('hex')===e.documentDigest?'digest_matched':'digest_mismatch'});
   }finally{buf.fill(0);await h.close();}
  }
  signal?.throwIfAborted();
  return {schema:'camarodiag-documentary-file-check-v1',rows,allMatched:rows.every(r=>r.status==='digest_matched'),
   semanticReviewVerified:false,rightsVerified:false,publicationAuthorized:false};
 };
}
module.exports={documentFileName,createDocumentEvidenceVerifier};
