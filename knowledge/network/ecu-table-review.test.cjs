"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {digest}=require('./ecu-reference.cjs');
const {makePair,mergeTablePair,mergeTablePairExtension,validateTablePairs}=require('./ecu-table-comparison.cjs');
const {inspectReviewTarget,enqueueTableReview}=require('./ecu-table-review.cjs');
const a='asset-ref.'+'a'.repeat(64),b='asset-ref.'+'b'.repeat(64);
const request={referenceBindingId:a,candidateBindingId:b};
const flags=Object.fromEntries(['trustedEvaluator','bothImagesInspected','definitionsDocumented','axesAndUnitsVerified','scopeVerified','privacyCleared','rightsCleared','noExecutableInstructions'].map(k=>[k,true]));
const enc=offset=>({offset,type:'U8',endian:'LE',scaleNumerator:1,biasNumerator:0,denominator:1});
const table=(id,offset)=>({id,name:{fr:'Scalaire fictif',en:'Synthetic scalar'},rows:1,columns:1,values:{unit:'unit',reference:enc(offset),candidate:enc(offset+1)},xAxis:null,yAxis:null});
function fixture(){
 const reference={id:'fixture.ref',controller:{manufacturer:'Fixture',family:'Family',module:'ECM',hardwarePartNumber:'HW'},software:{osId:'OS'},variantIds:['fixture.variant'],sourceIds:['fixture.source']};
 const corpus={ecu_references:[reference],ecu_binary_objects:[{id:'object.a',sizeBytes:32},{id:'object.b',sizeBytes:32}],
  ecu_asset_bindings:[[a,'object.a'],[b,'object.b']].map(([id,objectId])=>({id,objectId,kind:'calibration',format:'bin',referenceIds:[reference.id],executionAuthorized:false}))};
 const input={...request,referenceSize:32,candidateSize:32,sourceIds:['fixture.source'],tables:[table('fixture.a',0)]};
 const create={kind:'ecu_table_pair',input,assessment:{...flags,pairDigest:makePair(input,corpus).id.slice(11)}};
 return {corpus,create};
}
function extend(corpus,extra=table('fixture.b',4)){
 const prior=corpus.ecu_table_pairs[0],{id,schema,executionAuthorized,...input}=structuredClone(prior);
 input.tables.push(extra);input.tables.sort((a,b)=>a.id.localeCompare(b.id));
 return {kind:'ecu_table_pair_extension',expectedPairId:id,input,assessment:{...flags,
  extensionDigest:digest({expectedPairId:id,pairId:makePair(input,corpus).id})}};
}
const sealExtension=(c,x)=>{x.assessment.extensionDigest=digest({expectedPairId:x.expectedPairId,pairId:makePair(x.input,c).id});return x;};
test('new pair review is canonical and cannot accept a local fingerprint',()=>{
 const {corpus}=fixture();
 assert.deepEqual(inspectReviewTarget(corpus,request),inspectReviewTarget(corpus,{referenceBindingId:b,candidateBindingId:a}));
 assert.equal(inspectReviewTarget(corpus,request).status,'new_pair');
 assert.throws(()=>inspectReviewTarget(corpus,{...request,localDigest:'private'}),/invalid_table_review/);
});
test('extension is additive and idempotent',()=>{
 const {corpus,create}=fixture(),initial=mergeTablePair(corpus,create).corpus,change=extend(initial);
 const next=mergeTablePairExtension(initial,change);
 assert(next.changed);assert.equal(next.corpus.ecu_table_pairs.length,1);
 assert.equal(next.corpus.ecu_table_pairs[0].tables.length,2);
 assert.deepEqual(next.corpus.ecu_table_pairs[0].tables[0],initial.ecu_table_pairs[0].tables[0]);
 assert.equal(mergeTablePairExtension(next.corpus,change).changed,false);
 assert.equal(validateTablePairs(next.corpus).size,1);
});
test('duplicate geometry, removed prior tables and stale attestations fail closed',()=>{
 const {corpus,create}=fixture(),initial=mergeTablePair(corpus,create).corpus;
 assert.throws(()=>mergeTablePairExtension(initial,extend(initial,table('fixture.alias',0))),/record_conflict/);
 const modified=extend(initial);modified.input.tables[0].name.fr='Modification';
 assert.throws(()=>mergeTablePairExtension(initial,sealExtension(initial,modified)),/record_conflict/);
 const removed=extend(initial);removed.input.tables.shift();
 assert.throws(()=>mergeTablePairExtension(initial,sealExtension(initial,removed)),/record_conflict/);
 const change=extend(initial),other=extend(initial,table('fixture.c',8));
 const next=mergeTablePairExtension(initial,change).corpus;
 assert.throws(()=>mergeTablePairExtension(next,other),/record_conflict/);
 assert.throws(()=>mergeTablePairExtension(initial,{...change,assessment:{...change.assessment,rightsCleared:false}}),/table_pair_review_required/);
});
test('reverse exact replay is deduplicated and conflicting reverse is refused',()=>{
 const {corpus,create}=fixture(),initial=mergeTablePair(corpus,create).corpus;
 const input={...create.input,referenceBindingId:b,candidateBindingId:a,tables:create.input.tables.map(t=>({...t,
  values:{unit:t.values.unit,reference:t.values.candidate,candidate:t.values.reference}}))};
 const reverse={...create,input,assessment:{...flags,pairDigest:makePair(input,initial).id.slice(11)}};
 assert.equal(mergeTablePair(initial,reverse).changed,false);
 reverse.input.tables[0].name.fr='Autre définition';
 reverse.assessment.pairDigest=makePair(reverse.input,initial).id.slice(11);
 assert.throws(()=>mergeTablePair(initial,reverse),/record_conflict/);
 const legacy={...initial,ecu_table_pairs:[...initial.ecu_table_pairs,makePair(reverse.input,initial)]};
 assert.equal(inspectReviewTarget(legacy,request).status,'ambiguous_existing_pair');
 assert.throws(()=>mergeTablePairExtension(legacy,extend(initial)),/record_conflict/);
});
test('intake routes only independently reviewed changes and exact replay needs no queue',async()=>{
 const {corpus,create}=fixture();let calls=0;
 const queue={enqueueReviewed:async()=>{calls++;return {status:'pending'};}};
 const submit=(c,change)=>enqueueTableReview({corpus:c,request,change,queue,jobId:'fixture'});
 assert.deepEqual(await submit(corpus,create),{status:'pending'});
 const initial=mergeTablePair(corpus,create).corpus;
 const extension=extend(initial);
 assert.deepEqual(await submit(initial,extension),{status:'pending'});
 await assert.rejects(submit(initial,extend(initial,table('fixture.alias',0))),/record_conflict/);
 await assert.rejects(submit(initial,{...extension,assessment:{...extension.assessment,privacyCleared:false}}),/table_pair_review_required/);
 assert.deepEqual(await submit(mergeTablePairExtension(initial,extension).corpus,extension),{status:'already_integrated'});
 assert.equal(calls,2);
});

