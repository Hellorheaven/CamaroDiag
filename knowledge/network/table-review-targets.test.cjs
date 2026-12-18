"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {digest}=require('./ecu-reference.cjs'),{makePair}=require('./ecu-table-comparison.cjs');
const {listTableReviewTargets,listFlexFuelReviewScopes,selectFlexFuelReviewTargets,flexFuelReviewCoverage}=require('./table-review-targets.cjs');
const ids=['a','b','c','d','e'].map(x=>'asset-ref.'+x.repeat(64));
const variant={scope_status:'documented_scope',make:'Fixture',model:'Model',model_year:{from:2012,to:2013},powertrain:{engine_codes:['Engine'],fuels:['gasoline']}};
const variantId='variant.'+digest(variant);
const vehicle={make:'Fixture',model:'Model',year:2013,engine:'Engine',fuel:'gasoline'};
function fixture(){
 const refs=ids.map((_,i)=>({id:'fixture.ref.'+i,kind:'calibration',controller:{manufacturer:'Fixture',family:'Family',module:'ECM',hardwarePartNumber:i===2?'OTHER':'HW'},software:{osId:'OS'},variantIds:[variantId],sourceIds:[i===3?'fixture.other':'fixture.source']}));
 const corpus={revision:1,sources:[{id:'fixture.source'},{id:'fixture.other'}],entries:[{diagnostic_v2:{applicability:{variants:[variant]}}}],ecu_references:refs,
  ecu_binary_objects:ids.map((_,i)=>({id:'object.'+i,sizeBytes:32})),ecu_asset_bindings:ids.map((id,i)=>({id,objectId:'object.'+i,kind:i===4?'firmware':'calibration',format:'bin',referenceIds:[refs[i].id],executionAuthorized:false})),ecu_table_pairs:[]};
 return corpus;
}
test('only exact common vehicle variant, controller, OS and source qualify',()=>{
 const c=fixture(),r=listTableReviewTargets(c,vehicle);
 a.equal(r.eligibleBindingCount,4);a.equal(r.distinctTargetCount,1);
 a.deepEqual(r.targets.map(t=>[t.referenceBindingId,t.candidateBindingId]),[[ids[0],ids[1]]]);
 a.equal(r.targets[0].compatibilityConfirmed,false);a.equal(r.publicationAuthorized,false);
 for(const q of [{...vehicle,fuel:'diesel'},{...vehicle,engine:''},{...vehicle,year:2014}])a.equal(listTableReviewTargets(c,q).targets.length,0);
 a.throws(()=>listTableReviewTargets(c,{...vehicle,vin:'private'}),/invalid_asset_scope/);
});
test('existing reviewed orientation is preserved, aliases do not duplicate physical target',()=>{
 const c=fixture(),enc={offset:0,type:'U8',endian:'LE',scaleNumerator:1,biasNumerator:0,denominator:1};
 const p=makePair({referenceBindingId:ids[1],candidateBindingId:ids[0],referenceSize:32,candidateSize:32,sourceIds:['fixture.source'],tables:[{id:'fixture.scalar',name:{fr:'Scalaire fictif',en:'Synthetic scalar'},rows:1,columns:1,values:{unit:'unit',reference:enc,candidate:enc},xAxis:null,yAxis:null}]},c);
 c.ecu_table_pairs.push(p);
 c.ecu_asset_bindings.push({...c.ecu_asset_bindings[0],id:'asset-ref.'+'f'.repeat(64)});
 const r=listTableReviewTargets(c,vehicle);a.equal(r.distinctTargetCount,1);a.equal(r.eligibleObjectCount,4);
 a.equal(r.targets[0].referenceBindingId,ids[1]);a.equal(r.targets[0].existingTableCount,1);
 const {id,schema,executionAuthorized,...input}=p;
 c.ecu_table_pairs.push(makePair({...input,referenceBindingId:ids[0],candidateBindingId:ids[1]},c));
 // The ambiguous pair is excluded; an independently catalogued alias may remain.
 const ambiguous=listTableReviewTargets(c,vehicle);a.equal(ambiguous.ambiguousPairCount,1);
 a(!ambiguous.targets.some(t=>t.referenceBindingId===ids[0]&&t.candidateBindingId===ids[1]||t.referenceBindingId===ids[1]&&t.candidateBindingId===ids[0]));
});
test('bounded shortlist, source scope and ambiguity are explicit',()=>{
 const c=fixture();
 for(let i=0;i<30;i++){
  const id='asset-ref.'+i.toString(16).padStart(64,'0');
  c.ecu_binary_objects.push({id:'object.extra'+i,sizeBytes:32});
  c.ecu_asset_bindings.push({...c.ecu_asset_bindings[0],id,objectId:'object.extra'+i});
 }
 const r=listTableReviewTargets(c,vehicle,{limit:2});a.equal(r.scannedBindingCount,24);a.equal(r.targets.length,2);a.equal(r.truncated,true);
 c.entries[0].diagnostic_v2.applicability.requires_individual_verification=true;
 a.equal(listTableReviewTargets(c,vehicle).eligibleBindingCount,0);
 a.throws(()=>listTableReviewTargets(c,vehicle,{limit:13}),/invalid_review_limit/);
});

