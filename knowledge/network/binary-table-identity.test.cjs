"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {inspectTableIdentity}=require('./binary-table-identity.cjs');
function fixture(){
 const reference=Buffer.alloc(80,238);
 for(let i=0;i<32;i++)reference[16+i]=i+1;
 reference.set([161,162,163,164],4);reference.set([177,178,179,180],52);
 const definition={name:{fr:'Grille fictive',en:'Synthetic grid'},rows:4,columns:8,complete:true,
  fields:[{offset:16,length:32},{offset:4,length:4},{offset:52,length:4}]};
 return {reference,definition};
}
const status=(a,b,d)=>inspectTableIdentity(a,b,[d]).rows[0].status;
test('exact reviewed fields match at the original or a relocated position without exposing offsets',()=>{
 const {reference:a,definition:d}=fixture(),local=Buffer.alloc(103);a.copy(local,11);
 assert.equal(status(a,a,d),'same_position_unique');
 assert.equal(status(a,local,d),'relocated_unique');
 const before=Buffer.from(local),report=inspectTableIdentity(a,local,[d]);
 assert.deepEqual(local,before);assert.equal(report.definitionCount,1);assert.equal(report.reportedCount,1);
 assert.equal(report.truncated,false);assert.equal(report.tableDefinitionsVerified,false);
 assert.equal(report.executionAuthorized,false);assert.equal(report.publicationAuthorized,false);
 assert(!JSON.stringify(report).includes('"offset"'));assert(!JSON.stringify(report).includes('"fields"'));
});
test('a different axis or duplicate matching grid never yields unique relocated identity',()=>{
 const {reference:a,definition:d}=fixture(),changed=Buffer.from(a);changed[4]^=1;
 assert.equal(status(a,changed,d),'not_found');
 assert.equal(status(a,Buffer.concat([a,a]),d),'ambiguous');
 assert.equal(status(a,Buffer.alloc(10),d),'not_found');
});
test('missing axes, overlapping fields and insufficiently distinctive anchor are not searched',()=>{
 const {reference:a,definition:d}=fixture();
 assert.equal(status(a,a,{...d,complete:false}),'insufficient_pattern');
 assert.equal(status(a,a,{...d,fields:[...d.fields,{offset:17,length:3}]}),'insufficient_pattern');
 assert.equal(status(a,a,{...d,fields:[{offset:16,length:8}]}),'insufficient_pattern');
 assert.equal(status(Buffer.alloc(80,1),Buffer.alloc(80,1),d),'insufficient_pattern');
});
test('hit cap and definition cap report incomplete work rather than a false unique match',()=>{
 const {reference:a,definition:d}=fixture(),local=Buffer.alloc(80*258);
 a.copy(local);
 for(let n=1;n<258;n++)a.copy(local,n*80+16,16,48);
 const report=inspectTableIdentity(a,local,[d]);
 assert.equal(report.rows[0].status,'search_incomplete');assert.equal(report.truncated,true);
 const capped=inspectTableIdentity(a,a,Array.from({length:65},()=>d));
 assert.equal(capped.definitionCount,65);assert.equal(capped.reportedCount,64);assert.equal(capped.truncated,true);
});
test('invalid input and cancellation are rejected',()=>{
 const {reference:a,definition:d}=fixture();
 assert.throws(()=>inspectTableIdentity(a,Buffer.alloc(0),[d]),/invalid_local_buffers/);
 let calls=0;
 assert.throws(()=>inspectTableIdentity(a,Buffer.alloc(100),[d],()=>{if(++calls===2)throw Error('cancelled');}),/cancelled/);
 assert.throws(()=>inspectTableIdentity(a,a,[{...d,fields:[{offset:79,length:2}]}]),/invalid_reference_fields/);
});

