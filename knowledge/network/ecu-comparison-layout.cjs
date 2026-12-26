"use strict";
// Independently reviewed reference-relative regions, not a programming map.
// No instructions, raw bytes, addresses on the vehicle, scaling, or values.
// A region in the reference image does not establish a candidate's layout.
const {digest}=require('./ecu-reference.cjs');
const {isDeepStrictEqual}=require('node:util');
const MAX=64*1024*1024;
const SCHEMA='camarodiag-reference-layout-v1';
const BINDING=/^asset-ref\.[a-f0-9]{64}$/;
const ID=/^[a-z0-9][a-z0-9.-]{0,159}$/;
const KINDS=new Set(['program','calibration','metadata','padding','other']);
const FLAGS=['trustedEvaluator','referenceBytesInspected','layoutDocumented','privacyCleared','rightsCleared','noExecutableInstructions'];
const fail=code=>{throw Object.assign(Error(code),{code});};
function exact(x,keys){if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).sort().join(',')!==keys.slice().sort().join(','))fail('invalid_reference_layout');}
function integer(n,min,max){if(!Number.isSafeInteger(n)||n<min||n>max)fail('invalid_reference_layout');return n;}
function layoutIndex(corpus){return {bindings:new Map((corpus.ecu_asset_bindings??[]).map(b=>[b.id,b])),objects:new Map((corpus.ecu_binary_objects??[]).map(o=>[o.id,o])),refs:new Map((corpus.ecu_references??[]).map(r=>[r.id,r]))};}
function makeLayout(input,corpus,index=corpus?layoutIndex(corpus):null){
 exact(input,['bindingId','referenceSize','regions','sourceIds']);
 if(typeof input.bindingId!=='string'||!BINDING.test(input.bindingId))fail('invalid_reference_layout');
 const b=index?.bindings.get(input.bindingId),o=b&&index.objects.get(b.objectId);
 if(index&&(!b||!o||b.format!=='bin'||!['firmware','calibration'].includes(b.kind)||b.executionAuthorized!==false||input.referenceSize!==o.sizeBytes))fail('missing_layout_reference');
 const size=integer(input.referenceSize,1,MAX);
 const permittedSources=index?new Set(b.referenceIds.flatMap(id=>index.refs.get(id)?.sourceIds??[])):null;
 if(!Array.isArray(input.sourceIds)||!input.sourceIds.length||input.sourceIds.length>8||
   input.sourceIds.some(id=>typeof id!=='string'||!ID.test(id)||/\b[A-HJ-NPR-Z0-9]{17}\b/i.test(id)||permittedSources&&!permittedSources.has(id))||
   !isDeepStrictEqual(input.sourceIds,[...new Set(input.sourceIds)].sort()))fail('invalid_reference_layout');
 if(!Array.isArray(input.regions)||!input.regions.length||input.regions.length>256)fail('invalid_reference_layout');
 let previousEnd=0;
 const regions=input.regions.map(r=>{
  exact(r,['kind','offset','length']);
  if(!KINDS.has(r.kind))fail('invalid_reference_layout');
  const offset=integer(r.offset,0,size-1),length=integer(r.length,1,size);
  if(offset<previousEnd||offset+length>size)fail('invalid_reference_layout');
  previousEnd=offset+length;return {kind:r.kind,offset,length};
 });
 const body={schema:SCHEMA,bindingId:input.bindingId,referenceSize:size,regions,sourceIds:[...input.sourceIds],executionAuthorized:false};
 return {id:'layout.'+digest(body),...body};
}
function verifyLayoutChange(change,corpus){
 exact(change,['kind','input','assessment']);
 if(change.kind!=='ecu_comparison_layout')fail('invalid_reference_layout');
 const row=makeLayout(change.input,corpus),a=change.assessment;
 exact(a,['layoutDigest',...FLAGS]);
 if(a.layoutDigest!==row.id.slice(7)||FLAGS.some(k=>a[k]!==true))fail('layout_review_required');
 return row;
}
function validateLayouts(corpus){
 const rows=Object.hasOwn(corpus,'ecu_comparison_layouts')?corpus.ecu_comparison_layouts:[];
 if(!Array.isArray(rows)||rows.length>10000)fail('invalid_reference_layout');
 const byBinding=new Map(),index=rows.length?layoutIndex(corpus):null;
 for(const r of rows){
  exact(r,['id','schema','bindingId','referenceSize','regions','sourceIds','executionAuthorized']);
  const expected=makeLayout({bindingId:r.bindingId,referenceSize:r.referenceSize,regions:r.regions,sourceIds:r.sourceIds},corpus,index);
  if(!isDeepStrictEqual(expected,r)||byBinding.has(r.bindingId))fail('invalid_reference_layout');
  byBinding.set(r.bindingId,r);
 }
 return byBinding;
}
function mergeLayout(corpus,change){
 const row=verifyLayoutChange(change,corpus),old=validateLayouts(corpus).get(row.bindingId);
 if(old){if(!isDeepStrictEqual(old,row))fail('record_conflict');return {changed:false,corpus};}
 return {changed:true,corpus:{...corpus,ecu_comparison_layouts:[...(corpus.ecu_comparison_layouts??[]),row].sort((a,b)=>a.id.localeCompare(b.id))}};
}
// The reference bytes must have already passed signed object verification.
// Output contains only aggregate region categories/counts, no offsets/bytes.
function compareReferenceRegions(reference,observed,layout){
 if(!Buffer.isBuffer(reference)||!Buffer.isBuffer(observed)||!reference.length||!observed.length||reference.length>MAX||observed.length>MAX)fail('invalid_local_buffers');
 const unavailable=status=>({status,regions:[],unclassifiedComparedBytes:null,unclassifiedChangedBytes:null,sourceIds:[],candidateLayoutVerified:false,executionAuthorized:false});
 if(!layout)return unavailable('no_reviewed_layout');
 if(layout.referenceSize!==reference.length)fail('invalid_reference_layout');
 if(reference.length!==observed.length)return unavailable('different_length');
 if(!Array.isArray(layout.regions)||!layout.regions.length||layout.regions.length>256)fail('invalid_reference_layout');
 let totalChanged=0,covered=0,classifiedChanged=0,index=0,previousEnd=0;
 const counts=new Map();
 for(const region of layout.regions){
  if(!KINDS.has(region.kind)||!Number.isSafeInteger(region.offset)||!Number.isSafeInteger(region.length)||region.offset<previousEnd||region.length<1||region.offset+region.length>reference.length)fail('invalid_reference_layout');
  previousEnd=region.offset+region.length;
  const n=counts.get(region.kind)??{kind:region.kind,regionCount:0,comparedBytes:0,changedBytes:0};
  n.regionCount++;n.comparedBytes+=region.length;counts.set(region.kind,n);covered+=region.length;
 }
 for(let i=0;i<reference.length;i++){
  while(index<layout.regions.length&&i>=layout.regions[index].offset+layout.regions[index].length)index++;
  if(reference[i]===observed[i])continue;
  totalChanged++;
  const r=layout.regions[index];
  if(r&&i>=r.offset){counts.get(r.kind).changedBytes++;classifiedChanged++;}
 }
 return {status:'reference_regions_only',regions:[...counts.values()].sort((a,b)=>a.kind.localeCompare(b.kind)),
   unclassifiedComparedBytes:reference.length-covered,unclassifiedChangedBytes:totalChanged-classifiedChanged,sourceIds:layout.sourceIds.slice(),
   candidateLayoutVerified:false,executionAuthorized:false};
}
module.exports={makeLayout,verifyLayoutChange,validateLayouts,mergeLayout,compareReferenceRegions};
