"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {inspectNumericPatterns}=require('./binary-numeric-patterns.cjs');
function words(values,be=false){const b=Buffer.alloc(values.length*2);values.forEach((v,i)=>be?b.writeUInt16BE(v&65535,i*2):b.writeUInt16LE(v&65535,i*2));return b;}
test('constant step, variable step, decreasing, flat and incomplete windows',()=>{
 const bytes=Buffer.concat([words(Array.from({length:16},(_,i)=>100+i*2)),
  words(Array.from({length:16},(_,i)=>100+i*i)),words(Array.from({length:16},(_,i)=>100-i)),
  Buffer.alloc(32,42),Buffer.alloc(7)]);
 const before=Buffer.from(bytes),r=inspectNumericPatterns(bytes);
 assert.equal(r.windowCount,4);assert.equal(r.tailBytes,7);
 assert.deepEqual(r.rows[0],{encoding:'U16LE',increasing:2,decreasing:1,constantStep:2,variableStep:1});
 assert.deepEqual(bytes,before);assert.equal(r.axisDefinitionsVerified,false);
});
test('signedness and byte order are independent interpretations',()=>{
 const bytes=words(Array.from({length:16},(_,i)=>i-8),true);
 const r=inspectNumericPatterns(bytes);
 assert.equal(r.rows[1].increasing+r.rows[1].decreasing,0);
 assert.equal(r.rows[3].increasing,1);assert.equal(r.rows[3].constantStep,1);
});
test('short, flat and invalid inputs and cancelled analysis',()=>{
 assert.equal(inspectNumericPatterns(Buffer.alloc(31)).windowCount,0);
 assert(inspectNumericPatterns(Buffer.alloc(64)).rows.every(r=>r.increasing+r.decreasing===0));
 assert.throws(()=>inspectNumericPatterns(Buffer.alloc(0)),/invalid_local_buffers/);
 let calls=0;assert.throws(()=>inspectNumericPatterns(Buffer.alloc(8192),()=>{if(++calls===2)throw Error('cancelled');}),/cancelled/);
});
