"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {makePair}=require('./ecu-table-comparison.cjs');
const {deriveTableReviewDraft}=require('./table-review-draft.cjs');
const ids=['a','b','c','d'].map(x=>'asset-ref.'+x.repeat(64)),[a,b,c,d]=ids;
const request={referenceBindingId:a,candidateBindingId:b};
const enc=offset=>({offset,type:'U8',endian:'LE',scaleNumerator:1,biasNumerator:0,denominator:1});
const table=(id,x,y)=>({id,name:{fr:'Scalaire fictif',en:'Synthetic scalar'},rows:1,columns:1,
 values:{unit:'unit',reference:enc(x),candidate:enc(y)},xAxis:null,yAxis:null});
const swap=t=>({...t,values:{unit:t.values.unit,reference:t.values.candidate,candidate:t.values.reference}});
function fixture(){
 const refs=ids.map((_,i)=>({id:'fixture.ref.'+i,controller:{manufacturer:'Fixture',family:'Family',module:'ECM',hardwarePartNumber:'HW'},
  software:{osId:'OS'},variantIds:['fixture.variant'],sourceIds:['fixture.source']}));
 const corpus={sources:[{id:'fixture.source'}],ecu_references:refs,
  ecu_binary_objects:ids.map((_,i)=>({id:'object.'+i,sizeBytes:32})),
  ecu_asset_bindings:ids.map((id,i)=>({id,objectId:'object.'+i,kind:'calibration',format:'bin',referenceIds:[refs[i].id],executionAuthorized:false})),
  ecu_table_pairs:[]};
 const pair=(x,y,tables,sourceIds=['fixture.source'])=>makePair({referenceBindingId:x,candidateBindingId:y,
  referenceSize:32,candidateSize:32,sourceIds,tables:tables.slice().sort((x,y)=>x.id<y.id?-1:1)},corpus);
 corpus.ecu_table_pairs=[pair(c,a,[table('fixture.scalar',8,2)]),pair(b,c,[table('fixture.scalar',4,8)])];
 return {corpus,pair};
}
test('exact intermediate encodings create review-only draft in canonical orientation',()=>{
 const {corpus}=fixture(),report=deriveTableReviewDraft(corpus,{referenceBindingId:b,candidateBindingId:a});
 assert.equal(report.status,'draft_available');
 assert.deepEqual(report.input.tables,[table('fixture.scalar',2,4)]);
 assert.deepEqual(report.input.sourceIds,['fixture.source']);assert.equal(report.evidence[0].witnesses[0].viaBindingId,c);
 assert.equal(report.evidence[0].witnesses.length,1);assert.equal(report.independentReviewRequired,true);
 assert.equal(report.documentaryDefinitionsVerified,false);assert.equal(report.publicationAuthorized,false);
 assert(!Object.hasOwn(report,'assessment'));assert.equal(corpus.ecu_table_pairs.length,2);
});
test('existing reviewed tables are preserved and exact replays produce no draft',()=>{
 const {corpus,pair}=fixture();
 corpus.ecu_table_pairs.push(pair(a,b,[table('fixture.existing',12,16)]));
 let report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.status,'draft_available');
 assert.deepEqual(report.input.tables,[table('fixture.existing',12,16),table('fixture.scalar',2,4)]);
 assert.equal(report.evidence.length,1);
 corpus.ecu_table_pairs[2]=pair(a,b,report.input.tables);
 report=deriveTableReviewDraft(corpus,request);assert.equal(report.status,'no_unambiguous_additions');assert.equal(report.input,null);
});
test('different intermediary encoding, conflicting witnesses or duplicate geometry are held',()=>{
 const {corpus,pair}=fixture();
 corpus.ecu_table_pairs[1]=pair(b,c,[table('fixture.scalar',4,9)]);
 let report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.input,null);assert.equal(report.held[0].tableId,'fixture.scalar');
 corpus.ecu_table_pairs[1]=pair(b,c,[table('fixture.scalar',4,8)]);
 corpus.ecu_table_pairs.push(pair(a,d,[table('fixture.scalar',3,10)]),pair(d,b,[table('fixture.scalar',10,4)]));
 report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.input,null);assert.equal(report.held.length,1);
 corpus.ecu_table_pairs.splice(2,2);
 corpus.ecu_table_pairs.push(pair(a,b,[table('fixture.alias',2,4)]));
 report=deriveTableReviewDraft(corpus,request);assert.equal(report.input,null);assert.equal(report.held[0].tableId,'fixture.scalar');
});
test('ambiguous direction is excluded and a triple without common variant is not composed',()=>{
 const {corpus,pair}=fixture();
 corpus.ecu_table_pairs.push(pair(a,c,[swap(corpus.ecu_table_pairs[0].tables[0])]));
 let report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.input,null);assert.equal(report.ambiguousIntermediateCount,1);
 corpus.ecu_table_pairs.pop();
 // Each pair separately has a common variant, but no variant spans all three.
 corpus.ecu_references[0].variantIds=['fixture.ab','fixture.ac'];
 corpus.ecu_references[1].variantIds=['fixture.ab','fixture.bc'];
 corpus.ecu_references[2].variantIds=['fixture.ac','fixture.bc'];
 report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.input,null);assert.equal(report.scopeExcludedCount,1);
});
test('two exact witnesses corroborate a draft without creating independent attestations',()=>{
 const {corpus,pair}=fixture();
 corpus.ecu_table_pairs.push(pair(a,d,[table('fixture.scalar',2,10)]),pair(d,b,[table('fixture.scalar',10,4)]));
 const report=deriveTableReviewDraft(corpus,request);
 assert.deepEqual(report.input.tables,[table('fixture.scalar',2,4)]);
 assert.equal(report.evidence[0].witnesses.length,2);
 assert.equal(report.documentaryDefinitionsVerified,false);
});

test('alias bindings of the same intermediate object never inflate documentary witnesses',()=>{
 const {corpus,pair}=fixture();
 corpus.ecu_asset_bindings[3].objectId=corpus.ecu_asset_bindings[2].objectId;
 corpus.ecu_table_pairs.push(pair(a,d,[table('fixture.scalar',2,8)]),pair(d,b,[table('fixture.scalar',8,4)]));
 let report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.intermediateCount,2);
 assert.equal(report.distinctIntermediateObjectCount,1);
 assert.equal(report.aliasIntermediateCount,1);
 assert.equal(report.evidence[0].witnesses.length,1);
 assert.equal(report.evidence[0].witnesses[0].viaBindingId,c);
 // Disagreeing alias paths are still contradictory, not silently ignored.
 corpus.ecu_table_pairs[2]=pair(a,d,[table('fixture.scalar',3,8)]);
 report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.input,null);
 assert.equal(report.held[0].tableId,'fixture.scalar');
});

test('overlap on either endpoint holds new payload definitions without deleting prior definitions',()=>{
 const {corpus,pair}=fixture();
 // Only the reference payload overlaps the old reviewed definition.
 corpus.ecu_table_pairs.push(pair(a,b,[table('fixture.old',2,16)]));
 let report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.input,null);
 assert.equal(report.held[0].tableId,'fixture.scalar');
 assert.equal(corpus.ecu_table_pairs[2].tables[0].id,'fixture.old');
 // Adjacent, nonoverlapping payloads remain eligible.
 corpus.ecu_table_pairs[2]=pair(a,b,[table('fixture.old',3,5)]);
 report=deriveTableReviewDraft(corpus,request);
 assert.equal(report.status,'draft_available');
 assert.deepEqual(report.input.tables.map(t=>t.id),['fixture.old','fixture.scalar']);
});
