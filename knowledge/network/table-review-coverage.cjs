"use strict";
// A baseline is derived by the trusted host from a verified signed release,
// never from a client or a model. Reconciliation only observes publication.
const {validateTablePairs,makePair}=require('./ecu-table-comparison.cjs');
const {isDeepStrictEqual}=require('node:util');
const PAIR=/^table-pair\.[a-f0-9]{64}$/;
const BINDING=/^asset-ref\.[a-f0-9]{64}$/;
const ID=/^[a-z0-9][a-z0-9.-]{0,159}$/;
const integer=n=>Number.isSafeInteger(n)&&n>0;
const sortedUnique=a=>Array.isArray(a)&&a.every((v,i)=>typeof v==='string'&&ID.test(v)&&(i===0||a[i-1]<v));
function fail(){throw Error('invalid_table_review_baseline');}
function validateBaseline(b,target){
 if(!b||Object.getPrototypeOf(b)!==Object.prototype||Object.keys(b).sort().join(',')!==
  'candidateBindingId,pairId,referenceBindingId,sequence,sourceIds,tableIds'||!integer(b.sequence)||
  !BINDING.test(b.referenceBindingId)||!BINDING.test(b.candidateBindingId)||b.referenceBindingId===b.candidateBindingId||
  !isDeepStrictEqual([b.referenceBindingId,b.candidateBindingId].sort(),[target.referenceBindingId,target.candidateBindingId].sort())||
  !sortedUnique(b.tableIds)||b.tableIds.length>128||!sortedUnique(b.sourceIds)||b.sourceIds.length>8||
  (b.pairId===null?(b.tableIds.length!==0||b.sourceIds.length!==0):
   typeof b.pairId!=='string'||!PAIR.test(b.pairId)||!b.tableIds.length||!b.sourceIds.length))fail();
 return {sequence:b.sequence,referenceBindingId:b.referenceBindingId,candidateBindingId:b.candidateBindingId,
  pairId:b.pairId,tableIds:b.tableIds.slice(),sourceIds:b.sourceIds.slice()};
}
function captureBaseline(corpus,sequence,target){
 const {inspectReviewTarget}=require('./ecu-table-review.cjs');
 const t=inspectReviewTarget(corpus,target);
 if(t.status==='ambiguous_existing_pair')return null;
 const pair=validateTablePairs(corpus).get(t.referenceBindingId+'\0'+t.candidateBindingId);
 return validateBaseline({sequence,referenceBindingId:t.referenceBindingId,candidateBindingId:t.candidateBindingId,
  pairId:pair?.id??null,tableIds:pair?.tables.map(x=>x.id)??[],sourceIds:pair?.sourceIds??[]},target);
}
function createCoverageResolver(corpus,sequence){
 if(!integer(sequence))fail();
 const pairs=validateTablePairs(corpus);
 return (baseline,target)=>{
  if(baseline==null)return null; // Legacy requests have no provable baseline.
  const b=validateBaseline(baseline,target);
  if(sequence<=b.sequence)return null;
  const forward=pairs.get(b.referenceBindingId+'\0'+b.candidateBindingId);
  const reverse=pairs.get(b.candidateBindingId+'\0'+b.referenceBindingId);
  if(forward&&reverse||!forward&&!reverse)return null;
  const pair=forward??reverse;
  if(b.pairId!==null){
   if(pair.id===b.pairId||pair.tables.length<=b.tableIds.length||b.sourceIds.some(s=>!pair.sourceIds.includes(s)))return null;
   // Reconstruct the prior exact definition using its original orientation
   // and sources. A change to an existing table must never count as coverage.
   const oldIds=new Set(b.tableIds);
   const tables=pair.tables.filter(t=>oldIds.has(t.id));
   if(tables.length!==b.tableIds.length)return null;
   const swap=f=>f===null?null:{unit:f.unit,reference:f.candidate,candidate:f.reference};
   const previous=makePair({referenceBindingId:b.referenceBindingId,candidateBindingId:b.candidateBindingId,
    referenceSize:forward?pair.referenceSize:pair.candidateSize,candidateSize:forward?pair.candidateSize:pair.referenceSize,
    sourceIds:b.sourceIds,tables:forward?tables:tables.map(t=>({...t,values:swap(t.values),xAxis:swap(t.xAxis),yAxis:swap(t.yAxis)}))});
   if(previous.id!==b.pairId)return null;
  }
  return {sequence,addedTableCount:pair.tables.length-b.tableIds.length};
 };
}
module.exports={validateBaseline,captureBaseline,createCoverageResolver};
