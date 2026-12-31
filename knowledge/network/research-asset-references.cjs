"use strict";
// Index metadata only: no downloads or binary identity claims.
const {digest}=require('./ecu-reference.cjs');
const HEX=/^[a-f0-9]{40}$/,REPO=/^[A-Za-z0-9_.-]{1,100}\/[A-Za-z0-9_.-]{1,100}$/;
const EXT=new Set(['bin','hex','ini','msq','xdf']);
const KIND=new Set(['binary_image_unclassified','firmware_candidate','configuration_definition','aftermarket_calibration','calibration_definition']);
const fail=code=>{throw Object.assign(Error(code),{code});};
const safe=(s,max)=>typeof s==='string'&&s.trim().length>0&&s.length<=max&&!/[\p{C}\p{Zl}\p{Zp}]/u.test(s);
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
function parseAssetSourceIndex(text){
 let input;try{input=JSON.parse(text);}catch{fail('invalid_asset_source_index');}
 if(input?.schema!=='camarodiag-unreviewed-asset-source-index-v1'||input.state!=='reference_only'||input.publicationAuthorized!==false||
    !Array.isArray(input.records)||input.records.length>10000||!Array.isArray(input.sources)||input.sources.length>128)fail('invalid_asset_source_index');
 const sources=new Map();
 for(const s of input.sources){
  if(!REPO.test(s?.repository??'')||!safe(s.branch,200)||!HEX.test(s.treeSha??'')||!safe(s.rights,512)||!safe(s.category,200))fail('invalid_asset_source_index');
  const key=s.repository+'\0'+s.branch;if(sources.has(key))fail('invalid_asset_source_index');
  sources.set(key,{repository:s.repository,ref:s.branch,treeSha:s.treeSha,rightsClaim:s.rights,category:s.category});
 }
 const rows=[],groups=new Map();let invalid=0,duplicates=0;
 for(const r of input.records){
  if(!exact(r,['gitBlobSha','sizeBytes','extension','kind','locations','status','downloaded','redistributionAuthorized','compatibilityConfirmed'])||
     !HEX.test(r.gitBlobSha??'')||!Number.isSafeInteger(r.sizeBytes)||r.sizeBytes<1||r.sizeBytes>64*1024*1024||
     !EXT.has(r.extension)||!KIND.has(r.kind)||r.status!=='unreviewed_reference'||r.downloaded!==false||r.redistributionAuthorized!==false||
     r.compatibilityConfirmed!==false||!Array.isArray(r.locations)||r.locations.length<1||r.locations.length>128){invalid++;continue;}
  const locs=[];
  for(const l of r.locations){
   if(!exact(l,['repository','ref','path'])||!REPO.test(l.repository)||!safe(l.ref,200)||!safe(l.path,1024)||l.path.includes('\\')||
      l.path.split('/').some(x=>!x||x==='.'||x==='..')||!l.path.toLowerCase().endsWith('.'+r.extension))continue;
   const source=sources.get(l.repository+'\0'+l.ref);if(!source)continue;
   locs.push({...l,treeSha:source.treeSha,rightsClaim:source.rightsClaim,category:source.category});
  }
  if(locs.length!==r.locations.length){invalid++;continue;}
  const key=JSON.stringify([r.gitBlobSha,r.extension,r.sizeBytes]),old=groups.get(key);
  const normalized={gitBlobSha:r.gitBlobSha,extension:r.extension,sizeBytes:r.sizeBytes,assetKind:r.kind,
   locations:[...new Map(locs.map(x=>[digest(x),x])).values()].sort((a,b)=>digest(a).localeCompare(digest(b),'en'))};
  if(old){
   const sameKind=[old.candidate,...old.alternatives].find(x=>x.assetKind===normalized.assetKind);
   if(sameKind){
    const unique=new Map([...sameKind.locations,...normalized.locations].map(x=>[digest(x),x]));
    if(unique.size>128)fail('research_candidate_budget');
    if(unique.size===sameKind.locations.length)duplicates++;
    sameKind.locations=[...unique.values()].sort((a,b)=>digest(a).localeCompare(digest(b),'en'));
   }else{
    if(old.alternatives.length>=16)fail('research_candidate_budget');old.alternatives.push(normalized);
   }
  }else groups.set(key,{candidate:normalized,alternatives:[]});
 }
 for(const {candidate,alternatives} of groups.values())rows.push({...candidate,alternatives,status:alternatives.length?'conflicting_candidates':'awaiting_review',
  downloaded:false,redistributionAuthorized:false,applicabilityVerified:false,executionAuthorized:false});
 rows.sort((a,b)=>a.gitBlobSha.localeCompare(b.gitBlobSha,'en')||a.extension.localeCompare(b.extension,'en')||a.sizeBytes-b.sizeBytes);
 return {kind:'asset_reference_candidates',rows,invalidCount:invalid,duplicateCount:duplicates,conflictCount:rows.filter(r=>r.alternatives.length).length};
}
module.exports={parseAssetSourceIndex};
