"use strict";
// Main-only trusted host. Archive generated candidates, not a signed corpus.
// Existing queue key and repo token are read only from protected environment.
const fs=require('node:fs/promises'),path=require('node:path');
const {execFileSync}=require('node:child_process');
const {gzipSync}=require('node:zlib');
const {digest}=require('./publication-engine.cjs');
const {buildDrafts:applicationDrafts}=require('./application-help-import.cjs');
const {keyBytes}=require('./queue-envelope-codec.cjs');
const {createResearchQuarantineStore}=require('./github-asset-store.cjs');
const {archiveResearch,recoverResearchReceipt}=require('./migrate-research-quarantine.cjs');
const {readFile}=require('./private-research-intake.cjs');
const {buildDrafts:legacyDrafts}=require('./legacy-help-import.cjs');
const MAX=64*1024*1024;
const names=['legacy-help.json','legacy-help-review.json','application-help-review.json'];
// Minimal deterministic USTAR for exactly three known ASCII names.
// No symlinks, directory traversal, filesystem metadata or arbitrary paths.
function pack(rows){
 const parts=[];let total=1024;
 try{
  for(const name of names.slice().sort()){
   const bytes=Buffer.from(JSON.stringify(rows[name]));
   const pad=(512-bytes.length%512)%512,header=Buffer.alloc(512);
   total+=512+bytes.length+pad;if(total>MAX){bytes.fill(0);throw Error('invalid_help_archive');}
   const oct=(n,len)=>n.toString(8).padStart(len-1,'0')+'\0';
   header.write(name,0,100,'ascii');header.write(oct(0o600,8),100,'ascii');
   header.write(oct(0,8),108,'ascii');header.write(oct(0,8),116,'ascii');
   header.write(oct(bytes.length,12),124,'ascii');header.write(oct(0,12),136,'ascii');
   header.fill(32,148,156);header[156]=48;header.write('ustar\0',257,'ascii');header.write('00',263,'ascii');
   const checksum=header.reduce((sum,value)=>sum+value,0);
   header.write(checksum.toString(8).padStart(6,'0')+'\0 ',148,'ascii');
   parts.push(header,bytes,Buffer.alloc(pad));
  }
  parts.push(Buffer.alloc(1024));const tar=Buffer.concat(parts,total);
  try{return gzipSync(tar,{level:9});}finally{tar.fill(0);}
 }finally{parts.forEach(x=>x.fill(0));}
}
function sealCandidates(inputs,revision,application){
 const raw=inputs['legacy-help.json'],candidate=inputs['legacy-help-review.json'];
 if(raw?.source_revision!==revision||!candidate||candidate.sourceRevision!==revision||
    application?.sourceRevision!==revision)throw Error('invalid_help_revision');
 const legacy=legacyDrafts(raw);
 // Do not copy private intake receipts or allow a draft to change the extracted
 // data. Reconstruct the archives from exactly the source-derived records.
 const {intake,...provided}=candidate;
 if(digest(provided)!==digest(legacy)||
    digest(inputs['application-help-review.json'])!==digest(application))throw Error('invalid_help_review');
 return pack({'legacy-help.json':raw,'legacy-help-review.json':legacy,'application-help-review.json':application});
}
async function archive(directory,revision){
 if(!path.isAbsolute(directory)||! /^[a-f0-9]{40}$/.test(revision)||await fs.realpath(directory)!==directory)throw Error('invalid_help_archive');
 const st=await fs.lstat(directory);if(!st.isDirectory()||(st.mode&0o077)!==0)throw Error('invalid_help_archive');
 for(let p=directory;;p=path.dirname(p)){
  if(await fs.lstat(path.join(p,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;}))throw Error('invalid_help_archive');
  if(p===path.dirname(p))break;
 }
 // Read validated bytes once. Do not archive arbitrary files from the
 // working directory or re-read mutable input after verification.
 const inputs={};
 for(const name of names){
  const bytes=await readFile(path.join(directory,name),16*1024*1024,{privateOnly:true});
  try{inputs[name]=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));}
  finally{bytes.fill(0);}
 }
 return sealCandidates(inputs,revision,applicationAtRevision(revision));
}
function applicationAtRevision(revision){
 if(!/^[a-f0-9]{40}$/.test(revision??''))throw Error('invalid_help_revision');
 const read=p=>execFileSync('git',['show',revision+':'+p],{encoding:'utf8',maxBuffer:4*1024*1024});
 return applicationDrafts({revision,english:read('app/src/main/res/values/strings.xml'),
  french:read('app/src/main/res/values-fr/strings.xml'),
  mapping:read('app/src/main/java/com/camarodiag/gen5/knowledge/KnowledgeApplicationHelp.kt')});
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
module.exports={archive,sealCandidates,applicationAtRevision};
