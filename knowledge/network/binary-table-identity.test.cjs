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
