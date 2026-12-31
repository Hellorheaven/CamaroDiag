"use strict";
// Local trusted-host adapter for dossiers signed by an independent reviewer.
// No network lookup, user path, credentials or private key in the provider.
const fs=require('node:fs/promises'),path=require('node:path');
const {constants}=require('node:fs');
const {randomUUID}=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const BINDING=/^asset-ref\.[a-f0-9]{64}$/;
const MAX=1024*1024;
const fail=code=>{throw Object.assign(Error(code),{code});};
function reviewFileName(target){
 const a=target?.referenceBindingId,b=target?.candidateBindingId;
 if(typeof a!=='string'||typeof b!=='string'||!BINDING.test(a)||!BINDING.test(b)||a===b)fail('invalid_table_review');
 return 'review-'+digest([a,b].sort())+'.json';
}
async function privateDirectory(directory){
 if(typeof directory!=='string'||!path.isAbsolute(directory))fail('invalid_review_directory');
 const stat=await fs.lstat(directory);
 if(!stat.isDirectory()||stat.isSymbolicLink()||(process.platform!=='win32'&&(stat.mode&0o077)!==0))fail('invalid_review_directory');
 const root=await fs.realpath(directory);
 for(let dir=root;;dir=path.dirname(dir)){
  const git=await fs.lstat(path.join(dir,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;});
  if(git)fail('review_directory_must_be_outside_git');
  if(path.dirname(dir)===dir)break;
 }
 return root;
}
async function createDirectoryReviewProvider(directory){
 const root=await privateDirectory(directory);
 return async function resolveReview(target,{signal}={}){
  signal?.throwIfAborted();
  const file=path.join(root,reviewFileName(target));
  let h;
  try{
   // Reject links even on platforms without O_NOFOLLOW; production POSIX
   // deployments also receive the open-time O_NOFOLLOW check.
   const before=await fs.lstat(file).catch(e=>{if(e.code==='ENOENT')return null;throw e;});
   if(!before)return null;
   if(!before.isFile()||before.isSymbolicLink()||before.nlink!==1||(process.platform!=='win32'&&(before.mode&0o077)!==0))fail('invalid_review_file');
   h=await fs.open(file,constants.O_RDONLY|(constants.O_NOFOLLOW??0));
   const st=await h.stat();
   if(!st.isFile()||st.nlink!==1||st.size<1||st.size>MAX||st.dev!==before.dev||st.ino!==before.ino||
      (process.platform!=='win32'&&(st.mode&0o077)!==0))fail('invalid_review_file');
   const bytes=Buffer.alloc(st.size);
   try{
    let n=0;
    while(n<bytes.length){
     signal?.throwIfAborted();
     const r=await h.read(bytes,n,bytes.length-n,n);if(!r.bytesRead)fail('changed_review_file');n+=r.bytesRead;
    }
    const last=await h.stat();
    if(last.size!==st.size||last.mtimeMs!==st.mtimeMs||(await h.read(Buffer.alloc(1),0,1,n)).bytesRead)fail('changed_review_file');
    signal?.throwIfAborted();
    try{return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));}
    catch{fail('invalid_review_file');}
   }finally{bytes.fill(0);}
  }finally{await h?.close();}
 };
}
async function createDirectoryDossierSink(directory){
 const root=await privateDirectory(directory);
 return async function deliverDossier(dossier,{signal}={}){
  signal?.throwIfAborted();
  if(dossier?.schema!=='camarodiag-documentary-dossier-v1'||dossier.publicationAuthorized!==false||
     dossier.executionAuthorized!==false||dossier.documentaryDefinitionsVerified!==false||dossier.independentReviewRequired!==true)
   fail('invalid_documentary_dossier');
  const name=reviewFileName(dossier.target).replace(/^review-/,'draft-');
  const file=path.join(root,name),temp=path.join(root,'.draft-'+randomUUID());
  const bytes=Buffer.from(JSON.stringify(dossier),'utf8');
  if(bytes.length>MAX){bytes.fill(0);fail('documentary_dossier_too_large');}
  let h;
  try{
   h=await fs.open(temp,'wx',0o600);
   await h.writeFile(bytes);await h.sync();await h.close();h=null;
   signal?.throwIfAborted();
   // Atomic replacement never writes through an existing link.
   await fs.rename(temp,file);
   if(process.platform!=='win32'){
    const dir=await fs.open(root,'r');
    try{await dir.sync();}finally{await dir.close();}
   }
  }finally{bytes.fill(0);await h?.close().catch(()=>{});await fs.unlink(temp).catch(()=>{});}
 };
}
module.exports={reviewFileName,createDirectoryReviewProvider,createDirectoryDossierSink};
