"use strict";
// Local-only lookup of a user-selected file against reviewed generic objects.
// The local hash is never returned, uploaded, persisted or used as a queue ID.
const {createHash}=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const MAX=64*1024*1024;
const fail=code=>{throw Object.assign(Error(code),{code});};
const norm=s=>typeof s==='string'?s.trim().toLowerCase():'';
function scope(input){
 if(!input||Object.getPrototypeOf(input)!==Object.prototype||Object.keys(input).some(k=>!['make','model','year','engine','fuel'].includes(k))||
   !Number.isInteger(input.year)||input.year<1886||input.year>2100)fail('invalid_asset_scope');
 for(const k of ['make','model','engine','fuel']){
  const v=input[k];if((k==='make'||k==='model')&&(!norm(v))||v!==undefined&&(typeof v!=='string'||v.length>160||/[\p{C}]|@|\b[A-HJ-NPR-Z0-9]{17}\b/iu.test(v)))fail('invalid_asset_scope');
 }
 return input;
}
function variantStatus(v,q){
 if(!v||v.scope_status!=='documented_scope'||!v.make||!v.model)return 'unknown';
 const eq=(a,b)=>norm(a)===norm(b);
 const lo=v.model_year?.from,hi=v.model_year?.to,p=v.powertrain??{};
 if(!eq(v.make,q.make)||!eq(v.model,q.model)||Number.isInteger(lo)&&Number.isInteger(hi)&&(q.year<lo||q.year>hi))return 'other';
 if(!Number.isInteger(lo)||!Number.isInteger(hi)||!norm(q.engine)||!norm(q.fuel)||['unknown','inconnu'].includes(norm(q.fuel))||['unknown','inconnu'].includes(norm(q.engine)))return 'unknown';
 const engines=(p.engine_codes?.length?p.engine_codes:p.engine_descriptor?[p.engine_descriptor]:[]).filter(e=>!['all','all engines','all documented','unknown'].includes(norm(e)));
 if(engines.length&&!engines.some(e=>eq(e,q.engine)))return 'other';
 if(p.fuels?.length&&!p.fuels.some(f=>eq(f,q.fuel)))return 'other';
 if(!engines.length||!p.fuels?.length||v.market||v.generation||v.vehicle_category||v.body_descriptor||v.build_until||
    v.option_codes?.length||v.equipment?.length||v.restrictions?.length||p.transmission_descriptor||p.transmission_codes?.length||
    p.transmission_type||p.flex_fuel!=null||p.conversion_status||p.ethanol_max_percent!=null||p.displacement_cm3!=null||
    p.cylinders!=null||p.fuel_system||p.injection_type||p.aspiration||p.propulsion&&!eq(p.propulsion,'combustion'))return 'unknown';
 return 'match';
}
function assetVariantIndex(corpus){
 const variants=new Map();
 for(const entry of corpus.entries??[])for(const v of entry.diagnostic_v2?.applicability?.variants??[]){
  const id='variant.'+digest(v);
  // A variant alone does not capture record-level diagnostic restrictions.
  const ambiguous=entry.diagnostic_v2.applicability.requires_individual_verification===true||
    !!entry.diagnostic_v2.diagnostic?.protocol_status||!!entry.diagnostic_v2.diagnostic?.symptom_bytes?.length;
  variants.set(id,{v,ambiguous:ambiguous||variants.get(id)?.ambiguous===true});
 }
 return variants;
}
function createAssetIdentifier(corpus){
 const objects=new Map((corpus.ecu_binary_objects??[]).map(o=>[o.id,o]));
 const refs=new Map((corpus.ecu_references??[]).map(r=>[r.id,r]));
 const variants=assetVariantIndex(corpus);
 const bindings=(corpus.ecu_asset_bindings??[]).filter(b=>['firmware','calibration'].includes(b.kind));
 const sources=new Map(corpus.sources.map(s=>[s.id,s]));
 return function identify(bytes,input,{candidateFilter=()=>true,candidateGroup=null}={}){
  if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX)fail('invalid_local_buffers');
  if(typeof candidateFilter!=='function'||candidateGroup!==null&&typeof candidateGroup!=='function')fail('invalid_candidate_filter');
  const q=scope(input),hash=createHash('sha256').update(bytes).digest('hex');
  const object=objects.get('object.'+hash),exact=object?.sizeBytes===bytes.length?object:null;
  const rows=[],candidateRows=[];let matchedCount=0;const sameSize=new Set(),otherSize=new Set(),scopeByRef=new Map();
  const rank={match:0,unknown:1,other:2};
  const order=(a,b)=>rank[a.scopeStatus]-rank[b.scopeStatus]||a.referenceId.localeCompare(b.referenceId)||a.bindingId.localeCompare(b.bindingId);
  const candidateObjects=new Map(),groupByObject=new Map(),conflictingObjects=new Set();
  const candidateOrder=(a,b)=>rank[a.scopeStatus]-rank[b.scopeStatus]||Number(b.sameSize)-Number(a.sameSize)||a.kind.localeCompare(b.kind)||a.bindingId.localeCompare(b.bindingId)||a.referenceId.localeCompare(b.referenceId);
  for(const b of bindings){
   const o=objects.get(b.objectId);if(!o)fail('invalid_asset_reference');
   for(const id of b.referenceIds){
    const r=refs.get(id);if(!r)fail('invalid_asset_reference');
    let status=scopeByRef.get(id);
    if(status===undefined){const statuses=r.variantIds.map(id=>{const row=variants.get(id);if(!row)return 'unknown';const status=variantStatus(row.v,q);return row.ambiguous&&status==='match'?'unknown':status;});
     status=statuses.includes('match')?'match':statuses.includes('unknown')||!statuses.length?'unknown':'other';scopeByRef.set(id,status);}
    if(status==='match')(o.sizeBytes===bytes.length?sameSize:otherSize).add(o.id);
    if(status==='match'&&b.format==='bin'&&o.id!==exact?.id){
     const lead={bindingId:b.id,referenceId:r.id,kind:r.kind,scopeStatus:status,sameSize:o.sizeBytes===bytes.length,referenceSizeBytes:o.sizeBytes,referenceBytesCompared:false,compatibilityConfirmed:false,executionAuthorized:false};
     if(candidateFilter(lead,b,r,o)){
      if(candidateGroup!==null){
       const group=candidateGroup(lead);if(typeof group!=='string'||!group.length)fail('invalid_candidate_group');
       const prior=groupByObject.get(o.id);
       if(prior!==undefined&&prior!==group){conflictingObjects.add(o.id);candidateObjects.delete(o.id);}
       else groupByObject.set(o.id,group);
      }
      if(conflictingObjects.has(o.id))continue;
      const previous=candidateObjects.get(o.id);
      if(!previous||candidateOrder(lead,previous)<0)candidateObjects.set(o.id,lead);
     }
    }
    if(exact&&o.id===exact.id){matchedCount++;rows.push({bindingId:b.id,referenceId:r.id,kind:r.kind,format:r.format,
      controllerFamily:r.controller.family,module:r.controller.module,scopeStatus:status,origin:r.origin,
      sources:r.sourceIds.map(id=>{const s=sources.get(id);return {id,url:s?.url??null,locator:s?.locator??null};})});rows.sort(order);if(rows.length>30)rows.pop();}
   }
  }
  if(candidateGroup===null){
   for(const lead of candidateObjects.values()){candidateRows.push(lead);candidateRows.sort(candidateOrder);if(candidateRows.length>12)candidateRows.pop();}
  }else{
   // Prioritize comparable groups before truncation, not individual arbitrary IDs.
   const groups=new Map();
   for(const [objectId,lead] of candidateObjects){
    const group=groupByObject.get(objectId);
    const members=groups.get(group)??[];members.push(lead);groups.set(group,members);
   }
   const ordered=[...groups.entries()].map(([key,members])=>({key,members:members.sort(candidateOrder)}));
   ordered.sort((a,b)=>Math.min(4,b.members.length)-Math.min(4,a.members.length)||
    Math.min(4,b.members.filter(x=>x.sameSize).length)-Math.min(4,a.members.filter(x=>x.sameSize).length)||a.key.localeCompare(b.key));
   for(const group of ordered){for(const lead of group.members){if(candidateRows.length===12)break;candidateRows.push(lead);}if(candidateRows.length===12)break;}
  }
  return {schema:'camarodiag-local-asset-identification-v1',corpusRevision:corpus.revision,localSizeBytes:bytes.length,
   status:matchedCount?'catalogue_digest_match':'not_indexed',matchedReferenceCount:matchedCount,matches:rows,
   exactScopeSameSizeObjects:sameSize.size,exactScopeOtherSizeObjects:otherSize.size,
   comparisonCandidates:matchedCount?[]:candidateRows,comparisonCandidateCount:matchedCount?0:candidateObjects.size,
   referenceBytesCompared:false,physicalOriginVerified:false,compatibilityConfirmed:false,executionAuthorized:false};
 };
}
module.exports={createAssetIdentifier,assetVariantIndex,validateAssetScope:scope,variantStatus};
