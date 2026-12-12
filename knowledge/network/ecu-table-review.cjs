"use strict";
// Server-only preparation of a documentary review. This is not an ingestion
// endpoint. Only signed catalogue binding IDs and independently sourced
// definitions are eligible; no user snapshot, free text or local file digest.
const {makePair,validateTablePairs,verifyTablePairChange,verifyTablePairExtension,mergeTablePairExtension,inspectPairNumerics}=require('./ecu-table-comparison.cjs');
const {digest}=require('./ecu-reference.cjs');
const ID=/^asset-ref\.[a-f0-9]{64}$/;
function fail(code){throw Object.assign(Error(code),{code});}
function exact(x,keys){if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).sort().join(',')!==keys.slice().sort().join(','))fail('invalid_table_review');}
function inspectReviewTarget(corpus,request){
 exact(request,['referenceBindingId','candidateBindingId']);
 const a=request.referenceBindingId,b=request.candidateBindingId;
 if(typeof a!=='string'||typeof b!=='string'||!ID.test(a)||!ID.test(b)||a===b)fail('invalid_table_review');
 const bindings=new Map((corpus.ecu_asset_bindings??[]).map(x=>[x.id,x]));
 const objects=new Map((corpus.ecu_binary_objects??[]).map(x=>[x.id,x]));
 const refs=new Map((corpus.ecu_references??[]).map(x=>[x.id,x]));
 const resolve=id=>{
  const binding=bindings.get(id),object=binding&&objects.get(binding.objectId);
  if(!binding||!object||binding.kind!=='calibration'||binding.format!=='bin'||binding.executionAuthorized!==false)fail('missing_table_reference');
  const references=binding.referenceIds.map(id=>refs.get(id));
  if(references.some(x=>!x))fail('missing_table_reference');
  return {binding,object,references};
 };
 const left=resolve(a),right=resolve(b);
 if(left.object.id===right.object.id)fail('missing_table_reference');
 const scope=r=>JSON.stringify([r.controller.manufacturer,r.controller.family,r.controller.module,r.controller.hardwarePartNumber,r.software.osId]);
 const shared=new Set();
 for(const x of left.references)for(const y of right.references){
  if(x.controller.hardwarePartNumber&&x.software.osId&&scope(x)===scope(y)&&x.variantIds.some(v=>y.variantIds.includes(v)))
   for(const s of x.sourceIds)if(y.sourceIds.includes(s))shared.add(s);
 }
 if(!shared.size)fail('missing_table_reference');
 const pairs=validateTablePairs(corpus),forward=pairs.get(a+'\0'+b),reverse=pairs.get(b+'\0'+a);
 const prior=forward??reverse;
 const orientation=prior?[prior.referenceBindingId,prior.candidateBindingId]:[a,b].sort();
 return {schema:'camarodiag-table-review-target-v1',status:forward&&reverse?'ambiguous_existing_pair':prior?'extension_available':'new_pair',
  referenceBindingId:orientation[0],candidateBindingId:orientation[1],
  referenceSize:objects.get(bindings.get(orientation[0]).objectId).sizeBytes,
  candidateSize:objects.get(bindings.get(orientation[1]).objectId).sizeBytes,
  sourceIds:[...shared].sort(),expectedPairId:prior?.id??null,
  existingTableIds:prior?.tables.map(t=>t.id)??[],independentReviewRequired:true,publicationAuthorized:false};
}
// A reviewed definition is supplied by the independent evaluator, not
// synthesized from a client report. This function merely checks the binding
// and routes an already-attested change to the existing publication queue.
function prepareTableReview(corpus,request,change){
 const target=inspectReviewTarget(corpus,request);
 if(target.status==='ambiguous_existing_pair')return {status:'review_required',reason:'ambiguous_existing_pair'};
 if(!change)fail('invalid_table_review');
 const input=change.input;
 if(input?.referenceBindingId!==target.referenceBindingId||input.candidateBindingId!==target.candidateBindingId)fail('invalid_table_review');
 if(input.sourceIds?.some(s=>!target.sourceIds.includes(s)))fail('missing_table_reference');
 const pair=makePair(input,corpus);
 if(target.expectedPairId===null){
  verifyTablePairChange(change,corpus);
 }else{
  // Exact replays already present in the signed corpus are no-ops.
  if(pair.id===target.expectedPairId){
   if(change.kind==='ecu_table_pair_extension')verifyTablePairExtension(change,corpus);
   else verifyTablePairChange(change,corpus);
   return {status:'already_integrated'};
  }
  if(change.expectedPairId!==target.expectedPairId)fail('record_conflict');
  verifyTablePairExtension(change,corpus);
  // Exercise the same additive validation as the publication worker.
  mergeTablePairExtension(corpus,change);
 }
 const existing=new Set(target.existingTableIds);
 return {status:'prepared',tableIds:pair.tables.filter(t=>!existing.has(t.id)).map(t=>t.id)};
}
async function preflightTableReview({corpus,request,change,reader,signal}){
 const prepared=prepareTableReview(corpus,request,change);
 if(prepared.status!=='prepared')return prepared;
 if(!reader||typeof reader.withAsset!=='function')fail('invalid_table_review');
 const {referenceBindingId,candidateBindingId}=change.input;
 const report=await reader.withAsset(referenceBindingId,undefined,({plain:reference})=>
  reader.withAsset(candidateBindingId,undefined,({plain:candidate})=>
   inspectPairNumerics(corpus,change.input,reference,candidate,{tableIds:prepared.tableIds,guard:()=>signal?.throwIfAborted()}),signal),signal);
 return {status:report.tableCount>0&&report.passedCount===report.tableCount?'numeric_preflight_passed':'review_required',report};
}
async function enqueueTableReview({corpus,request,change,queue,jobId}){
 if(!queue||typeof queue.enqueueReviewed!=='function')fail('invalid_table_review');
 const prepared=prepareTableReview(corpus,request,change);
 if(prepared.status!=='prepared')return prepared;
 return queue.enqueueReviewed(jobId,change);
}
module.exports={inspectReviewTarget,prepareTableReview,preflightTableReview,enqueueTableReview};
