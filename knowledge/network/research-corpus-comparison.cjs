"use strict";
// Compare private research candidates with a verified catalogue. A match of
// identifiers is coverage, not a proof of the candidate's meaning or scope.
const {normalize}=require('./diagnostic-standard.cjs');
const {digest}=require('./ecu-reference.cjs');
const fail=code=>{throw Object.assign(Error(code),{code});};
const norm=s=>typeof s==='string'?s.normalize('NFC').trim().replace(/\s+/gu,' ').toLowerCase():'';
const order=(a,b)=>a<b?-1:a>b?1:0;
const MAX_MATCHES=12;
function indexCorpus(corpus){
 const sources=new Map(corpus.sources.map(s=>[s.id,s])),primary=new Map(),related=new Map(),signal=new Map(),genericPid=new Map();
 function add(index,key,row){const rows=index.get(key)??[];rows.push(row);index.set(key,rows);}
 for(const raw of corpus.entries){
  const n=raw.diagnostic_v2??normalize(raw,sources),d=n.diagnostic;
  const refs=n.evidence.references.map(r=>({id:r.source_id,url:sources.get(r.source_id)?.url??null,locator:r.locator??null,
   reviewed:sources.get(r.source_id)?.verification==='document_reviewed'&&r.verification==='document_reviewed'&&typeof r.locator==='string'&&!!r.locator.trim()}));
  const labels=[n.content.original_text,n.content.summary?.en,n.content.summary?.de].map(norm).filter(Boolean);
  const scopeRestricted=n.applicability.requires_individual_verification||d.condition.codes.length>0||d.related_dtcs.length>0||d.symptom_bytes.length>0||!!d.protocol_status;
  const genericScope=n.applicability.variants.length===1&&n.applicability.variants.every(v=>!v.make&&!v.model&&!v.model_descriptor&&v.model_year.from===null&&v.model_year.to===null&&!v.powertrain.engine_descriptor&&!v.powertrain.engine_codes.length&&!v.market&&!v.equipment.length&&!v.option_codes.length&&!v.restrictions.length);
  const row={recordId:raw.id,recordDigest:digest(raw),labels,refs,scopeRestricted,genericScope,
   reviewDeclared:refs.length>0&&refs.every(r=>r.reviewed),vehicleVerified:false};
  const code=d.primary_dtc?.namespace==='obd_dtc'?d.primary_dtc.code:null;
  if(code)add(primary,code,row);
  for(const other of new Set([...d.condition.codes,...d.related_dtcs]))if(other!==code)add(related,other,row);
  // Only an explicitly structured signal identity is comparable. No
  // free-text matching, inference from a PID alone or guessed model names.
  const pid=typeof raw.topic==='string'?/^pid:(0[19]):([0-9a-f]{2})$/i.exec(raw.topic):null;
  if(pid)add(genericPid,pid[1]+':'+pid[2].toUpperCase(),row);
  const s=raw.signal_reference;
  if(s&&Object.getPrototypeOf(s)===Object.prototype&&Object.keys(s).sort().join(',')==='header,mode,parameter,repository,signalId'&&
   ['repository','header','mode','parameter','signalId'].every(k=>typeof s[k]==='string'&&s[k].length>0)){
   add(signal,JSON.stringify([s.repository,s.header,s.mode,s.parameter,s.signalId]),row);
  }
 }
 return {primary,related,signal,genericPid};
}
function compareInventory(inventory,corpus,sequence){
 if(inventory?.schema!=='camarodiag-private-research-inventory-v1'||!Array.isArray(inventory.rows)||
    !Number.isSafeInteger(sequence)||sequence<1)fail('invalid_research_comparison');
 const index=indexCorpus(corpus),counts={newIdentifier:0,existingPrimary:0,relatedOnly:0,existingSignal:0,existingGenericPid:0,assetReferences:0,exactLabelReference:0,conflictingCandidates:0};
 const sizes=new Map();for(const o of corpus.ecu_binary_objects??[])sizes.set(o.sizeBytes,(sizes.get(o.sizeBytes)??0)+1);
 const rows=inventory.rows.map(g=>{
  if(g.kind==='asset_reference'){
   counts.assetReferences++;if(g.status==='conflicting_candidates')counts.conflictingCandidates++;
   return {groupId:g.groupId,kind:g.kind,extension:g.extension,sizeBytes:g.sizeBytes,state:'reference_only',
    priority:g.status==='conflicting_candidates'?'conflict_review':'asset_source_review',variantCount:g.variants.length,
    sameSizeCatalogueObjectCount:sizes.get(g.sizeBytes)??0,binaryIdentityVerified:false,applicabilityVerified:false,executionAuthorized:false};
  }
  const direct=g.kind==='dtc'?(index.primary.get(g.code)??[]):g.kind==='generic_pid'?(index.genericPid.get(g.mode+':'+g.parameter)??[]):(index.signal.get(JSON.stringify([g.repository,g.header,g.mode,g.parameter,g.signalId]))??[]);
  const related=g.kind==='dtc'?(index.related.get(g.code)??[]):[];
  const state=direct.length?(g.kind==='dtc'?'existing_primary':g.kind==='generic_pid'?'existing_generic_pid':'existing_signal'):related.length?'related_only':'new_identifier';
  counts[{existing_primary:'existingPrimary',existing_signal:'existingSignal',existing_generic_pid:'existingGenericPid',related_only:'relatedOnly',new_identifier:'newIdentifier'}[state]]++;
  if(g.status==='conflicting_candidates')counts.conflictingCandidates++;
  const variants=g.variants.map(v=>{
   const labels=g.kind==='dtc'?[norm(v.candidate.title.en),norm(v.candidate.title.de)]:g.kind==='generic_pid'?[norm(v.candidate.name.en),norm(v.candidate.name.de)]:[norm(v.candidate.name)];
   const urls=new Set(v.evidence.flatMap(e=>e.sourceUrls??[]));
   const matches=direct.map(r=>({recordId:r.recordId,recordDigest:r.recordDigest,
    exactLabel:r.labels.some(s=>labels.includes(s)),sharedSourceCount:r.refs.filter(s=>urls.has(s.url)).length,
    genericScope:r.genericScope,scopeRestricted:r.scopeRestricted,sourceReviewDeclared:r.reviewDeclared}));
   return {variantId:v.variantId,matchingReferenceCount:matches.length,exactLabelReferenceCount:matches.filter(r=>r.exactLabel).length,
    matchingReferences:matches.sort((a,b)=>Number(b.exactLabel)-Number(a.exactLabel)||b.sharedSourceCount-a.sharedSourceCount||order(a.recordId,b.recordId)).slice(0,MAX_MATCHES)};
  });
  const exact=variants.some(v=>v.exactLabelReferenceCount>0);if(exact)counts.exactLabelReference++;
  const priority=g.status==='conflicting_candidates'?'conflict_review':state==='new_identifier'?'new_coverage':state==='related_only'?'primary_coverage_gap':exact?'existing_label_check':'existing_definition_check';
  return {groupId:g.groupId,kind:g.kind,...(g.kind==='dtc'?{code:g.code}:g.kind==='generic_pid'?{mode:g.mode,parameter:g.parameter}:{repository:g.repository,signalId:g.signalId,mode:g.mode,parameter:g.parameter,header:g.header}),
   state,priority,variantCount:g.variants.length,primaryReferenceCount:direct.length,relatedReferenceCount:related.length,
   relatedRecordIds:related.map(r=>r.recordId).sort(order).slice(0,MAX_MATCHES),variants,applicabilityVerified:false,executionAuthorized:false};
 });
 const rank={conflict_review:0,new_coverage:1,primary_coverage_gap:2,existing_definition_check:3,existing_label_check:4,asset_source_review:5};
 rows.sort((a,b)=>rank[a.priority]-rank[b.priority]||order(a.groupId,b.groupId));
 return {schema:'camarodiag-private-research-comparison-v1',sequence,counts,rows,publicationAuthorized:false,independentReviewRequired:true,executionAuthorized:false};
}
function pageComparison(report,{priority='all',offset=0,limit=50}={}){
 if(!['all','conflict_review','new_coverage','primary_coverage_gap','existing_definition_check','existing_label_check','asset_source_review'].includes(priority)||
    !Number.isInteger(offset)||offset<0||offset>50000||!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_comparison_page');
 const {rows,...base}=report,filtered=rows.filter(r=>priority==='all'||r.priority===priority),items=filtered.slice(offset,offset+limit);
 return {...base,priority,total:filtered.length,items,nextOffset:offset+items.length<filtered.length?offset+items.length:null};
}
module.exports={compareInventory,pageComparison};
