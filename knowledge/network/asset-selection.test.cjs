"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {createHash}=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const {createAssetIdentifier}=require('./asset-identification.cjs');
const variant={scope_status:'documented_scope',make:'Fixture',model:'Model',model_year:{from:2012,to:2013},
 powertrain:{engine_codes:['Engine'],fuels:['gasoline']}};
const variantId='variant.'+digest(variant);
const vehicle={make:'Fixture',model:'Model',year:2013,engine:'Engine',fuel:'gasoline'};
const local=Buffer.alloc(32,255);
const fixture=()=>{
 const corpus={revision:1,sources:[],entries:[{diagnostic_v2:{applicability:{variants:[variant]}}}],
  ecu_binary_objects:[],ecu_references:[],ecu_asset_bindings:[]};
 for(let i=0;i<20;i++){
  const id=String(i).padStart(3,'0'),kind=i<13?'firmware':'calibration',sizeBytes=i<13?32:48;
  const sha256=createHash('sha256').update(Buffer.alloc(sizeBytes,i)).digest('hex');
  const obj={id:'object.'+sha256,sha256,sizeBytes};
  const ref={id:'fixture.ref.'+id,kind,variantIds:[variantId],sourceIds:[],
   controller:{family:'Fixture',module:'ECM'},software:{osId:i>=15?'COMMON':'OTHER-'+id}};
  const binding={id:'fixture.binding.'+id,objectId:obj.id,kind,format:'bin',referenceIds:[ref.id]};
  corpus.ecu_binary_objects.push(obj);corpus.ecu_references.push(ref);corpus.ecu_asset_bindings.push(binding);
 }
 return corpus;
};
const options=corpus=>({candidateFilter:lead=>lead.kind==='calibration',
 candidateGroup:lead=>corpus.ecu_references.find(r=>r.id===lead.referenceId).software.osId});
test('reviewed selection precedes the general shortlist cap',()=>{
 const c=fixture(),identify=createAssetIdentifier(c),generic=identify(local,vehicle);
 assert.equal(generic.comparisonCandidateCount,20);assert.equal(generic.comparisonCandidates.length,12);
 assert(generic.comparisonCandidates.every(x=>x.kind==='firmware'));
 const filtered=identify(local,vehicle,options(c));
 assert.equal(filtered.comparisonCandidateCount,7);
 assert.deepEqual(filtered.comparisonCandidates.slice(0,4).map(x=>x.referenceId),
  ['fixture.ref.015','fixture.ref.016','fixture.ref.017','fixture.ref.018']);
});
test('excluded aliases cannot hide reviewed candidates; conflicting eligible scopes are excluded',()=>{
 const c=fixture(),target=c.ecu_asset_bindings[15];
 c.ecu_asset_bindings.unshift({...target,id:'fixture.alias.0',kind:'firmware',referenceIds:['fixture.ref.000']});
 const filtered=createAssetIdentifier(c)(local,vehicle,options(c));
 assert.equal(filtered.comparisonCandidateCount,7);
 assert(filtered.comparisonCandidates.some(x=>x.bindingId===target.id));
 c.ecu_asset_bindings.push({...target,id:'fixture.alias.1',referenceIds:['fixture.ref.013']});
 const conflicting=createAssetIdentifier(c)(local,vehicle,options(c));
 assert.equal(conflicting.comparisonCandidateCount,6);
 assert(!conflicting.comparisonCandidates.some(x=>[target.id,'fixture.alias.1'].includes(x.bindingId)));
});
test('unambiguous aliases count one object, exact digest still suppresses alternatives',()=>{
 const c=fixture(),target=c.ecu_asset_bindings[15];
 c.ecu_asset_bindings.push({...target,id:'fixture.binding.015duplicate'});
 const identify=createAssetIdentifier(c);
 assert.equal(identify(local,vehicle,options(c)).comparisonCandidateCount,7);
 const exact=identify(Buffer.alloc(48,15),vehicle,options(c));
 assert.equal(exact.status,'catalogue_digest_match');assert.equal(exact.matchedReferenceCount,2);
 assert.equal(exact.comparisonCandidateCount,0);assert.deepEqual(exact.comparisonCandidates,[]);
});
test('group ordering does not admit out-of-scope or uncertain references',()=>{
 const c=fixture(),identify=createAssetIdentifier(c);
 for(const q of [{...vehicle,year:2014},{...vehicle,engine:''},{...vehicle,fuel:'diesel'}])
  assert.equal(identify(local,q,options(c)).comparisonCandidateCount,0);
 assert.throws(()=>identify(local,vehicle,{candidateGroup:()=>''}),/invalid_candidate_group/);
});
