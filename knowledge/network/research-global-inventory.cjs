"use strict";
// Global private inventory: distinct semantic candidates, not a publication.
// Exact labels are grouped across files; differing interpretations are kept.
const {extractResearch}=require('./research-candidate-analysis.cjs');
const {digest}=require('./ecu-reference.cjs');
const MAX_FILES=1000,MAX_ROWS=50000,MAX_VARIANTS=32,MAX_SOURCES=128,MAX_BYTES=256*1024*1024;
const fail=code=>{throw Object.assign(Error(code),{code});};
const order=(a,b)=>a<b?-1:a>b?1:0;
const normalized=s=>s.normalize('NFC').trim().replace(/\s+/gu,' ').toLowerCase();
function identity(report,row){
 if(report.kind==='dtc_candidates')return {kind:'dtc',code:row.code};
 if(report.kind==='asset_reference_candidates')return {kind:'asset_reference',gitBlobSha:row.gitBlobSha,extension:row.extension,sizeBytes:row.sizeBytes};
 if(report.kind==='generic_pid_candidates')return {kind:'generic_pid',mode:row.mode,parameter:row.parameter};
 return {kind:'signal',repository:report.provenance.repository,header:row.header,mode:row.mode,parameter:row.parameter,signalId:row.signalId};
}
function semantic(key,row){
 if(key.kind==='dtc')return {title:{en:normalized(row.title.en),de:normalized(row.title.de)}};
 if(key.kind==='asset_reference')return {assetKind:row.assetKind};
 if(key.kind==='generic_pid')return {name:{en:normalized(row.name.en),de:normalized(row.name.de)},bytes:row.bytes,unit:row.unit,formula:row.formula,range:row.range,identifierSensitive:row.identifierSensitive};
 // Different debug flags or applicability conditions are not interchangeable.
 return {name:normalized(row.name),responseHeader:row.responseHeader,format:row.format,debug:row.debug,
  scopeHints:row.scopeHints,path:row.path,suggestedMetric:row.suggestedMetric};
}
function clean(row){const {status,applicabilityVerified,executionAuthorized,alternatives,...rest}=row;return rest;}
function createInventory(){
 const groups=new Map(),seenRecords=new Set();
 const counts={files:0,manualFiles:0,dtcRows:0,signalRows:0,genericPidRows:0,assetReferenceRows:0,invalidRows:0,withinFileDuplicates:0,mergedObservations:0,alternativeObservations:0};
 let total=0;
 function add(report){
  if(!report||!Array.isArray(report.rows)||typeof report.recordId!=='string'||seenRecords.has(report.recordId)||
     !['dtc_candidates','signal_candidates','generic_pid_candidates','asset_reference_candidates','manual_review'].includes(report.kind))fail('invalid_research_inventory');
  if(seenRecords.size>=MAX_FILES)fail('research_inventory_budget');
  seenRecords.add(report.recordId);counts.files++;
  if(report.kind==='manual_review'){counts.manualFiles++;return;}
  counts.invalidRows+=report.invalidCount;counts.withinFileDuplicates+=report.duplicateCount;
  counts[report.kind==='dtc_candidates'?'dtcRows':report.kind==='generic_pid_candidates'?'genericPidRows':report.kind==='asset_reference_candidates'?'assetReferenceRows':'signalRows']+=report.rows.length;
  for(const row of report.rows){
   const key=identity(report,row),groupId=digest(key);
   let g=groups.get(groupId);
   if(!g){g={groupId,...key,variants:new Map()};groups.set(groupId,g);}
   for(const candidate of [clean(row),...(row.alternatives??[])]){
    if(++total>MAX_ROWS)fail('research_inventory_budget');
    if(candidate!==undefined&&candidate!==null){
     const variantId=digest(semantic(key,candidate)),prior=g.variants.get(variantId);
     const evidence={recordId:report.recordId,candidateDigest:digest(candidate),...(key.kind==='dtc'?{sourceUrls:candidate.sourceUrls,upstreamReviewedOn:candidate.upstreamReviewedOn}:key.kind==='generic_pid'?{sourceUrls:candidate.sourceUrls,provenance:report.provenance}:key.kind==='asset_reference'?{locations:candidate.locations}:{provenance:report.provenance})};
     if(prior){
      if(prior.evidence.length>=MAX_SOURCES)fail('research_inventory_budget');
      if(!prior.evidence.some(x=>digest(x)===digest(evidence)))prior.evidence.push(evidence);
      counts.mergedObservations++;
     }else{
      if(g.variants.size>=MAX_VARIANTS)fail('research_inventory_budget');
      if(g.variants.size)counts.alternativeObservations++;
      g.variants.set(variantId,{variantId,candidate,evidence:[evidence]});
     }
    }
   }
  }
 }
 function finish(){
  const rows=[...groups.values()].map(({variants,...g})=>({...g,status:variants.size>1?'conflicting_candidates':'awaiting_review',
   variants:[...variants.values()].sort((a,b)=>order(a.variantId,b.variantId)).map(v=>({...v,evidence:v.evidence.sort((a,b)=>order(a.recordId,b.recordId)||order(a.candidateDigest,b.candidateDigest))})),
   applicabilityVerified:false,executionAuthorized:false})).sort((a,b)=>order(a.kind,b.kind)||order(a.code??a.repository??a.gitBlobSha??a.mode+':'+a.parameter,b.code??b.repository??b.gitBlobSha??b.mode+':'+b.parameter)||order(a.groupId,b.groupId));
  return {schema:'camarodiag-private-research-inventory-v1',counts:{...counts,dtcGroups:rows.filter(r=>r.kind==='dtc').length,
   signalGroups:rows.filter(r=>r.kind==='signal').length,genericPidGroups:rows.filter(r=>r.kind==='generic_pid').length,assetReferenceGroups:rows.filter(r=>r.kind==='asset_reference').length,conflictingGroups:rows.filter(r=>r.status==='conflicting_candidates').length},
   rows,publicationAuthorized:false,executionAuthorized:false,independentReviewRequired:true};
 }
 return {add,finish};
}
async function scanIntake(store,{signal}={}){
 const index=createInventory();let offset=0,bytes=0,files=0;
 for(;;){
  signal?.throwIfAborted();const page=await store.list({offset,limit:100});
  if(!Array.isArray(page?.items)||page.items.length>100)fail('invalid_research_inventory');
  for(const item of page.items){
   signal?.throwIfAborted();
   if(++files>MAX_FILES||(bytes+=item.sizeBytes)>MAX_BYTES)fail('research_inventory_budget');
   await store.withBytes(item.recordId,(raw,record)=>index.add(extractResearch(raw,record)));
  }
  if(page.nextOffset===null)break;
  if(page.nextOffset!==offset+page.items.length||!page.items.length)fail('invalid_research_inventory');
  offset=page.nextOffset;
 }
 signal?.throwIfAborted();return index.finish();
}
function pageInventory(inventory,{kind='all',offset=0,limit=50}={}){
 if(!['all','dtc','signal','generic_pid','asset_reference'].includes(kind)||!Number.isInteger(offset)||offset<0||offset>MAX_ROWS||!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_inventory_page');
 const {rows,...summary}=inventory,filtered=rows.filter(r=>kind==='all'||r.kind===kind),items=filtered.slice(offset,offset+limit);
 return {...summary,kind,total:filtered.length,items,nextOffset:offset+items.length<filtered.length?offset+items.length:null};
}
module.exports={createInventory,scanIntake,pageInventory};
