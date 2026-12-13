"use strict";
// Main-only trusted host. Archive generated candidates, not a signed corpus.
// Existing queue key and repo token are read only from protected environment.
const fs=require('node:fs/promises'),path=require('node:path');
const {spawnSync}=require('node:child_process');
const {keyBytes}=require('./queue-envelope-codec.cjs');
const {createResearchQuarantineStore}=require('./github-asset-store.cjs');
const {archiveResearch,recoverResearchReceipt}=require('./migrate-research-quarantine.cjs');
const {readFile}=require('./private-research-intake.cjs');
const {buildDrafts:legacyDrafts}=require('./legacy-help-import.cjs');
const MAX=64*1024*1024;
const names=['legacy-help.json','legacy-help-review.json','application-help-review.json'];
async function archive(directory,revision){
 if(!path.isAbsolute(directory)||! /^[a-f0-9]{40}$/.test(revision)||await fs.realpath(directory)!==directory)throw Error('invalid_help_archive');
 const st=await fs.lstat(directory);if(!st.isDirectory()||(st.mode&0o077)!==0)throw Error('invalid_help_archive');
 for(let p=directory;;p=path.dirname(p)){
  if(await fs.lstat(path.join(p,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;}))throw Error('invalid_help_archive');
  if(p===path.dirname(p))break;
 }
 // Validate all source files are private and refer to the same revision.
 for(const name of names){
  const bytes=await readFile(path.join(directory,name),16*1024*1024,{privateOnly:true});
  try{
   const row=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));
   if(name==='legacy-help.json'){if(row.source_revision!==revision)throw Error('invalid_help_revision');legacyDrafts(row);}
   else if(row.sourceRevision!==revision||row.independentReviewRequired!==true||row.executionAuthorized!==false||
     row.publicationAuthorized!==false||!Array.isArray(row.batches)||row.batches.some(b=>b.assessment!==undefined))throw Error('invalid_help_review');
  }finally{bytes.fill(0);}
 }
 const result=spawnSync('tar',['--sort=name','--mtime=@0','--owner=0','--group=0','--numeric-owner','--format=ustar','-czf','-','-C',directory,...names],
  {maxBuffer:MAX,stdio:['ignore','pipe','pipe']});
 if(result.status!==0||result.error||!result.stdout?.length)throw Error('invalid_help_archive');
 return result.stdout;
}
async function main(){
 const [dir,revision]=process.argv.slice(2);
 if(process.argv.length!==4||process.env.GITHUB_ACTIONS==='true'&&process.env.GITHUB_REF!=='refs/heads/main')throw Error('trusted_main_required');
 const bytes=await archive(dir,revision);let key;
 try{
  key=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);
  const storage=createResearchQuarantineStore({token:process.env.KNOWLEDGE_REPO_TOKEN});
  const result=await archiveResearch(bytes,key,storage,{snapshot:revision});
  const recovered=await recoverResearchReceipt(key,storage,{snapshot:revision});
  require('node:assert/strict').deepEqual(recovered,result);
  console.log(JSON.stringify(result));
 }finally{bytes.fill(0);key?.fill(0);}
}
if(require.main===module)main().catch(()=>{console.error('Encrypted help transfer not verified. No production publication performed.');process.exitCode=1;});
module.exports={archive};
