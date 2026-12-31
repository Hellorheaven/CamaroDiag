"use strict";
// Trusted POSIX maintenance host. No extraction into a checkout, no automatic
// approval, publication, or execution. Only the exact three archive members
// produced by the legacy help migration are accepted.
const z=require('node:zlib');
const {digest}=require('./publication-engine.cjs');
const {sealCandidates,applicationAtRevision}=require('./archive-legacy-help.cjs');
const {openPrivateIntake}=require('./private-research-intake.cjs');
const {keyBytes}=require('./queue-envelope-codec.cjs');
const {createResearchQuarantineStore}=require('./github-asset-store.cjs');
const {recoverResearchReceipt,restoreResearch}=require('./migrate-research-quarantine.cjs');
const MAX=64*1024*1024,MAX_MEMBER=16*1024*1024;
const names=['application-help-review.json','legacy-help-review.json','legacy-help.json'];
const fail=()=>{throw Error('invalid_legacy_help_archive');};
function unpack(bytes){
 if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX)fail();
 let tar;
 try{
  tar=z.gunzipSync(bytes,{maxOutputLength:MAX});
  const result={};let offset=0;
  const octal=b=>{
   const s=b.toString('ascii').replace(/\0.*$/s,'').trim();
   if(!/^[0-7]+$/.test(s))fail();const n=parseInt(s,8);
   if(!Number.isSafeInteger(n))fail();return n;
  };
  for(const name of names){
   if(offset+512>tar.length)fail();
   const h=tar.subarray(offset,offset+512),start=offset+512;
   const actual=h.subarray(0,100).toString('ascii').split('\0')[0];
   if(actual!==name||h[156]!==48||h.subarray(257,263).toString('ascii')!=='ustar\0'||
      h.subarray(345,500).some(x=>x!==0))fail();
   let sum=0;for(let i=0;i<512;i++)sum+=i>=148&&i<156?32:h[i];
   if(sum!==octal(h.subarray(148,156)))fail();
   const size=octal(h.subarray(124,136)),end=start+size,padded=start+Math.ceil(size/512)*512;
   if(size<1||size>MAX_MEMBER||padded>tar.length||tar.subarray(end,padded).some(x=>x!==0))fail();
   result[name]=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(tar.subarray(start,end)));
   offset=padded;
  }
  if(tar.length-offset!==1024||tar.subarray(offset).some(x=>x!==0))fail();
  return result;
 }finally{tar?.fill(0);}
}
async function restoreBatches(store,bytes,revision,application){
 if(typeof store?.importBytes!=='function'||!/^[a-f0-9]{40}$/.test(revision??''))fail();
 const rows=unpack(bytes);
 // Re-run the exact same source/draft checks. Compare the canonical uncompressed
 // tar rather than gzip bytes (compression can differ between runtimes).
 const canonical=sealCandidates(rows,revision,application);
 let before,after;
 try{
  before=z.gunzipSync(bytes,{maxOutputLength:MAX});
  after=z.gunzipSync(canonical,{maxOutputLength:MAX});
  if(!before.equals(after))fail();
 }finally{canonical.fill(0);before?.fill(0);after?.fill(0);}
 const plan=[];
 for(const [kind,name] of [['dtc','legacy-help-review.json'],['documentation','application-help-review.json']]){
  for(const batch of rows[name].batches){
   const payload={schema:'camarodiag-legacy-help-review-batch-v1',sourceRevision:revision,
    independentReviewRequired:true,publicationAuthorized:false,executionAuthorized:false,draft:batch};
   const encoded=Buffer.from(JSON.stringify(payload));
   if(encoded.length>768*1024){encoded.fill(0);fail();}
   plan.push({kind,encoded,count:batch.entries.length,draftDigest:digest(batch)});
  }
 }
 // Validate every member and batch before any intake write. The private store
 // is content-addressed, so retry after partial I/O failure is safe.
 const records=[];
 try{
  for(const p of plan){
   const result=await store.importBytes(p.encoded,{kindHint:p.kind,origin:'manual_review',
    sourceRef:'https://github.com/Hellorheaven/CamaroDiag/tree/'+revision});
   records.push({recordId:result.recordId,count:p.count,draftDigest:p.draftDigest});
  }
  return {status:'awaiting_independent_review',sourceRevision:revision,
   batches:records,records:records.reduce((n,r)=>n+r.count,0),publicationAuthorized:false};
 }finally{plan.forEach(p=>p.encoded.fill(0));}
}
async function main(){
 const [revision]=process.argv.slice(2);
 if(process.argv.length!==3||! /^[a-f0-9]{40}$/.test(revision??''))fail();
 const store=await openPrivateIntake(process.env.KNOWLEDGE_INTAKE_DIR);
 const application=applicationAtRevision(revision);
 const key=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);let bytes;
 try{
  const storage=createResearchQuarantineStore({token:process.env.KNOWLEDGE_REPO_TOKEN});
  const {receipt}=await recoverResearchReceipt(key,storage,{snapshot:revision});
  bytes=await restoreResearch(receipt,key,storage);
  const result=await restoreBatches(store,bytes,revision,application);
  // Print only aggregate results. Record IDs stay private in the intake.
  console.log(JSON.stringify({status:result.status,batches:result.batches.length,
   records:result.records,publicationAuthorized:false}));
 }finally{bytes?.fill(0);key.fill(0);}
}
if(require.main===module)main().catch(()=>{console.error('Legacy help recovery failed; no publication performed.');process.exitCode=1;});
module.exports={unpack,restoreBatches};
