"use strict";
// Propose a read-only documentary draft by composing already reviewed
// definitions through the exact same generic intermediary image. No new
// offsets, units, functions or scales are inferred. Never create attestations.
const {inspectReviewTarget}=require('./ecu-table-review.cjs');
const {makePair,validateTablePairs}=require('./ecu-table-comparison.cjs');
const {digest}=require('./ecu-reference.cjs');
const {isDeepStrictEqual}=require('node:util');
const MAX_INTERMEDIATES=32,MAX_TABLES=128,MAX_CELLS=65536;
const WIDTH={U8:1,S8:1,U16:2,S16:2,U32:4,S32:4,F32:4};
const swap=f=>f===null?null:{unit:f.unit,reference:f.candidate,candidate:f.reference};
const orient=(p,first)=>p.referenceBindingId===first?p:{
 ...p,referenceBindingId:p.candidateBindingId,candidateBindingId:p.referenceBindingId,
 referenceSize:p.candidateSize,candidateSize:p.referenceSize,
 tables:p.tables.map(t=>({...t,values:swap(t.values),xAxis:swap(t.xAxis),yAxis:swap(t.yAxis)}))
};
const range=(t,side)=>{
 const e=t.values[side];
 return [e.offset,e.offset+t.rows*t.columns*WIDTH[e.type]];
};
// Two distinct semantic payload definitions overlapping on either endpoint
// are not automatically interchangeable. Shared axes are intentionally
// excluded: legitimate tables may reference the same axis.
function holdOverlappingPayloads(old,candidates,conflicts){
 for(const side of ['reference','candidate']){
  const rows=[...old.values()].map(t=>({id:t.id,span:range(t,side),prior:true}))
   .concat([...candidates.values()].map(r=>({id:r.table.id,span:range(r.table,side),prior:false})))
   .sort((a,b)=>a.span[0]-b.span[0]||a.span[1]-b.span[1]||a.id.localeCompare(b.id));
  let active=[];
  for(const row of rows){
   active=active.filter(r=>r.span[1]>row.span[0]);
   for(const other of active){
    if(row.id===other.id||row.prior&&other.prior)continue;
    if(!row.prior)conflicts.add(row.id);
    if(!other.prior)conflicts.add(other.id);
   }
   active.push(row);
  }
 }
}
function compose(left,right){
 if(left.id!==right.id||left.rows!==right.rows||left.columns!==right.columns||!isDeepStrictEqual(left.name,right.name))return null;
 const fields={};
 for(const k of ['values','xAxis','yAxis']){
  const a=left[k],b=right[k];
  if(a===null||b===null){if(a!==b)return null;fields[k]=null;continue;}
  if(a.unit!==b.unit||!isDeepStrictEqual(a.candidate,b.reference))return null;
  fields[k]={unit:a.unit,reference:structuredClone(a.reference),candidate:structuredClone(b.candidate)};
 }
 if(left.columns>1&&fields.xAxis===null||left.rows>1&&fields.yAxis===null)return null;
 return {id:left.id,name:{...left.name},rows:left.rows,columns:left.columns,...fields};
}
function deriveTableReviewDraft(corpus,request){
 const target=inspectReviewTarget(corpus,request);
 const base={schema:'camarodiag-documentary-draft-v1',target,independentReviewRequired:true,
  documentaryDefinitionsVerified:false,executionAuthorized:false,publicationAuthorized:false};
 if(target.status==='ambiguous_existing_pair')return {...base,status:'review_required',reason:'ambiguous_existing_pair',input:null,evidence:[],held:[],truncated:false};
 const pairs=validateTablePairs(corpus),a=target.referenceBindingId,b=target.candidateBindingId;
 const prior=pairs.get(a+'\0'+b),old=new Map((prior?.tables??[]).map(t=>[t.id,t]));
 const neighbours=id=>{
  const result=new Set();
  for(const p of pairs.values()){
   if(p.referenceBindingId===id)result.add(p.candidateBindingId);
   if(p.candidateBindingId===id)result.add(p.referenceBindingId);
  }
  return result;
 };
 const uniquePair=(x,y)=>{
  const forward=pairs.get(x+'\0'+y),reverse=pairs.get(y+'\0'+x);
  return forward&&reverse?null:forward??reverse??null;
 };
 const rightNeighbours=neighbours(b);
 const bindings=new Map((corpus.ecu_asset_bindings??[]).map(b=>[b.id,b])),refs=new Map((corpus.ecu_references??[]).map(r=>[r.id,r]));
 const endpoints=new Set([bindings.get(a).objectId,bindings.get(b).objectId]);
 const rawIntermediates=[...neighbours(a)].filter(x=>x!==a&&x!==b&&rightNeighbours.has(x)).sort();
 // Different binding IDs can point to the exact same generic object.
 // An endpoint alias is not an intermediary. Prioritize distinct objects
 // within the bounded scan, but examine remaining aliases for conflicts.
 const seenObjects=new Set(),distinct=[],aliases=[];
 for(const id of rawIntermediates){
  const objectId=bindings.get(id).objectId;
  if(endpoints.has(objectId))continue;
  if(seenObjects.has(objectId))aliases.push(id);
  else{seenObjects.add(objectId);distinct.push(id);}
 }
 const intermediates=[...distinct,...aliases];
 const candidates=new Map(),conflicts=new Set();
 const scopeCache=new Map();
 function scopes(bindingId,sourceId){
  const key=JSON.stringify([bindingId,sourceId]);
  if(!scopeCache.has(key)){
   const result=new Set();
   for(const id of bindings.get(bindingId).referenceIds){
    const r=refs.get(id);
    if(!r?.controller.hardwarePartNumber||!r.software.osId||!r.sourceIds.includes(sourceId))continue;
    for(const v of r.variantIds)result.add(JSON.stringify([r.controller.manufacturer,r.controller.family,r.controller.module,r.controller.hardwarePartNumber,r.software.osId,v]));
   }
   scopeCache.set(key,result);
  }
  return scopeCache.get(key);
 }
 function commonTriple(via,sourceId){
  const sets=[scopes(a,sourceId),scopes(via,sourceId),scopes(b,sourceId)].sort((x,y)=>x.size-y.size);
  for(const key of sets[0])if(sets[1].has(key)&&sets[2].has(key))return true;
  return false;
 }
 let examined=0,ambiguousIntermediateCount=0,scopeExcludedCount=0,truncated=intermediates.length>MAX_INTERMEDIATES;
 for(const via of intermediates.slice(0,MAX_INTERMEDIATES)){
  const p=uniquePair(a,via),q=uniquePair(via,b);
  if(!p||!q){ambiguousIntermediateCount++;continue;}
  const shared=p.sourceIds.filter(s=>q.sourceIds.includes(s)&&target.sourceIds.includes(s)&&commonTriple(via,s));
  if(!shared.length){scopeExcludedCount++;continue;}
  examined++;
  const left=orient(p,a),right=orient(q,via),rightTables=new Map(right.tables.map(t=>[t.id,t]));
  for(const t of left.tables){
   const other=rightTables.get(t.id);if(!other)continue;
   const candidate=compose(t,other);
   if(!candidate){conflicts.add(t.id);continue;}
   if(old.has(t.id)){
    if(!isDeepStrictEqual(old.get(t.id),candidate))conflicts.add(t.id);
    continue;
   }
   const hash=digest(candidate),previous=candidates.get(t.id);
   if(previous&&previous.hash!==hash){conflicts.add(t.id);continue;}
   const row=previous??{hash,table:candidate,witnesses:[],witnessObjects:new Set()};
   const objectId=bindings.get(via).objectId;
   // Count a repeated object only once. Never combine source IDs from
   // different alias paths into a fabricated documentary witness.
   if(!row.witnessObjects.has(objectId)){
    row.witnessObjects.add(objectId);
    row.witnesses.push({viaBindingId:via,leftPairId:p.id,rightPairId:q.id,sourceIds:shared.slice()});
   }
   candidates.set(t.id,row);
  }
 }
 holdOverlappingPayloads(old,candidates,conflicts);
 const tables=[...old.values()],evidence=[],sourceIds=new Set(prior?.sourceIds??[]);
 let cells=tables.reduce((n,t)=>n+t.rows*t.columns,0);
 for(const id of [...candidates.keys()].sort()){
  if(conflicts.has(id))continue;
  const row=candidates.get(id),newSources=new Set([...sourceIds,...row.witnesses.flatMap(w=>w.sourceIds)]);
  if(tables.length>=MAX_TABLES||cells+row.table.rows*row.table.columns>MAX_CELLS||newSources.size>8){truncated=true;continue;}
  tables.push(row.table);cells+=row.table.rows*row.table.columns;
  for(const s of newSources)sourceIds.add(s);
  evidence.push({tableId:id,witnesses:row.witnesses});
 }
 const held=[...conflicts].sort().slice(0,MAX_TABLES).map(tableId=>({tableId,reason:'competing_documentary_definition'}));
 if(conflicts.size>held.length)truncated=true;
 let input=null;
 if(evidence.length){
  input={referenceBindingId:a,candidateBindingId:b,referenceSize:target.referenceSize,candidateSize:target.candidateSize,
   sourceIds:[...sourceIds].sort(),tables:tables.sort((x,y)=>x.id<y.id?-1:x.id>y.id?1:0)};
  makePair(input,corpus);
 }
 return {...base,status:input?'draft_available':'no_unambiguous_additions',intermediateCount:intermediates.length,
  distinctIntermediateObjectCount:distinct.length,aliasIntermediateCount:aliases.length,
  endpointAliasExcludedCount:rawIntermediates.length-intermediates.length,
  examinedIntermediateCount:examined,ambiguousIntermediateCount,scopeExcludedCount,truncated,input,evidence,held};
}
module.exports={deriveTableReviewDraft};