test('FlexFuel scopes and explicit family selection do not require existing table definitions',()=>{
 const c=fixture(),q={...vehicle,fuel:''};
 c.ecu_references.forEach((r,i)=>r.controller.family=i===2?'E39A':'E39');
 a.deepEqual(listFlexFuelReviewScopes(c,q),[{family:'E39',fuel:'gasoline'},{family:'E39A',fuel:'gasoline'}]);
 a.equal(listTableReviewTargets(c,vehicle,{family:'E39'}).targets.length,1);
 a.equal(listTableReviewTargets(c,vehicle,{family:'E39A'}).targets.length,0);
 a.throws(()=>listTableReviewTargets(c,vehicle,{family:'E38'}),/invalid_controller_family/);
 c.entries[0].diagnostic_v2.applicability.requires_individual_verification=true;
 a.deepEqual(listFlexFuelReviewScopes(c,q),[]);
});

test('coverage separates reviewed objects from suggested documentary pairs',()=>{
 const c=fixture(),q={...vehicle,fuel:''};
 c.ecu_references.forEach((r,i)=>r.controller.family=i===2?'E39A':'E39');
 const r=flexFuelReviewCoverage(c,q);
 a.equal(r.rows[0].family,'E39');
 a.equal(r.rows[0].reviewedObjects,0);
 a.equal(r.rows[0].proposedNewPairs,1);
 a.equal(r.rows[1].proposedPairs,0);
 a.equal(r.compatibilityConfirmed,false);
});

test('new pair with a shared reviewed intermediary is prioritized before extensions',()=>{
 const c=fixture(),enc={offset:0,type:'U8',endian:'LE',scaleNumerator:1,biasNumerator:0,denominator:1};
 c.ecu_references[2].controller.hardwarePartNumber='HW';
 const table={id:'fixture.scalar',name:{fr:'Scalaire fictif',en:'Synthetic scalar'},rows:1,columns:1,
  values:{unit:'unit',reference:enc,candidate:enc},xAxis:null,yAxis:null};
 for(const i of [0,1])c.ecu_table_pairs.push(makePair({referenceBindingId:ids[i],candidateBindingId:ids[2],
  referenceSize:32,candidateSize:32,sourceIds:['fixture.source'],tables:[table]},c));
 const r=listTableReviewTargets(c,vehicle);
 a.equal(r.targets[0].referenceBindingId,ids[0]);a.equal(r.targets[0].candidateBindingId,ids[1]);
 a.equal(r.targets[0].intermediateObjectCount,1);a.equal(r.targets[0].status,'new_pair');
});

test('scoped desktop review request uses exact documented choices and no additional fields',()=>{
 const c=fixture();c.ecu_references.forEach((r,i)=>r.controller.family=i===2?'E39A':'E39');
 a.equal(selectFlexFuelReviewTargets(c,{family:'E39',vehicle}).targets.length,1);
 for(const request of [{family:'E39',vehicle:{...vehicle,fuel:'e85'}},{family:'E38',vehicle},
  {family:'E39',vehicle,localHash:'private'},{family:'E39',vehicle:{...vehicle,vin:'private'}}])
  a.throws(()=>selectFlexFuelReviewTargets(c,request));
});
