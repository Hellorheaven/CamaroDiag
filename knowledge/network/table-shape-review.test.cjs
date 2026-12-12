"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {inspectTableShapes}=require('./binary-table-shapes.cjs');
const {reviewedShapeOverlap}=require('./table-shape-review.cjs');
const left='asset-ref.'+'a'.repeat(64),right='asset-ref.'+'b'.repeat(64),other='asset-ref.'+'c'.repeat(64);
const enc=(offset,type='U16',endian='LE')=>({offset,type,endian});
const field=(reference,candidate)=>({unit:'synthetic',reference,candidate});
const table={id:'fixture.grid',rows:8,columns:4,
 xAxis:field(enc(0),enc(16,'S16','BE')),
 yAxis:field(enc(8),enc(0,'S16','BE')),
 values:field(enc(24),enc(24,'S16','BE'))};
const pair={referenceBindingId:left,candidateBindingId:right,sourceIds:['fixture.source'],tables:[table]};
function words(values,be=false){const bytes=Buffer.alloc(values.length*2);
 values.forEach((v,i)=>{if(be)bytes.writeUInt16BE(v,i*2);else bytes.writeUInt16LE(v,i*2);});return bytes;}
const grid=Array.from({length:32},(_,i)=>i%5);
const forward=()=>inspectTableShapes(words([100,200,300,400,10,20,30,40,50,60,70,80,...grid]));
const backward=()=>inspectTableShapes(words([100,200,300,400,500,600,700,800,10,20,30,40,...grid],true));
test('selected reviewed geometry matches only shape counts and excludes offsets or units',()=>{
 const r=reviewedShapeOverlap(forward(),new Map([['p',pair]]),left);
 assert.equal(r.pairCount,1);assert.equal(r.reviewedTableCount,1);assert.equal(r.eligibleTableCount,1);
 assert.equal(r.reviewedGeometryCount,1);assert.equal(r.overlapGeometryCount,1);
 assert.deepEqual(r.geometries,[{encoding:'U16LE',firstAxisWords:4,secondAxisWords:8,localHintCount:1,sourceIds:['fixture.source']}]);
 assert.equal(r.compatibilityConfirmed,false);assert.equal(r.tableDefinitionsVerified,false);
 assert.equal(r.executionAuthorized,false);assert.equal(r.publicationAuthorized,false);
 assert(!JSON.stringify(r).includes('offset'));assert(!JSON.stringify(r).includes('synthetic'));
});
test('opposite binding respects axis order and encoding',()=>{
 const r=reviewedShapeOverlap(backward(),new Map([['p',pair]]),right);
 assert.equal(r.overlapGeometryCount,1);
 assert.deepEqual(r.geometries,[{encoding:'S16BE',firstAxisWords:8,secondAxisWords:4,localHintCount:1,sourceIds:['fixture.source']}]);
});
test('noncontiguous and mixed encodings are excluded; shared shapes are deduplicated',()=>{
 const gap={...table,values:field(enc(26),enc(24,'S16','BE'))};
 const mixed={...table,xAxis:field(enc(0,'U8'),enc(16,'S16','BE'))};
 const p2={...pair,sourceIds:['fixture.other'],tables:[table,gap,mixed]};
 const r=reviewedShapeOverlap(forward(),new Map([['p',pair],['q',p2]]),left);
 assert.equal(r.reviewedTableCount,4);assert.equal(r.eligibleTableCount,2);assert.equal(r.reviewedGeometryCount,1);
 assert.deepEqual(r.geometries[0].sourceIds,['fixture.other','fixture.source']);
 assert.equal(reviewedShapeOverlap(forward(),new Map([['p',pair]]),other).pairCount,0);
 const noHints=reviewedShapeOverlap(inspectTableShapes(Buffer.alloc(100)),new Map([['p',pair]]),left);
 assert.equal(noHints.reviewedGeometryCount,1);assert.equal(noHints.overlapGeometryCount,0);
});
test('unverified report flag, malformed binding and cancellation fail closed',()=>{
 assert.throws(()=>reviewedShapeOverlap({...forward(),tableDefinitionsVerified:true},new Map(),left),/invalid_shape_review/);
 assert.throws(()=>reviewedShapeOverlap(forward(),new Map(),'arbitrary'),/invalid_shape_review/);
 assert.throws(()=>reviewedShapeOverlap(forward(),new Map([['p',pair]]),left,()=>{throw Error('cancelled');}),/cancelled/);
});
