"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {summarizeCorroboration}=require('./table-corroboration.cjs');
const {inspectTableIdentity}=require('./binary-table-identity.cjs');
const fields=[{role:'values',offset:24,length:64},{role:'x',offset:4,length:8},{role:'y',offset:96,length:8}];
const base={tableId:'fixture.grid',name:{fr:'Grille fictive',en:'Synthetic grid'},rows:8,columns:8,fields,kind:'exact'};
const ref=(objectId,observations,scope='fixture-scope',truncated=false)=>({objectId,observations,scope,truncated,status:'analyzed'});
test('distinct references at the same role-aware ranges corroborate only raw geometry',()=>{
 const r=summarizeCorroboration([ref('a',[base,base]),ref('b',[{...base,kind:'axes'}])]);
 assert.equal(r.analyzedReferenceCount,2);
 assert.deepEqual(r.rows,[{name:base.name,rows:8,columns:8,status:'concordant',locationCount:1,referenceCount:2,bestLocationReferenceCount:2,exactCorroborated:false,complementaryPartial:false,supportLevel:'concordant_geometry'}]);
 assert.equal(r.independentSourcesVerified,false);assert.equal(r.tableDefinitionsVerified,false);
 assert.equal(r.publicationAuthorized,false);assert.equal(r.executionAuthorized,false);
 assert(!JSON.stringify(r).includes('offset'));assert(!JSON.stringify(r).includes('objectId'));
});
test('exact support needs distinct binaries, and competing geometry is never collapsed',()=>{
 const shifted={...base,fields:fields.map(f=>({...f,offset:f.offset+120}))};
 const r=summarizeCorroboration([ref('a',[base,shifted]),ref('b',[base]),ref('c',[shifted])]);
 assert.equal(r.rows[0].status,'multiple_locations');assert.equal(r.rows[0].locationCount,2);
 assert.equal(r.rows[0].referenceCount,3);assert.equal(r.rows[0].bestLocationReferenceCount,2);
 assert.equal(r.rows[0].exactCorroborated,true);
 const single=summarizeCorroboration([ref('a',[base,base])]).rows[0];
 assert.equal(single.status,'single_reference');assert.equal(single.exactCorroborated,false);
 assert.throws(()=>summarizeCorroboration([ref('a',[base]),ref('a',[base])]),/invalid_corroboration_observation/);
});
test('scope, documentary identity and axis roles remain distinct',()=>{
 const swapped={...base,fields:[fields[0],{...fields[1],offset:96},{...fields[2],offset:4}]};
 const r=summarizeCorroboration([ref('a',[base]),ref('b',[swapped]),ref('c',[base],'different-scope'),ref('d',[{...base,tableId:'fixture.other'}])]);
 assert.equal(r.rows.length,3);assert.equal(r.rows.filter(x=>x.status==='multiple_locations').length,1);
 assert(r.rows.every(x=>x.bestLocationReferenceCount===1));
});
test('partial and unavailable references remain visible, empty matches are not contradictions',()=>{
 const r=summarizeCorroboration([ref('a',[base],'fixture-scope',true),ref('b',[]),{objectId:'c',status:'unavailable'}]);
 assert.equal(r.analyzedReferenceCount,2);assert.equal(r.partialReferenceCount,1);assert.equal(r.unavailableReferenceCount,1);
 assert.equal(r.rows[0].status,'single_reference');
 assert.throws(()=>summarizeCorroboration(Array.from({length:5},(_,i)=>ref(String(i),[]))),/invalid_corroboration_observation/);
});
test('real local matcher events converge despite different reference positions',()=>{
 const a=Buffer.alloc(112,238);
 for(let i=0;i<64;i++)a[24+i]=i+1;
 for(let i=0;i<8;i++){a[4+i]=100+i;a[96+i]=150+i;}
 const b=Buffer.alloc(130);a.copy(b,13);b[43]=200;
 const local=Buffer.alloc(150);a.copy(local,27);
 const events=(reference,shift)=>{
  const observations=[];
  const d={...base,complete:true,fields:fields.map(f=>({...f,offset:f.offset+shift}))};
  const result=inspectTableIdentity(reference,local,[d],()=>{},(definition,kind,ranges)=>{
   observations.push({...base,kind,fields:ranges});
  });
  assert(!JSON.stringify(result).includes('offset'));
  return observations;
 };
 const r=summarizeCorroboration([ref('a',events(a,0)),ref('b',events(b,13))]);
 assert.equal(r.rows[0].status,'concordant');assert.equal(r.rows[0].locationCount,1);
 assert.equal(r.rows[0].bestLocationReferenceCount,2);assert.equal(r.rows[0].exactCorroborated,false);
});

