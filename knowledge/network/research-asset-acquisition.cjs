"use strict";
// Explicit maintainer-only acquisition from an existing local Git checkout.
// No remote download, Git checkout, execution, or approval of binary semantics.
const {execFile}=require('node:child_process');
const {promisify}=require('node:util');
const {createHash}=require('node:crypto');
const path=require('node:path');
const {parseAssetSourceIndex}=require('./research-asset-references.cjs');
const run=promisify(execFile),HEX=/^[a-f0-9]{40}$/,MAX=64*1024*1024;
const fail=code=>{throw Object.assign(Error(code),{code});};
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
function gitBlobHash(bytes){
 if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX)fail('invalid_source_blob');
 return createHash('sha1').update('blob '+bytes.length+'\0').update(bytes).digest('hex');
}
function sourceLocator(l){return 'git:'+l.repository+'@'+l.treeSha+':'+l.path;}
async function acquireIndexedAsset({store,indexRecordId,selection,repositoryDirectory,signal}){
 if(typeof store?.withBytes!=='function'||typeof store.importBytes!=='function'||
    !/^[a-f0-9]{64}$/.test(indexRecordId??'')||!path.isAbsolute(repositoryDirectory??'')||
    !exact(selection,['gitBlobSha','repository','ref','path','permissionToCopy'])||
    !HEX.test(selection.gitBlobSha??'')||selection.permissionToCopy!==true)fail('invalid_source_selection');
 signal?.throwIfAborted();
 const selected=await store.withBytes(indexRecordId,bytes=>{
  const parsed=parseAssetSourceIndex(new TextDecoder('utf-8',{fatal:true}).decode(bytes));
  const rows=parsed.rows.filter(r=>r.gitBlobSha===selection.gitBlobSha);
  if(rows.length!==1||rows[0].status!=='awaiting_review')fail('ambiguous_source_blob');
  const row=rows[0];
  const loc=row.locations.filter(l=>l.repository===selection.repository&&l.ref===selection.ref&&l.path===selection.path);
  if(loc.length!==1)fail('invalid_source_selection');
  return {location:loc[0],sizeBytes:row.sizeBytes};
 });
 const l=selected.location;
 const sourceRef=sourceLocator(l);
 if(sourceRef.length>512)fail('source_locator_too_long');
 const env={PATH:process.env.PATH,SystemRoot:process.env.SystemRoot,HOME:process.env.HOME,
  GIT_CONFIG_NOSYSTEM:'1',GIT_CONFIG_GLOBAL:process.platform==='win32'?'NUL':'/dev/null',
  GIT_NO_REPLACE_OBJECTS:'1',GIT_NO_LAZY_FETCH:'1',GIT_TERMINAL_PROMPT:'0'};
 async function git(args,maxBuffer=65536){
  signal?.throwIfAborted();
  try{return (await run('git',['--no-replace-objects','-C',repositoryDirectory,...args],
   {encoding:'buffer',maxBuffer,timeout:30000,env,signal,windowsHide:true})).stdout;}
  catch(e){signal?.throwIfAborted();fail('source_git_object_unavailable');}
 }
 // Local origin is a provenance consistency check, not a rights attestation.
 const origin=(await git(['config','--local','--get','remote.origin.url'])).toString('utf8').trim();
 const allowed=['https://github.com/'+l.repository,'git@github.com:'+l.repository,'ssh://git@github.com/'+l.repository];
 if(!allowed.some(s=>origin.toLowerCase()===s.toLowerCase()||origin.toLowerCase()===(s+'.git').toLowerCase()))fail('source_repository_mismatch');
 const entry=await git(['ls-tree','-z',l.treeSha,'--',':(literal)'+l.path]);
 let bytes;
 try{
  const header='100644 blob '+selection.gitBlobSha+'\t'+l.path+'\0';
  if(!entry.equals(Buffer.from(header)))fail('source_tree_mismatch');
  const size=(await git(['cat-file','-s',selection.gitBlobSha])).toString('ascii').trim();
  if(size!==String(selected.sizeBytes))fail('source_size_mismatch');
  bytes=await git(['cat-file','blob',selection.gitBlobSha],selected.sizeBytes+1024);
  if(bytes.length!==selected.sizeBytes||gitBlobHash(bytes)!==selection.gitBlobSha)fail('source_blob_mismatch');
  signal?.throwIfAborted();
  const admitted=await store.importBytes(bytes,{kindHint:'unknown',origin:'manual_review',sourceRef});
  return {schema:'camarodiag-private-source-acquisition-v1',recordId:admitted.recordId,sizeBytes:admitted.sizeBytes,
   duplicateObject:admitted.duplicateObject,duplicateRecord:admitted.duplicateRecord,status:'awaiting_review',
   repositoryOriginMatched:true,gitTreeMatched:true,gitBlobMatched:true,redistributionAuthorized:false,
   applicabilityVerified:false,executionAuthorized:false,publicationAuthorized:false};
 }finally{entry.fill(0);bytes?.fill(0);}
}
module.exports={acquireIndexedAsset,gitBlobHash,sourceLocator};
