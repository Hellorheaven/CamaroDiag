"use strict";
// Prepare private review work, not an approved change. Every selected row
// is reconstructed from the exact source file, never from a model response.
const {extractResearch}=require('./research-candidate-analysis.cjs');
const {digest}=require('./ecu-reference.cjs');
const {normalize}=require('./diagnostic-standard.cjs');
const HEX=/^[a-f0-9]{64}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
const order=(a,b)=>a<b?-1:a>b?1:0;
const norm=s=>typeof s==='string'?s.normalize('NFC').trim().replace(/\s+/gu,' ').toLowerCase():'';
function exactCandidates(report){
 const map=new Map();
 for(const r of report.rows){
  const {status,applicabilityVerified,executionAuthorized,alternatives,...candidate}=r;
  for(const row of [candidate,...(alternatives??[])])map.set(digest(row),row);
 }
 return map;
}
function createSourceDossier({bytes,record,inventory,comparison,offset=0,limit=25}){
 if(!HEX.test(record?.recordId??'')||!HEX.test(record.objectId??'')||
    inventory?.schema!=='camarodiag-private-research-inventory-v1'||
    comparison?.schema!=='camarodiag-private-research-comparison-v1'||!Number.isSafeInteger(comparison.sequence)||comparison.sequence<1||
    !Number.isInteger(offset)||offset<0||offset>50000||!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_research_dossier');
 const extracted=extractResearch(bytes,record),candidates=exactCandidates(extracted);
 const groups=new Map(inventory.rows.map(g=>[g.groupId,g]));
 const rows=[];
 for(const c of comparison.rows){
  const group=groups.get(c.groupId);if(!group)fail('research_inventory_changed');
  for(const v of group.variants){
   const evidence=v.evidence.filter(e=>e.recordId===record.recordId);
   if(!evidence.length)continue;
   for(const e of evidence){
    const candidate=candidates.get(e.candidateDigest);if(!candidate)fail('research_inventory_changed');
    const match=c.variants?.find(x=>x.variantId===v.variantId)??null;
    const checks=['verify_source_document','verify_redistribution_rights','verify_no_personal_data','verify_technical_meaning_and_scope'];
    if(group.status==='conflicting_candidates')checks.push('resolve_conflicting_candidates');
    if(c.state!=='new_identifier'&&c.state!=='reference_only')checks.push('reconcile_existing_catalogue');
    if(group.kind==='signal')checks.push('verify_vehicle_scope_and_signal_encoding');
    if(group.kind==='generic_pid')checks.push('verify_unit_formula_and_encoded_range');
    if(candidate.identifierSensitive)checks.push('identifier_definition_only_no_vehicle_values');
    if(group.kind==='asset_reference')checks.push('obtain_authorized_bytes_and_verify_binary_identity');
    rows.push({groupId:group.groupId,variantId:v.variantId,candidateDigest:e.candidateDigest,kind:group.kind,
     priority:c.priority,catalogueState:c.state,conflictingVariantCount:group.variants.length,
     candidate:structuredClone(candidate),evidence:structuredClone(e),
     existingReferences:match?.matchingReferences??[],sameSizeCatalogueObjectCount:c.sameSizeCatalogueObjectCount??null,
     reviewChecks:checks,publicationAuthorized:false,executionAuthorized:false});
   }
  }
 }
 if(rows.length!==candidates.size)fail('research_inventory_changed');
 const items=rows.slice(offset,offset+limit);
 return {schema:'camarodiag-private-source-dossier-v1',recordId:record.recordId,objectId:record.objectId,
  sequence:comparison.sequence,kind:extracted.kind,total:rows.length,items,
  nextOffset:offset+items.length<rows.length?offset+items.length:null,independentReviewRequired:true,
  publicationAuthorized:false,executionAuthorized:false};
}
// A starter patch for documentary labels only. No verification flags, source
// review declarations, operational commands or approval are manufactured.
function draftDocumentary({bytes,record,inventory,comparison,corpus,selection}){
 if(!exact(selection,['items'])||!Array.isArray(selection.items)||selection.items.length<1||selection.items.length>100)fail('invalid_research_selection');
 const extracted=extractResearch(bytes,record),candidateMap=exactCandidates(extracted);
 const groups=new Map(inventory.rows.map(g=>[g.groupId,g]));
 const comparisons=new Map(comparison.rows.map(g=>[g.groupId,g]));
 const entriesById=new Map(corpus.entries.map(r=>[r.id,r])),sourceById=new Map(corpus.sources.map(s=>[s.id,s])),sourcesByUrl=new Map();
 for(const s of corpus.sources){const rows=sourcesByUrl.get(s.url)??[];rows.push(s);sourcesByUrl.set(s.url,rows);}
 const entries=[],sources=new Map(),held=[],selected=new Set();
 for(const item of selection.items){
  if(!exact(item,['groupId','variantId','candidateDigest','sourceUrl'])||
     ![item.groupId,item.variantId,item.candidateDigest].every(x=>typeof x==='string'&&HEX.test(x))||
     typeof item.sourceUrl!=='string'||selected.has(item.groupId))fail('invalid_research_selection');
  selected.add(item.groupId);
  const g=groups.get(item.groupId),v=g?.variants.find(x=>x.variantId===item.variantId);
  const e=v?.evidence.find(x=>x.recordId===record.recordId&&x.candidateDigest===item.candidateDigest);
  const candidate=candidateMap.get(item.candidateDigest),comparisonRow=comparisons.get(item.groupId);
  if(!e||!candidate||!comparisonRow)fail('research_inventory_changed');
  if(!['dtc','generic_pid'].includes(g.kind)){held.push({groupId:g.groupId,reason:'specialized_review_required'});continue;}
  if(!Array.isArray(candidate.sourceUrls)||!candidate.sourceUrls.includes(item.sourceUrl))fail('invalid_research_selection');
  if(g.status==='conflicting_candidates'){held.push({groupId:g.groupId,reason:'resolve_conflicting_candidates'});continue;}
  if(candidate.identifierSensitive){held.push({groupId:g.groupId,reason:'identifier_definition_review_required'});continue;}
  const existing=comparisonRow.variants.find(x=>x.variantId===v.variantId);
  if(existing?.matchingReferences.some(r=>r.exactLabel&&r.genericScope&&r.sharedSourceCount>0)){
   held.push({groupId:g.groupId,reason:'existing_generic_reference_check'});continue;
  }
  const known=sourcesByUrl.get(item.sourceUrl)??[];
  if(known.length>1){held.push({groupId:g.groupId,reason:'ambiguous_existing_source'});continue;}
  const sourceId=known[0]?.id??'research.source.'+digest(item.sourceUrl);
  const source=known[0]??{id:sourceId,url:item.sourceUrl,verification:'unreviewed_candidate'};
  if(!known.length&&sourceById.has(sourceId)){held.push({groupId:g.groupId,reason:'source_identifier_conflict'});continue;}
  const label=g.kind==='dtc'?candidate.title:candidate.name;
  // Generic identity deliberately has no make/model/year/engine. No
  // manufacturer-specific title is represented as universally applicable.
  const topic=g.kind==='dtc'?'dtc:'+g.code:'pid:'+g.mode+':'+g.parameter;
  const id='research.'+topic.toLowerCase().replaceAll(':','.')+'.'+v.variantId.slice(0,32);
  if(entriesById.has(id)){held.push({groupId:g.groupId,reason:'existing_record_check'});continue;}
  const r={id,topic,text:label.en,summary:{en:label.en,de:label.de},source_ids:[sourceId],
   applicability:['Vehicle applicability requires independent verification.'],verification:'unreviewed_candidate',vehicle_verified:false,execution_authorized:false};
  if(g.kind==='generic_pid')r.limitations='Documentary label only. Encoding, unit, formula and reported range require independent review; no diagnostic threshold is established.';
  if(!known.length)sources.set(sourceId,{expectedDigest:null,record:source});
  normalize(r,new Map([...sourceById,[sourceId,source]])); // verify current record shape, not semantics
  entries.push({expectedDigest:null,record:r});
 }
 entries.sort((a,b)=>order(a.record.id,b.record.id));
 const sourceOps=[...sources.values()].sort((a,b)=>order(a.record.id,b.record.id));
 return {schema:'camarodiag-private-documentary-draft-v1',recordId:record.recordId,sequence:comparison.sequence,
  draft:{kind:'documentary',entries,sources:sourceOps},held,selectedCount:selection.items.length,
  independentReviewRequired:true,publicationAuthorized:false,executionAuthorized:false,
  reviewChecks:['review_source_content_and_locator','review_redistribution_rights','review_label_and_vehicle_scope','review_privacy','complete_independent_assessment']};
}
module.exports={createSourceDossier,draftDocumentary};