test('coverage is satisfied only by a newer signed release containing the requested pair',()=>{
 const {captureBaseline,createCoverageResolver}=require('./table-review-coverage.cjs');
 const {corpus,create}=fixture(),baseline=captureBaseline(corpus,10,request);
 assert.equal(baseline.pairId,null);assert.deepEqual(baseline.tableIds,[]);
 const next=mergeTablePair(corpus,create).corpus;
 assert.equal(createCoverageResolver(next,10)(baseline,request),null);
 assert.equal(createCoverageResolver(next,9)(baseline,request),null);
 assert.equal(createCoverageResolver(corpus,11)(baseline,request),null);
 assert.deepEqual(createCoverageResolver(next,11)(baseline,request),{sequence:11,addedTableCount:1});
 assert.equal(createCoverageResolver(next,11)(null,request),null);
 assert.throws(()=>createCoverageResolver(next,11)(baseline,{...request,candidateBindingId:'asset-ref.'+'c'.repeat(64)}),/invalid_table_review_baseline/);
});
test('existing coverage baseline requires an additive extension preserving the exact prior definitions and sources',()=>{
 const {captureBaseline,createCoverageResolver}=require('./table-review-coverage.cjs');
 const {corpus,create}=fixture(),initial=mergeTablePair(corpus,create).corpus;
 const baseline=captureBaseline(initial,10,request),change=extend(initial),next=mergeTablePairExtension(initial,change).corpus;
 assert.equal(createCoverageResolver(initial,11)(baseline,request),null);
 assert.deepEqual(createCoverageResolver(next,11)(baseline,request),{sequence:11,addedTableCount:1});
 const replacement=structuredClone(change.input);replacement.tables[0].name.fr='Autre définition';
 const changed={...initial,ecu_table_pairs:[makePair(replacement,initial)]};
 assert.equal(createCoverageResolver(changed,11)(baseline,request),null);
 const removed=structuredClone(change.input);removed.tables.shift();
 assert.equal(createCoverageResolver({...initial,ecu_table_pairs:[makePair(removed,initial)]},11)(baseline,request),null);
 const {referenceBindingId,candidateBindingId,referenceSize,candidateSize,sourceIds,tables}=change.input;
 const swap=f=>f===null?null:{unit:f.unit,reference:f.candidate,candidate:f.reference};
 const reversed=makePair({referenceBindingId:candidateBindingId,candidateBindingId:referenceBindingId,referenceSize:candidateSize,candidateSize:referenceSize,
  sourceIds,tables:tables.map(t=>({...t,values:swap(t.values),xAxis:swap(t.xAxis),yAxis:swap(t.yAxis)}))},initial);
 assert.deepEqual(createCoverageResolver({...initial,ecu_table_pairs:[reversed]},11)(baseline,request),{sequence:11,addedTableCount:1});
 const ambiguous={...next,ecu_table_pairs:[...next.ecu_table_pairs,reversed]};
 assert.equal(createCoverageResolver(ambiguous,11)(baseline,request),null);
 assert.equal(captureBaseline(ambiguous,11,request),null);
});

