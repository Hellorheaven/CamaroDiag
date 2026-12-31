"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {inspectNumericRuns}=require('./binary-numeric-runs.cjs');
const find=(r,e)=>r.rows.find(x=>x.encoding===e);
function words(values,width,be=false,prefix=0){const b=Buffer.alloc(prefix+width*values.length);
 values.forEach((v,i)=>{const p=prefix+i*width;if(width===4){if(be)b.writeUInt32BE(v>>>0,p);else b.writeUInt32LE(v>>>0,p);}
 else if(width===2){if(be)b.writeUInt16BE(v&65535,p);else b.writeUInt16LE(v&65535,p);}else b[p]=v&255;});return b;}
test('8 bit maximal runs share only the turning word',()=>{
 const b=Buffer.from([...Array.from({length:20},(_,i)=>i),...Array.from({length:19},(_,i)=>18-i)]);
 const r=find(inspectNumericRuns(b),'U8');
 assert.equal(r.increasing,1);assert.equal(r.decreasing,1);assert.equal(r.longestWords,20);
 assert.equal(r.constantStep,2);assert.equal(r.variableStep,0);
});
test('unaligned unsigned 32 bit sequence retains full magnitude',()=>{
 const b=words(Array.from({length:20},(_,i)=>0x80000000+i*257),4,true,1),original=Buffer.from(b);
 const r=find(inspectNumericRuns(b),'U32BE');
 assert.equal(r.width,4);assert.equal(r.alignments,4);
 assert(r.increasing>=1);assert(r.constantStep>=1);assert.equal(r.longestWords,20);
 assert.deepEqual(b,original);
});
test('signed interpretation across zero and variable spacing',()=>{
 const b=words(Array.from({length:16},(_,i)=>i*i-80),2,false);
 const r=find(inspectNumericRuns(b),'S16LE');
 assert(r.increasing>=1);assert(r.variableStep>=1);assert.equal(r.longestWords,16);
});
test('flat, short, invalid and cancelled analysis',()=>{
 assert(inspectNumericRuns(Buffer.alloc(100)).rows.every(r=>r.longestWords===0));
 assert(inspectNumericRuns(Buffer.alloc(15)).rows.every(r=>r.longestWords===0));
 assert.throws(()=>inspectNumericRuns(Buffer.alloc(0)),/invalid_local_buffers/);
 let calls=0;assert.throws(()=>inspectNumericRuns(Buffer.alloc(100),()=>{if(++calls===2)throw Error('cancelled');}),/cancelled/);
});
