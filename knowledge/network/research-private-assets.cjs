"use strict";
// Trusted private intake only. Exact digest lookup and aggregate local
// inspection; neither unreviewed fingerprints nor bytes leave this host.
const {createHash}=require('node:crypto');
const {hierarchy}=require('./ecu-asset-library.cjs');
const {createAssetIdentifier}=require('./asset-identification.cjs');
const {inspectBinary}=require('./binary-structure.cjs');
const {compareLocal}=require('./knowledge-orchestrator.cjs');
const {compareCohort,MAX_FILE_BYTES}=require('./calibration-cohort.cjs');
const MAX=64*1024*1024;
const fail=code=>{throw Object.assign(Error(code),{code});};
const allowed=new Set(['unknown','firmware','calibration','definition']);
function check(bytes,record){
 if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX||
    !allowed.has(record?.metadata?.kindHint)||record.sizeBytes!==bytes.length||
    typeof record.objectId!=='string'||! /^[a-f0-9]{64}$/.test(record.objectId)||
    createHash('sha256').update(bytes).digest('hex')!==record.objectId)fail('invalid_private_asset');
}
const flags={physicalOriginVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false,independentReviewRequired:true};
function inspectPrivateAsset(bytes,record,corpus,sequence,{vehicle}={}){
 check(bytes,record);
 if(!Number.isSafeInteger(sequence)||sequence<1)fail('invalid_private_asset');
 const objects=corpus.ecu_binary_objects??[],bindings=corpus.ecu_asset_bindings??[];
 const exact=objects.find(o=>o.sha256===record.objectId&&o.sizeBytes===bytes.length);
 const sameSize=objects.filter(o=>o.sizeBytes===bytes.length).length;
 const exactBindings=exact?bindings.filter(b=>b.objectId===exact.id):[];
 const paths=exact?hierarchy(corpus).filter(r=>r.objectId===exact.id):[];
 const scope=vehicle===undefined?null:createAssetIdentifier(corpus)(bytes,vehicle);
 return {schema:'camarodiag-private-asset-review-v1',recordId:record.recordId,sequence,
  sizeBytes:bytes.length,formatHint:record.formatHint,kindHint:record.metadata.kindHint,
  status:exact?'signed_catalogue_digest_match':'unknown_binary_identity',
  catalogueDigestMatched:!!exact,sameSizeCatalogueObjectCount:sameSize,
  exactBindingCount:exactBindings.length,bindingKinds:[...new Set(exactBindings.map(b=>b.kind))].sort(),
  documentedPathCount:paths.length,documentedPaths:paths.slice(0,100).map(p=>({path:p.path,bindingIds:p.bindingIds,referenceIds:p.referenceIds})),
  pathListTruncated:paths.length>100,scopeSearch:scope,...flags};
}
function inspectPrivateStructure(bytes,record,{signal}={}){
 check(bytes,record);
 // A recognized text/document/archive format is not a raw binary image.
 if(record.formatHint!=='unknown'||!['firmware','calibration','unknown'].includes(record.metadata.kindHint))fail('raw_binary_review_required');
 const guard=()=>signal?.throwIfAborted();guard();
 const structure=inspectBinary(bytes,{guard});guard();
 return {schema:'camarodiag-private-asset-structure-v1',recordId:record.recordId,structure,...flags};
}
function endAlignedOverlap(left,right){
 if(left.length===right.length)return null;
 const [short,long]=left.length<right.length?[left,right]:[right,left];
 const delta=long.length-short.length;
 // Only a bounded boundary-alignment hypothesis; never normalize bytes.
 if(delta>4096)return null;
 let changedBytes=0;
 for(let i=0;i<short.length;i++)if(short[i]!==long[i+delta])changedBytes++;
 return {comparedBytes:short.length,changedBytes,uncomparedBytes:delta,identicalOverlap:changedBytes===0,equivalenceVerified:false};
}
function comparePrivateAssets(left,a,right,b){
 check(left,a);check(right,b);
 if(a.formatHint!=='unknown'||b.formatHint!=='unknown')fail('raw_binary_review_required');
 return {schema:'camarodiag-private-asset-comparison-v1',referenceRecordId:a.recordId,candidateRecordId:b.recordId,
  comparison:compareLocal(left,right),endAlignedOverlap:endAlignedOverlap(left,right),...flags};
}
async function compareIntake(store,referenceId,candidateId){
 // A copy survives the first trusted callback, then is wiped regardless
 // of the second read. The store verifies both exact content identities.
 let reference,record;
 try{
  await store.withBytes(referenceId,(bytes,r)=>{check(bytes,r);reference=Buffer.from(bytes);record=structuredClone(r);});
  return await store.withBytes(candidateId,(bytes,r)=>comparePrivateAssets(reference,record,bytes,r));
 }finally{reference?.fill(0);}
}
async function compareIntakeCohort(store,referenceId,candidateIds,{signal}={}){
 const ids=[referenceId,...(Array.isArray(candidateIds)?candidateIds:[])];
 if(!Array.isArray(candidateIds)||candidateIds.length<2||candidateIds.length>3||
    ids.some(id=>typeof id!=='string'||! /^[a-f0-9]{64}$/.test(id))||new Set(ids).size!==ids.length||
    typeof store?.withBytes!=='function')fail('invalid_private_asset');
 const buffers=[],objects=new Set();
 const guard=()=>signal?.throwIfAborted();
 try{
  for(const id of ids){
   guard();
   await store.withBytes(id,(bytes,record)=>{
    guard();check(bytes,record);
    if(record.formatHint!=='unknown'||!['unknown','calibration'].includes(record.metadata.kindHint)||
       bytes.length>MAX_FILE_BYTES||objects.has(record.objectId)||
       buffers.length&&buffers[0].length!==bytes.length)fail('invalid_calibration_cohort');
    objects.add(record.objectId);buffers.push(Buffer.from(bytes));
   });
  }
  guard();
  return {schema:'camarodiag-private-asset-cohort-v1',comparison:compareCohort(buffers[0],buffers.slice(1),{guard}),...flags};
 }finally{buffers.forEach(b=>b.fill(0));objects.clear();}
}
module.exports={inspectPrivateAsset,inspectPrivateStructure,comparePrivateAssets,compareIntake,compareIntakeCohort};