test('chat detaches corroboration observations and refuses inconsistent support',()=>{
 const {corroborationEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
 const report={schema:'camarodiag-local-table-corroboration-v1',localSizeBytes:150,candidateCount:9,
  shortlistCount:9,eligibleShortlistCount:3,attemptedCount:3,
  ...summarizeCorroboration([ref('a',[base]),ref('b',[base]),{objectId:'c',status:'unavailable'}])};
 const evidence=corroborationEvidence(report);
 assert.equal(evidence.kind,'table_corroboration');assert.equal(evidence.rows[0].status,'concordant');
 assert.equal(evidence.rows[0].exactCorroborated,true);
 assert.equal(explainAssetEvidence(evidence,'fr').publicationAuthorized,false);
 assert(explainAssetEvidence(evidence,'en').message.includes('concordant geometry'));
 assert(explainAssetEvidence(evidence,'fr').message.includes('2 / 3 / 3'));
 const contaminated=structuredClone(report);contaminated.rows[0].offset=24;contaminated.localDigest='private';contaminated.sources=[{id:'unexpected'}];
 const clean=corroborationEvidence(contaminated);
 assert(!Object.hasOwn(clean.rows[0],'offset'));assert(!Object.hasOwn(clean,'localDigest'));assert.deepEqual(clean.sources,[]);
 assert.deepEqual(explainAssetEvidence({...evidence,sources:[{id:'unexpected',url:'https://example.invalid'}]},'fr').sources,[]);
 for(const mutate of [
  r=>{r.rows[0].referenceCount=3;},r=>{r.rows[0].bestLocationReferenceCount=1;},
  r=>{r.rows[0].status='multiple_locations';},r=>{r.partialReferenceCount=3;},
  r=>{r.independentSourcesVerified=true;},r=>{r.attemptedCount=4;}
 ]){
  const invalid=structuredClone(report);mutate(invalid);
  assert.throws(()=>corroborationEvidence(invalid),/invalid_asset_report/);
 }
});

test('private or malformed table labels and out-of-range observations are rejected before chat',()=>{
 const {corroborationEvidence}=require('./asset-chat-evidence.cjs');
 const report={schema:'camarodiag-local-table-corroboration-v1',localSizeBytes:150,candidateCount:1,shortlistCount:1,eligibleShortlistCount:1,attemptedCount:1,...summarizeCorroboration([ref('a',[base])])};
 for(const name of [' private ','Private@example.invalid','https://example.invalid','12345678','Line\nBreak','e\u0301']){
  assert.throws(()=>summarizeCorroboration([ref('a',[{...base,name:{...base.name,en:name}}])]),/invalid_corroboration_observation/);
  assert.throws(()=>corroborationEvidence({...report,rows:[{...report.rows[0],name:{...base.name,en:name}}]}),/invalid_asset_report/);
 }
 assert.throws(()=>summarizeCorroboration([ref('a',[{...base,fields:[{role:'values',offset:64*1024*1024,length:1}]}])]),/invalid_corroboration_observation/);
});

test('support levels distinguish complementary partial matches from repeated full or competing matches',()=>{
 const axes={...base,kind:'axes'},values={...base,kind:'values'};
 const complementary=summarizeCorroboration([ref('a',[axes]),ref('b',[values])]).rows[0];
 assert.equal(complementary.complementaryPartial,true);assert.equal(complementary.exactCorroborated,false);
 assert.equal(complementary.supportLevel,'complementary_partial');
 const duplicate=summarizeCorroboration([ref('a',[axes,values])]).rows[0];
 assert.equal(duplicate.complementaryPartial,false);assert.equal(duplicate.supportLevel,'isolated');
 const full=summarizeCorroboration([ref('a',[base]),ref('b',[base])]).rows[0];
 assert.equal(full.supportLevel,'repeated_full');
 const shifted={...base,fields:fields.map(f=>({...f,offset:f.offset+120}))};
 const competing=summarizeCorroboration([ref('a',[base]),ref('b',[base]),ref('c',[shifted])]).rows[0];
 assert.equal(competing.exactCorroborated,true);assert.equal(competing.supportLevel,'competing');
 const report={schema:'camarodiag-local-table-corroboration-v1',localSizeBytes:150,candidateCount:2,
  shortlistCount:2,eligibleShortlistCount:2,attemptedCount:2,
  ...summarizeCorroboration([ref('a',[axes]),ref('b',[values])])};
 const {corroborationEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
 const evidence=corroborationEvidence(report);
 assert.equal(evidence.rows[0].supportLevel,'complementary_partial');
 assert(explainAssetEvidence(evidence,'en').message.includes('Axes and payload found separately'));
 const invalid=structuredClone(report);invalid.rows[0].supportLevel='repeated_full';
 assert.throws(()=>corroborationEvidence(invalid),/invalid_asset_report/);
});