function axisFixture(){
 const reference=Buffer.alloc(112,238);
 for(let i=0;i<64;i++)reference[24+i]=i+1;
 for(let i=0;i<8;i++){reference[4+i]=100+i;reference[96+i]=150+i;}
 const definition={name:{fr:'Grille fictive',en:'Synthetic grid'},rows:8,columns:8,complete:true,
  fields:[{offset:24,length:64},{offset:4,length:8},{offset:96,length:8}]};
 const changed=Buffer.from(reference);changed[30]=200;changed[70]=201;
 return {reference,definition,changed};
}
test('unique unchanged axes reveal only raw difference counts in an otherwise modified region',()=>{
 const {reference:a,definition:d,changed:b}=axisFixture();
 const shifted=Buffer.alloc(130);b.copy(shifted,13);
 for(const [local,expected] of [[b,'same_position_unique'],[shifted,'relocated_unique']]){
  const row=inspectTableIdentity(a,local,[d]).rows[0];
  assert.equal(row.status,'not_found');
  assert.deepEqual(row.axisHint,{status:expected,comparedBytes:64,changedBytes:2});
 }
 assert.equal(inspectTableIdentity(a,a,[d]).rows[0].axisHint,undefined);
});
test('ambiguous axes, changed axes and missing payload bounds do not produce difference counts',()=>{
 const {reference:a,definition:d,changed:b}=axisFixture();
 const duplicate=inspectTableIdentity(a,Buffer.concat([b,b]),[d]).rows[0];
 assert.deepEqual(duplicate.axisHint,{status:'ambiguous'});
 const axisChanged=Buffer.from(b);axisChanged[96]^=1;
 assert.deepEqual(inspectTableIdentity(a,axisChanged,[d]).rows[0].axisHint,{status:'not_found'});
 const weak={...d,fields:[d.fields[0],{offset:4,length:4},{offset:96,length:4}]};
 assert.equal(inspectTableIdentity(a,b,[weak]).rows[0].axisHint,undefined);
});
test('weak values anchor can still yield an axis hint without claiming exact identity',()=>{
 const {reference:a,definition:d}=axisFixture();
 a.fill(0,24,88);
 const row=inspectTableIdentity(a,a,[d]).rows[0];
 assert.equal(row.status,'insufficient_pattern');
 assert.deepEqual(row.axisHint,{status:'same_position_unique',comparedBytes:64,changedBytes:0});
});
test('axis search hit cap does not report unique identity after partial search',()=>{
 const {reference:a,definition:d,changed:b}=axisFixture();
 const many=Buffer.alloc(112*258);
 b.copy(many);
 for(let i=1;i<258;i++)a.copy(many,i*112+4,4,12);
 const report=inspectTableIdentity(a,many,[d]);
 assert.equal(report.rows[0].status,'not_found');
 assert.deepEqual(report.rows[0].axisHint,{status:'search_incomplete'});
 assert.equal(report.truncated,true);
});

test('unchanged payload with modified axes gives distinct raw evidence at either position',()=>{
 const {reference:a,definition:d}=axisFixture(),b=Buffer.from(a);
 b[4]^=1;b[97]^=1;b[98]^=1;
 const shifted=Buffer.alloc(130);b.copy(shifted,13);
 for(const [local,expected] of [[b,'same_position_unique'],[shifted,'relocated_unique']]){
  const row=inspectTableIdentity(a,local,[d]).rows[0];
  assert.equal(row.status,'not_found');
  assert.deepEqual(row.axisHint,{status:'not_found'});
  assert.deepEqual(row.valuesHint,{status:expected,comparedBytes:16,changedBytes:3,axisCount:2,changedFields:2});
 }
 assert.equal(inspectTableIdentity(a,a,[d]).rows[0].valuesHint,undefined);
});
test('payload duplicates and both changed fields never imply a unique payload match',()=>{
 const {reference:a,definition:d,changed:b}=axisFixture(),modified=Buffer.from(a);
 modified[4]^=1;
 assert.deepEqual(inspectTableIdentity(a,Buffer.concat([modified,modified]),[d]).rows[0].valuesHint,{status:'ambiguous'});
 b[4]^=1;
 assert.deepEqual(inspectTableIdentity(a,b,[d]).rows[0].valuesHint,{status:'not_found'});
});
test('incomplete payload search with changed axes suppresses differences',()=>{
 const {reference:a,definition:d}=axisFixture(),many=Buffer.alloc(112*258);
 const b=Buffer.from(a);b[4]^=1;b.copy(many);
 // Additional anchors deliberately have the presumed last axis outside bounds
 // only for the final hit; the other duplicates are sufficient for ambiguity.
 for(let i=1;i<258;i++)a.copy(many,i*112+24,24,88);
 const row=inspectTableIdentity(a,many,[d]).rows[0];
 assert.equal(row.status,'search_incomplete');
 assert.equal(row.valuesHint,undefined);
});
