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
async function localGitReader(repositoryDirectory,repository,signal){
 if(typeof repositoryDirectory!=='string'||!path.isAbsolute(repositoryDirectory)||
    typeof repository!=='string'||! /^[A-Za-z0-9_.-]{1,100}\/[A-Za-z0-9_.-]{1,100}$/.test(repository))fail('invalid_source_selection');
 const env={PATH:process.env.PATH,SystemRoot:process.env.SystemRoot,HOME:process.env.HOME,
  GIT_CONFIG_NOSYSTEM:'1',GIT_CONFIG_GLOBAL:process.platform==='win32'?'NUL':'/dev/null',
  GIT_NO_REPLACE_OBJECTS:'1',GIT_NO_LAZY_FETCH:'1',GIT_ALLOW_PROTOCOL:'',GIT_TERMINAL_PROMPT:'0'};
 async function git(args,maxBuffer=65536){
  signal?.throwIfAborted();
  try{return (await run('git',['--no-replace-objects','-C',repositoryDirectory,...args],
   {encoding:'buffer',maxBuffer,timeout:30000,env,signal,windowsHide:true})).stdout;}
  catch(e){signal?.throwIfAborted();fail('source_git_object_unavailable');}
 }
 // Local origin is a provenance consistency check, not a rights attestation.
 const origin=(await git(['config','--local','--get','remote.origin.url'])).toString('utf8').trim();
 const allowed=['https://github.com/'+repository,'git@github.com:'+repository,'ssh://git@github.com/'+repository];
 if(!allowed.some(s=>origin.toLowerCase()===s.toLowerCase()||origin.toLowerCase()===(s+'.git').toLowerCase()))fail('source_repository_mismatch');
 return git;
}
function requireSelection(selection){
 if(!exact(selection,['gitBlobSha','repository','ref','path','permissionToCopy'])||
    !HEX.test(selection.gitBlobSha??'')||selection.permissionToCopy!==true||
    typeof selection.repository!=='string'||typeof selection.ref!=='string'||typeof selection.path!=='string')fail('invalid_source_selection');
}
function resolveSelection(parsed,selection){
 requireSelection(selection);
 const candidates=[];
 for(const row of parsed.rows){
  if(row.gitBlobSha!==selection.gitBlobSha)continue;
  const matching=row.locations.filter(l=>l.repository===selection.repository&&l.ref===selection.ref&&l.path===selection.path);
  if(matching.length&&row.status!=='awaiting_review')fail('ambiguous_source_blob');
  for(const location of matching)candidates.push({location,sizeBytes:row.sizeBytes,gitBlobSha:row.gitBlobSha});
 }
 if(candidates.length!==1)fail(candidates.length?'ambiguous_source_blob':'invalid_source_selection');
 return candidates[0];
}
async function loadSourceIndex(store,indexRecordId){
 if(typeof store?.withBytes!=='function'||typeof store.importBytes!=='function'||
    !/^[a-f0-9]{64}$/.test(indexRecordId??''))fail('invalid_source_selection');
 return store.withBytes(indexRecordId,bytes=>parseAssetSourceIndex(new TextDecoder('utf-8',{fatal:true}).decode(bytes)));
}
async function acquireIndexedAsset({store,indexRecordId,selection,repositoryDirectory,signal}){
 requireSelection(selection);selection=structuredClone(selection);
 signal?.throwIfAborted();
 const selected=resolveSelection(await loadSourceIndex(store,indexRecordId),selection);
 const git=await localGitReader(repositoryDirectory,selected.location.repository,signal);
 return acquireSelected(store,selected,git,signal);
}
async function acquireSelected(store,selected,git,signal){
 const l=selected.location;
 const sourceRef=sourceLocator(l);
 if(sourceRef.length>512)fail('source_locator_too_long');
 const entry=await git(['ls-tree','--full-tree','-z',l.treeSha,'--',':(literal)'+l.path]);
 let bytes;
 try{
  const header='100644 blob '+selected.gitBlobSha+'\t'+l.path+'\0';
  if(!entry.equals(Buffer.from(header)))fail('source_tree_mismatch');
  const size=(await git(['cat-file','-s',selected.gitBlobSha])).toString('ascii').trim();
  if(size!==String(selected.sizeBytes))fail('source_size_mismatch');
  bytes=await git(['cat-file','blob',selected.gitBlobSha],selected.sizeBytes+1024);
  if(bytes.length!==selected.sizeBytes||gitBlobHash(bytes)!==selected.gitBlobSha)fail('source_blob_mismatch');
  signal?.throwIfAborted();
  const admitted=await store.importBytes(bytes,{kindHint:'unknown',origin:'manual_review',sourceRef});
  return {schema:'camarodiag-private-source-acquisition-v1',recordId:admitted.recordId,sizeBytes:admitted.sizeBytes,
   duplicateObject:admitted.duplicateObject,duplicateRecord:admitted.duplicateRecord,status:'awaiting_review',
   repositoryOriginMatched:true,gitTreeMatched:true,gitBlobMatched:true,redistributionAuthorized:false,
   applicabilityVerified:false,executionAuthorized:false,publicationAuthorized:false};
 }finally{entry.fill(0);bytes?.fill(0);}
}
// Batch validates every explicit selection before the first private write,
// and resolves the source index and local checkout once. Retry remains idempotent.
async function acquireIndexedBatch({store,indexRecordId,selections,repositoryDirectory,signal}){
 if(!Array.isArray(selections)||selections.length<1||selections.length>50)fail('invalid_source_selection');
 for(const s of selections)requireSelection(s);
 selections=structuredClone(selections);
 signal?.throwIfAborted();
 const parsed=await loadSourceIndex(store,indexRecordId),resolved=selections.map(s=>resolveSelection(parsed,s));
 const repo=resolved[0].location.repository;
 if(resolved.some(r=>r.location.repository!==repo||sourceLocator(r.location).length>512)||
    new Set(resolved.map(r=>sourceLocator(r.location))).size!==resolved.length||
    resolved.reduce((n,r)=>n+r.sizeBytes,0)>256*1024*1024)fail('invalid_source_selection');
 const git=await localGitReader(repositoryDirectory,repo,signal),items=[];
 for(const [index,selected] of resolved.entries()){
  signal?.throwIfAborted();
  try{items.push({index,...await acquireSelected(store,selected,git,signal)});}
  catch(e){
   signal?.throwIfAborted();
   const allowed=['source_tree_mismatch','source_size_mismatch','source_blob_mismatch','source_git_object_unavailable'];
   items.push({index,status:'acquisition_failed',reason:allowed.includes(e?.code)?e.code:'private_admission_failed'});
  }
 }
 return {schema:'camarodiag-private-acquisition-batch-v1',items,
  acquired:items.filter(i=>i.status==='awaiting_review').length,failed:items.filter(i=>i.status==='acquisition_failed').length,
  independentReviewRequired:true,executionAuthorized:false,publicationAuthorized:false};
}
// Private reconciliation: verify bytes again, never trust an intake filename
// or a mere presence of a source locator as proof of acquired content.
async function acquisitionStatus(store,indexRecordId,{offset=0,limit=50,signal}={}){
 if(typeof store?.list!=='function'||typeof store.inspect!=='function'||typeof store.withBytes!=='function'||
    !/^[a-f0-9]{64}$/.test(indexRecordId??'')||!Number.isInteger(offset)||offset<0||offset>10000||
    !Number.isInteger(limit)||limit<1||limit>100)fail('invalid_source_selection');
 const parsed=await store.withBytes(indexRecordId,bytes=>parseAssetSourceIndex(new TextDecoder('utf-8',{fatal:true}).decode(bytes)));
 const rows=parsed.rows.map(r=>({gitBlobSha:r.gitBlobSha,extension:r.extension,sizeBytes:r.sizeBytes,
  assetKind:r.assetKind,locationCount:r.locations.length,matchedLocations:new Set(),matchedRecords:new Set(),status:r.status}));
 const byLocator=new Map();
 for(const [i,row] of parsed.rows.entries()){
  if(row.status!=='awaiting_review')continue;
  for(const loc of row.locations){
   const key=sourceLocator(loc),targets=byLocator.get(key)??[];
   targets.push(i);byLocator.set(key,targets);
  }
 }
 let cursor=0,scanned=0,checkedBytes=0,unmatchedRecords=0,integrityConflicts=0;
 const seen=new Set(),matchedObjects=new Set();
 for(;;){
  signal?.throwIfAborted();
  const page=await store.list({offset:cursor,limit:100});
  if(!Array.isArray(page?.items)||page.items.length>100)fail('invalid_intake_page');
  for(const item of page.items){
   signal?.throwIfAborted();
   if(++scanned>10000||seen.has(item.recordId))fail('intake_changed');
   seen.add(item.recordId);
   if(item.recordId===indexRecordId)continue;
   const record=await store.inspect(item.recordId);
   const locator=record.metadata?.sourceRef,targets=byLocator.get(locator);
   if(!targets?.length)continue;
   if(!Number.isSafeInteger(record.sizeBytes)||record.sizeBytes<1||record.sizeBytes>MAX)fail('invalid_intake_record');
   if((checkedBytes+=record.sizeBytes)>512*1024*1024)fail('research_acquisition_budget');
   const actual=await store.withBytes(item.recordId,(bytes,current)=>{
    if(current.metadata?.sourceRef!==locator||current.sizeBytes!==record.sizeBytes)fail('intake_changed');
    return {hash:gitBlobHash(bytes),size:bytes.length,objectId:current.objectId};
   });
   const matching=targets.filter(i=>rows[i].gitBlobSha===actual.hash&&rows[i].sizeBytes===actual.size);
   if(!matching.length){unmatchedRecords++;integrityConflicts++;continue;}
   for(const i of matching){rows[i].matchedRecords.add(item.recordId);rows[i].matchedLocations.add(locator);}
   matchedObjects.add(actual.objectId);
  }
  if(page.nextOffset===null)break;
  if(!page.items.length||page.nextOffset!==cursor+page.items.length)fail('invalid_intake_page');
  cursor=page.nextOffset;
 }
 signal?.throwIfAborted();
 const results=rows.map(({matchedLocations,matchedRecords,status,...r})=>({...r,
  acquiredLocationCount:matchedLocations.size,acquiredRecordCount:matchedRecords.size,
  status:status==='conflicting_candidates'?'classification_review_required':matchedRecords.size?'acquired_awaiting_review':'not_acquired',
  redistributionAuthorized:false,applicabilityVerified:false,executionAuthorized:false,publicationAuthorized:false}));
 const counts={indexed:results.length,acquired:results.filter(r=>r.status==='acquired_awaiting_review').length,
  missing:results.filter(r=>r.status==='not_acquired').length,conflicting:results.filter(r=>r.status==='classification_review_required').length,
  uniqueAcquiredObjects:matchedObjects.size,unmatchedRecords,integrityConflicts,invalidIndexRows:parsed.invalidCount};
 const items=results.slice(offset,offset+limit);
 return {schema:'camarodiag-private-acquisition-status-v1',counts,items,nextOffset:offset+items.length<results.length?offset+items.length:null,
  independentReviewRequired:true,executionAuthorized:false,publicationAuthorized:false};
}
// Generate a private metadata index from an immutable locally present tree.
// File extensions are hints, not binary classifications or license findings.
async function indexLocalAssets({store,repositoryDirectory,source,signal}){
 if(typeof store?.importBytes!=='function'||!exact(source,['repository','ref','treeSha','rights','category'])||
    !HEX.test(source.treeSha??'')||typeof source.ref!=='string'||!source.ref.trim()||source.ref.length>200||
    typeof source.rights!=='string'||!source.rights.trim()||source.rights.length>512||
    typeof source.category!=='string'||!source.category.trim()||source.category.length>200||
    [source.ref,source.rights,source.category].some(s=>/[\p{C}\p{Zl}\p{Zp}]/u.test(s)))fail('invalid_source_selection');
 source=structuredClone(source);
 const git=await localGitReader(repositoryDirectory,source.repository,signal);
 if((await git(['cat-file','-t',source.treeSha])).toString('ascii').trim()!=='tree')fail('source_tree_mismatch');
 const listing=await git(['ls-tree','--full-tree','-r','-l','-z',source.treeSha],16*1024*1024);
 const groups=new Map();
 let inspected=0,skipped=0,duplicateLocations=0,encoded;
 const kinds={bin:'binary_image_unclassified',hex:'binary_image_unclassified',ini:'configuration_definition',msq:'aftermarket_calibration',xdf:'calibration_definition'};
 try{
  let pos=0;
  while(pos<listing.length){
   signal?.throwIfAborted();
   const end=listing.indexOf(0,pos);
   if(end<0||++inspected>100000)fail('research_candidate_budget');
   const entry=listing.subarray(pos,end);pos=end+1;
   let line;try{line=new TextDecoder('utf-8',{fatal:true}).decode(entry);}catch{skipped++;continue;}
   const m=/^100644 blob ([a-f0-9]{40}) +([0-9]+)\t(.+)$/u.exec(line);
   if(!m){skipped++;continue;}
   const [,gitBlobSha,rawSize,filePath]=m,sizeBytes=Number(rawSize),extension=path.posix.extname(filePath).slice(1).toLowerCase();
   if(!Object.hasOwn(kinds,extension)||!Number.isSafeInteger(sizeBytes)||sizeBytes<1||sizeBytes>MAX||
      filePath.includes('\\')||/[\p{C}\p{Zl}\p{Zp}]/u.test(filePath)||filePath.split('/').some(s=>!s||s==='.'||s==='..')||
      sourceLocator({repository:source.repository,treeSha:source.treeSha,path:filePath}).length>512){skipped++;continue;}
   const loc={repository:source.repository,ref:source.ref,path:filePath},key=JSON.stringify([gitBlobSha,extension,sizeBytes]);
   const old=groups.get(key);
   if(old){if(old.locations.length>=128)fail('research_candidate_budget');old.locations.push(loc);duplicateLocations++;}
   else{
    if(groups.size>=10000)fail('research_candidate_budget');
    groups.set(key,{gitBlobSha,sizeBytes,extension,kind:kinds[extension],locations:[loc],status:'unreviewed_reference',
     downloaded:false,redistributionAuthorized:false,compatibilityConfirmed:false});
   }
  }
  if(!groups.size)fail('no_indexable_assets');
  const input={schema:'camarodiag-unreviewed-asset-source-index-v1',state:'reference_only',publicationAuthorized:false,
   sources:[{repository:source.repository,branch:source.ref,treeSha:source.treeSha,rights:source.rights,category:source.category}],
   records:[...groups.values()].sort((a,b)=>a.gitBlobSha.localeCompare(b.gitBlobSha)||a.extension.localeCompare(b.extension))};
  encoded=Buffer.from(JSON.stringify(input));
  if(encoded.length>MAX)fail('research_candidate_budget');
  // Validate exactly the generated private index before admission.
  const verified=parseAssetSourceIndex(encoded.toString('utf8'));
  if(verified.invalidCount||verified.conflictCount||verified.rows.length!==groups.size)fail('invalid_asset_source_index');
  signal?.throwIfAborted();
  const admitted=await store.importBytes(encoded,{kindHint:'unknown',origin:'manual_review',
   sourceRef:'git-index:'+source.repository+'@'+source.treeSha});
  return {schema:'camarodiag-private-source-index-result-v1',recordId:admitted.recordId,indexedObjects:groups.size,
   inspectedEntries:inspected,skippedEntries:skipped,duplicateLocations,duplicateRecord:admitted.duplicateRecord,
   redistributionAuthorized:false,applicabilityVerified:false,executionAuthorized:false,publicationAuthorized:false};
 }finally{listing.fill(0);encoded?.fill(0);}
}
// Resolve the real tree of an explicitly pinned local commit. The REST
// commit SHA and tree SHA are different Git objects.
async function resolveLocalCommitTree({repositoryDirectory,repository,commitSha,signal}){
 if(!HEX.test(commitSha??''))fail('invalid_source_selection');
 const git=await localGitReader(repositoryDirectory,repository,signal);
 if((await git(['cat-file','-t',commitSha])).toString('ascii').trim()!=='commit')fail('source_tree_mismatch');
 const treeSha=(await git(['rev-parse','--verify',commitSha+'^{tree}'])).toString('ascii').trim();
 if(!HEX.test(treeSha)||(await git(['cat-file','-t',treeSha])).toString('ascii').trim()!=='tree')fail('source_tree_mismatch');
 return treeSha;
}
module.exports={acquireIndexedAsset,acquireIndexedBatch,acquisitionStatus,indexLocalAssets,gitBlobHash,sourceLocator,resolveLocalCommitTree};
