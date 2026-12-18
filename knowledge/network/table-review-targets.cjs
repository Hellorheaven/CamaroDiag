"use strict";
// Catalogue-only shortlist for explicit documentary requests. A common scope
// is not compatibility, interchangeability, or evidence of a user's file.
const {assetVariantIndex,validateAssetScope,variantStatus}=require('./asset-identification.cjs');
const {validateTablePairs}=require('./ecu-table-comparison.cjs');
const MAX_BINDINGS=24,MAX_TARGETS=12;
const order=(a,b)=>a<b?-1:a>b?1:0;
const fail=code=>{throw Object.assign(Error(code),{code});};
const flexFamilies=new Set(['E39','E39A']);
function listFlexFuelReviewScopes(corpus,vehicle){
 const q=validateAssetScope(vehicle),variants=assetVariantIndex(corpus);
 const refs=new Map((corpus.ecu_references??[]).map(r=>[r.id,r]));
 const objects=new Set((corpus.ecu_binary_objects??[]).map(o=>o.id));
 const scopes=new Map();
 for(const binding of corpus.ecu_asset_bindings??[]){
  if(binding.kind!=='calibration'||binding.format!=='bin'||binding.executionAuthorized!==false||!objects.has(binding.objectId))continue;
  for(const id of binding.referenceIds){
   const ref=refs.get(id),family=ref?.controller?.family?.toUpperCase();
   if(!ref||ref.kind!=='calibration'||!flexFamilies.has(family)||!ref.controller.hardwarePartNumber||!ref.software.osId||!ref.sourceIds?.length)continue;
   for(const variantId of ref.variantIds){
    const row=variants.get(variantId);if(!row||row.ambiguous)continue;
    for(const fuel of row.v.powertrain?.fuels??[]){
     if(typeof fuel!=='string'||!fuel.trim()||variantStatus(row.v,{...q,fuel})!=='match')continue;
     const normalized=fuel.trim().toLowerCase(),key=JSON.stringify([family,normalized]);
     if(!scopes.has(key))scopes.set(key,{family,fuel:normalized});
    }
   }
  }
 }
 return [...scopes.values()].sort((a,b)=>order(a.family,b.family)||order(a.fuel,b.fuel));
}
function listTableReviewTargets(corpus,vehicle,{limit=MAX_TARGETS,family=null}={}){
 const q=validateAssetScope(vehicle);
 if(!Number.isInteger(limit)||limit<1||limit>MAX_TARGETS)fail('invalid_review_limit');
 if(family!==null&&!flexFamilies.has(family))fail('invalid_controller_family');
 const variants=assetVariantIndex(corpus),matched=new Set();
 for(const [id,row] of variants)if(!row.ambiguous&&variantStatus(row.v,q)==='match')matched.add(id);
 const refs=new Map((corpus.ecu_references??[]).map(r=>[r.id,r]));
 const objects=new Map((corpus.ecu_binary_objects??[]).map(o=>[o.id,o]));
 const pairIndex=validateTablePairs(corpus),reviewed=new Set();
 for(const p of pairIndex.values()){reviewed.add(p.referenceBindingId);reviewed.add(p.candidateBindingId);}
 const eligible=[];
 for(const b of corpus.ecu_asset_bindings??[]){
  if(b.kind!=='calibration'||b.format!=='bin'||b.executionAuthorized!==false)continue;
  const obj=objects.get(b.objectId);if(!obj)fail('invalid_asset_reference');
  const scope=new Map();
  for(const id of b.referenceIds){
   const r=refs.get(id);if(!r)fail('invalid_asset_reference');
   const c=r.controller,os=r.software.osId;
   if(r.kind!=='calibration'||!c.hardwarePartNumber||!os||family!==null&&c.family.toUpperCase()!==family)continue;
   for(const v of r.variantIds)if(matched.has(v))for(const s of r.sourceIds){
    const key=JSON.stringify([c.manufacturer,c.family,c.module,c.hardwarePartNumber,os,v,s]);
    scope.set(key,{sourceId:s,controllerFamily:c.family,module:c.module,osId:os});
   }
  }
  if(scope.size)eligible.push({binding:b,object:obj,scope});
 }
 // Prefer documented bindings, but prevent aliases of one physical object
 // from occupying the entire bounded scan. Keep all eligible aliases in the
 // count and explicitly mark when the shortlist could have missed pairs.
 eligible.sort((a,b)=>Number(reviewed.has(b.binding.id))-Number(reviewed.has(a.binding.id))||order(a.binding.id,b.binding.id));
 const objectsSeen=new Set(),first=[],aliases=[];
 for(const e of eligible){
  if(objectsSeen.has(e.object.id))aliases.push(e);
  else{objectsSeen.add(e.object.id);first.push(e);}
 }
 const shortlist=[...first,...aliases].slice(0,MAX_BINDINGS);
 const byId=new Map(eligible.map(e=>[e.binding.id,e])),graph=new Map();
 function addEdge(a,b,p){if(!graph.has(a))graph.set(a,new Map());graph.get(a).set(b,p);}
 for(const p of pairIndex.values()){
  const a=p.referenceBindingId,b=p.candidateBindingId;
  if(!byId.has(a)||!byId.has(b)||!p.tables.length||pairIndex.has(b+'\0'+a))continue;
  addEdge(a,b,p);addEdge(b,a,p);
 }
 function intermediates(a,b,common){
  const left=graph.get(a.binding.id)??new Map(),right=graph.get(b.binding.id)??new Map(),found=new Set();
  for(const [id,p] of left){
   const q=right.get(id),middle=byId.get(id);
   if(!q||!middle||middle.object.id===a.object.id||middle.object.id===b.object.id)continue;
   if(common.some(([key,s])=>middle.scope.has(key)&&p.sourceIds.includes(s.sourceId)&&q.sourceIds.includes(s.sourceId)))found.add(middle.object.id);
  }
  return found.size;
 }
 const targets=new Map();let ambiguousCount=0;
 for(let i=0;i<shortlist.length;i++)for(let j=i+1;j<shortlist.length;j++){
  const a=shortlist[i],b=shortlist[j];
  if(a.object.id===b.object.id)continue;
  const commonEntries=[...a.scope].filter(([key])=>b.scope.has(key));
  const common=commonEntries.map(([,s])=>s);
  if(!common.length)continue;
  const [x,y]=[a.binding.id,b.binding.id].sort(),forward=pairIndex.get(x+'\0'+y),reverse=pairIndex.get(y+'\0'+x);
  if(forward&&reverse){ambiguousCount++;continue;}
  const existing=forward??reverse,left=existing?.referenceBindingId??x,right=existing?.candidateBindingId??y;
  const leftObj=left===a.binding.id?a.object:b.object,rightObj=right===a.binding.id?a.object:b.object;
  const item={referenceBindingId:left,candidateBindingId:right,referenceSizeBytes:leftObj.sizeBytes,candidateSizeBytes:rightObj.sizeBytes,
   status:existing?'extension_available':'new_pair',existingTableCount:existing?.tables.length??0,
   sharedSourceCount:new Set(common.map(s=>s.sourceId)).size,sharedScopeCount:common.length,
   intermediateObjectCount:intermediates(a,b,commonEntries),
   controllerFamilies:[...new Set(common.map(s=>s.controllerFamily))].sort(),modules:[...new Set(common.map(s=>s.module))].sort(),
   osIds:[...new Set(common.map(s=>s.osId))].sort(),independentReviewRequired:true,compatibilityConfirmed:false,executionAuthorized:false};
  const key=JSON.stringify([a.object.id,b.object.id].sort()),prior=targets.get(key);
  if(!prior||compare(item,prior)<0)targets.set(key,item);
 }
 const rows=[...targets.values()].sort(compare);
 return {schema:'camarodiag-documentary-target-list-v1',eligibleBindingCount:eligible.length,eligibleObjectCount:objectsSeen.size,
  scannedBindingCount:shortlist.length,ambiguousPairCount:ambiguousCount,distinctTargetCount:rows.length,
  truncated:eligible.length>shortlist.length||rows.length>limit,targets:rows.slice(0,limit),
  physicalOriginVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
}
function selectFlexFuelReviewTargets(corpus,request){
 if(!request||Object.getPrototypeOf(request)!==Object.prototype||Object.keys(request).sort().join(',')!=='family,vehicle'||
    !flexFamilies.has(request.family))fail('invalid_flexfuel_review_scope');
 const vehicle=validateAssetScope(request.vehicle);
 const fuel=typeof vehicle.fuel==='string'?vehicle.fuel.trim().toLowerCase():'';
 if(!listFlexFuelReviewScopes(corpus,vehicle).some(s=>s.family===request.family&&s.fuel===fuel))fail('invalid_flexfuel_review_scope');
 return listTableReviewTargets(corpus,vehicle,{family:request.family});
}
function compare(a,b){return b.intermediateObjectCount-a.intermediateObjectCount||Number(b.status==='extension_available')-Number(a.status==='extension_available')||
 b.sharedSourceCount-a.sharedSourceCount||order(a.referenceBindingId,b.referenceBindingId)||order(a.candidateBindingId,b.candidateBindingId);}
function flexFuelReviewCoverage(corpus,vehicle){
 const q=validateAssetScope(vehicle),scopes=listFlexFuelReviewScopes(corpus,q);
 const refs=new Map((corpus.ecu_references??[]).map(r=>[r.id,r]));
 const objects=new Map((corpus.ecu_binary_objects??[]).map(o=>[o.id,o]));
 const variants=assetVariantIndex(corpus);
 const reviewed=new Set([...validateTablePairs(corpus).values()].flatMap(p=>[p.referenceBindingId,p.candidateBindingId]));
 function scopeFor(ref){
  const c=ref?.controller;
  if(!c?.hardwarePartNumber||!ref.software.osId||!ref.variantIds.length)return null;
  return JSON.stringify([c.manufacturer,c.family,c.module,c.hardwarePartNumber,ref.software.osId,[...ref.variantIds].sort()]);
 }
 const rows=scopes.slice(0,16).map(scope=>{
  const selected={...q,fuel:scope.fuel},coverage=listTableReviewTargets(corpus,selected,{family:scope.family});
  const eligibleReviewed=new Set();
  for(const b of corpus.ecu_asset_bindings??[]){
   if(b.kind!=='calibration'||b.format!=='bin'||b.executionAuthorized!==false||!reviewed.has(b.id)||
      !objects.has(b.objectId)||objects.get(b.objectId).sizeBytes>16*1024*1024)continue;
   for(const id of b.referenceIds){
    const ref=refs.get(id),key=scopeFor(ref);
    if(!key||ref.kind!=='calibration'||ref.controller.family.toUpperCase()!==scope.family||
       !b.referenceIds.every(id=>scopeFor(refs.get(id))===key))continue;
    if(ref.variantIds.some(id=>{const row=variants.get(id);return row&&!row.ambiguous&&variantStatus(row.v,selected)==='match';}))
     eligibleReviewed.add(b.objectId);
   }
  }
  return {...scope,eligibleObjects:coverage.eligibleObjectCount,reviewedObjects:eligibleReviewed.size,
   proposedPairs:coverage.targets.length,proposedNewPairs:coverage.targets.filter(t=>t.status==='new_pair').length,
   proposedExtensions:coverage.targets.filter(t=>t.status==='extension_available').length,
   ambiguousPairs:coverage.ambiguousPairCount,searchLimited:coverage.truncated};
 });
 return {rows,scopeCount:scopes.length,scopeListLimited:scopes.length>rows.length,
  compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
}
module.exports={listTableReviewTargets,listFlexFuelReviewScopes,selectFlexFuelReviewTargets,flexFuelReviewCoverage};