test('numeric preflight requires exact generic images and reports shape checks without values',()=>{
 const {inspectPairNumerics}=require('./ecu-table-comparison.cjs');
 const {createHash}=require('node:crypto');
 const {corpus,create}=fixture(),left=Buffer.alloc(32),right=Buffer.alloc(32);
 left.set([1,2,3,4],0);right.set([5,6,7,8],1);
 left.set([10,20],8);right.set([11,21],9);
 left.set([30,40],12);right.set([31,41],13);
 const refresh=()=>{corpus.ecu_binary_objects[0].sha256=createHash('sha256').update(left).digest('hex');
  corpus.ecu_binary_objects[1].sha256=createHash('sha256').update(right).digest('hex');};
 refresh();
 const field=(x,y)=>({unit:'unit',reference:enc(x),candidate:enc(y)});
 const grid={...table('fixture.grid',0),rows:2,columns:2,xAxis:field(8,9),yAxis:field(12,13)};
 const input={...create.input,tables:[grid]};
 const report=inspectPairNumerics(corpus,input,left,right);
 assert.equal(report.passedCount,1);assert.equal(report.rows[0].axesComplete,true);
 assert.equal(report.documentaryDefinitionsVerified,false);assert.equal(report.publicationAuthorized,false);
 assert(!JSON.stringify(report).includes('offset'));assert(!JSON.stringify(report).includes('candidateMin'));
 const modified=Buffer.from(right);modified[0]^=1;
 assert.throws(()=>inspectPairNumerics(corpus,input,left,modified),/asset_hash_mismatch/);
 assert.equal(inspectPairNumerics(corpus,{...input,tables:[{...grid,xAxis:null}]},left,right).rows[0].passed,false);
 const overlap={...grid,xAxis:field(0,1)};
 assert.equal(inspectPairNumerics(corpus,{...input,tables:[overlap]},left,right).rows[0].referenceStatus,'overlapping_fields');
 right[10]=right[9];refresh();
 assert.equal(inspectPairNumerics(corpus,input,left,right).rows[0].candidateStatus,'non_monotonic_axis');
 const float={...grid,xAxis:field(8,9),values:{unit:'unit',reference:{...enc(0),type:'F32'},candidate:{...enc(1),type:'F32'}},rows:1,columns:1,xAxis:null,yAxis:null};
 right.writeFloatLE(NaN,1);refresh();
 assert.equal(inspectPairNumerics(corpus,{...input,tables:[float]},left,right).rows[0].candidateStatus,'invalid_numeric_data');
 assert.throws(()=>inspectPairNumerics(corpus,input,left,right,{guard:()=>{throw Error('cancelled');}}),/cancelled/);
});
test('review preflight inspects only additions and exact replays need no download',async()=>{
 const {preflightTableReview}=require('./ecu-table-review.cjs'),{createHash}=require('node:crypto');
 const {corpus,create}=fixture(),left=Buffer.alloc(32),right=Buffer.alloc(32,1);
 corpus.ecu_binary_objects[0].sha256=createHash('sha256').update(left).digest('hex');
 corpus.ecu_binary_objects[1].sha256=createHash('sha256').update(right).digest('hex');
 const initial=mergeTablePair(corpus,create).corpus,change=extend(initial),calls=[];
 const reader={withAsset:async(id,cached,consume,signal)=>{
  signal?.throwIfAborted();calls.push(id);
  const plain=Buffer.from(id===a?left:right);
  try{return await consume({plain});}finally{plain.fill(0);}
 }};
 const result=await preflightTableReview({corpus:initial,request,change,reader});
 assert.equal(result.status,'numeric_preflight_passed');assert.equal(result.report.tableCount,1);
 assert.equal(result.report.rows[0].tableId,'fixture.b');assert.deepEqual(calls,[a,b]);
 const published=mergeTablePairExtension(initial,change).corpus;
 assert.deepEqual(await preflightTableReview({corpus:published,request,change,reader}),{status:'already_integrated'});
 assert.deepEqual(calls,[a,b]);
});
