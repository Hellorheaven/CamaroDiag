"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {inspectTableShapes}=require('./binary-table-shapes.cjs');
function words(values,be=false,prefix=0){const bytes=Buffer.alloc(prefix+values.length*2);
 values.forEach((v,i)=>{if(be)bytes.writeUInt16BE(v&65535,prefix+i*2);else bytes.writeUInt16LE(v&65535,prefix+i*2);});return bytes;}
const row=(report,encoding)=>report.rows.find(x=>x.encoding===encoding);
const axes=[100,200,300,400,10,20,30,40,50,60,70,80];
const grid=Array.from({length:32},(_,i)=>i%5);
test('reset-separated axes and varied following grid yield an ordered shape hint',()=>{
 const bytes=words([...axes,...grid],true,1),before=Buffer.from(bytes);
 const r=row(inspectTableShapes(bytes),'U16BE');
 assert(r.shapes.some(s=>s.firstAxisWords===4&&s.secondAxisWords===8&&s.count>=1));
 assert.equal(r.truncated,false);assert.deepEqual(bytes,before);
 assert.equal(inspectTableShapes(bytes).tableDefinitionsVerified,false);
});
test('constant grid, short payload and flat bytes do not yield the synthetic shape',()=>{
 for(const b of [words([...axes,...Array(32).fill(0)]),words([...axes,...grid.slice(0,31)]),Buffer.alloc(100)]){
  assert(!row(inspectTableShapes(b),'U16LE').shapes.some(s=>s.firstAxisWords===4&&s.secondAxisWords===8));
 }
});
test('descending axes also work and evaluation is bounded per encoding',()=>{
 const b=words([400,300,200,100,80,70,60,50,40,30,20,10,...grid.map(v=>v+500)]);
 // The boundary must reset in the direction being scanned.
 // Use a larger reset between descending axes.
 const desc=words([400,300,200,100,800,700,600,500,400,300,200,100,...grid.map(v=>v+900)]);
 assert(row(inspectTableShapes(desc),'U16LE').shapes.some(s=>s.firstAxisWords===4&&s.secondAxisWords===8));
 assert.equal(row(inspectTableShapes(b),'U16LE').truncated,false);
 const many=Buffer.concat(Array.from({length:4100},()=>words([...axes,...grid.slice(0,-1),65535])));
 const r=row(inspectTableShapes(many),'U16LE');
 assert(r.eligible>4096);assert.equal(r.evaluated,4096);assert.equal(r.truncated,true);
});
test('invalid input and cancellation are rejected',()=>{
 assert.throws(()=>inspectTableShapes(Buffer.alloc(0)),/invalid_local_buffers/);
 let calls=0;assert.throws(()=>inspectTableShapes(Buffer.alloc(100),()=>{if(++calls===2)throw Error('cancelled');}),/cancelled/);
});
