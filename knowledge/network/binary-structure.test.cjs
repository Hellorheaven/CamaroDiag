"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {inspectBinary}=require('./binary-structure.cjs');
test('synthetic image exercises every statistical class and preserves input',()=>{
 const bytes=Buffer.concat([Buffer.alloc(4096),Buffer.alloc(4096,255),Buffer.alloc(4096,42),
  Buffer.from(Array.from({length:4096},(_,i)=>i%2)),
  Buffer.from(Array.from({length:4096},(_,i)=>i%32)),
  Buffer.from(Array.from({length:4096},(_,i)=>i%256)),Buffer.alloc(17,255)]);
 const original=Buffer.from(bytes),r=inspectBinary(bytes);
 assert.deepEqual(r.counts,{uniformZero:1,uniformFF:1,uniformOther:1,lowEntropy:1,mediumEntropy:1,highEntropy:1,shortTail:1});
 assert.equal(r.blockCount,7);assert.equal(r.localSizeBytes,24593);
 assert.equal(r.zeroBytes,4096+2048+128+16);assert.equal(r.ffBytes,4096+16+17);
 assert.equal(r.layoutVerified,false);assert.equal(r.tableDefinitionsVerified,false);
 assert.equal(r.executionAuthorized,false);assert.equal(r.publicationAuthorized,false);
 assert.deepEqual(bytes,original);
 assert(!JSON.stringify(r).includes('offset'));assert(!JSON.stringify(r).includes('sha256'));
});
test('exact entropy thresholds and sufficiently long final block are classified',()=>{
 const lowBoundary=Buffer.from(Array.from({length:256},(_,i)=>i%8));
 const highBoundary=Buffer.from(Array.from({length:256},(_,i)=>i%128));
 assert.equal(inspectBinary(lowBoundary).counts.mediumEntropy,1);
 assert.equal(inspectBinary(highBoundary).counts.highEntropy,1);
 assert.equal(inspectBinary(Buffer.alloc(255)).counts.shortTail,1);
 assert.equal(inspectBinary(Buffer.alloc(256)).counts.uniformZero,1);
});
test('empty or invalid inputs and cancelled analysis produce no report',()=>{
 assert.throws(()=>inspectBinary(Buffer.alloc(0)),/invalid_local_buffers/);
 assert.throws(()=>inspectBinary(new Uint8Array(20)),/invalid_local_buffers/);
 let calls=0;
 assert.throws(()=>inspectBinary(Buffer.alloc(8192),{guard(){if(++calls===2)throw Error('cancelled');}}),/cancelled/);
});

test('chat detaches aggregate statistics, rejects inconsistent reports and attributes no documentary source',()=>{
 const {structureEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
 const bytes=Buffer.alloc(4097,255),report=inspectBinary(bytes);
 const evidence=structureEvidence({...report,localFilename:'private.bin',raw:bytes});
 assert.equal(evidence.kind,'binary_structure');
 assert.deepEqual(evidence.sources,[]);assert.equal(evidence.counts.uniformFF,1);
 assert.equal(evidence.counts.shortTail,1);assert.equal(evidence.ffBytes,4097);
 assert(!JSON.stringify(evidence).includes('private.bin'));
 assert(!Object.hasOwn(evidence,'raw'));
 const explanation=explainAssetEvidence(evidence,'fr');
 assert(explanation.message.includes('Entropie élevée: '+report.counts.highEntropy));
 assert.equal(explanation.executionAuthorized,false);assert.equal(explanation.publicationAuthorized,false);
 for(const bad of [{...report,blockCount:3},{...report,zeroBytes:1},{...report,layoutVerified:true},
  {...report,counts:{...report.counts,shortTail:0}}]){
   assert.throws(()=>structureEvidence(bad),/invalid_asset_report/);
 }
});

test('numeric motifs are detached as bounded counts, not locations or values',()=>{
 const {structureEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
 const bytes=Buffer.alloc(32);for(let i=0;i<16;i++)bytes.writeUInt16LE(i*2,i*2);
 const report=inspectBinary(bytes);
 const evidence=structureEvidence(report);
 assert.equal(evidence.numericPatterns.rows[0].increasing,1);
 assert.equal(evidence.numericPatterns.rows[0].constantStep,1);
 const contaminated=structuredClone(report);contaminated.numericPatterns.rows[0].offset=12;
 contaminated.numericPatterns.rows[0].values=[1,2,3];
 const clean=structureEvidence(contaminated);
 assert(!Object.hasOwn(clean.numericPatterns.rows[0],'offset'));
 assert(!Object.hasOwn(clean.numericPatterns.rows[0],'values'));
 assert(explainAssetEvidence(clean,'fr').message.includes('U16LE'));
 for(const mutation of [
  p=>{p.windowCount=2;},p=>{p.rows[0].increasing=2;},
  p=>{p.rows[0].encoding='unknown';},p=>{p.axisDefinitionsVerified=true;},
  p=>{p.rows[0].variableStep=1;}
 ]){
  const bad=structuredClone(report);mutation(bad.numericPatterns);
  assert.throws(()=>structureEvidence(bad),/invalid_asset_report/);
 }
});

test('extended numeric run evidence validates counts and strips incidental details',()=>{
 const {structureEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
 const bytes=Buffer.from(Array.from({length:20},(_,i)=>i));
 const report=inspectBinary(bytes);
 const evidence=structureEvidence(report),row=evidence.numericRuns.rows[0];
 assert.equal(row.encoding,'U8');assert.equal(row.increasing,1);assert.equal(row.longestWords,20);
 const contaminated=structuredClone(report);contaminated.numericRuns.rows[0].offset=0;
 contaminated.numericRuns.rows[0].values=[1,2,3];
 const clean=structureEvidence(contaminated);
 assert(!Object.hasOwn(clean.numericRuns.rows[0],'offset'));assert(!Object.hasOwn(clean.numericRuns.rows[0],'values'));
 assert(explainAssetEvidence(clean,'fr').message.includes('U32BE'));
 for(const mutation of [
  p=>{p.rows[0].increasing=2;},p=>{p.rows[0].longestWords=21;},
  p=>{p.rows[0].alignments=2;},p=>{p.axisDefinitionsVerified=true;},
  p=>{p.rows[0].variableStep=1;}
 ]){
  const bad=structuredClone(report);mutation(bad.numericRuns);
  assert.throws(()=>structureEvidence(bad),/invalid_asset_report/);
 }
});

test('table shape evidence keeps only bounded aggregate dimensions and rejects false verification',()=>{
 const {structureEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
 const words=[100,200,300,400,10,20,30,40,50,60,70,80,...Array.from({length:32},(_,i)=>i%5)];
 const bytes=Buffer.alloc(words.length*2);words.forEach((v,i)=>bytes.writeUInt16LE(v,i*2));
 const report=inspectBinary(bytes),evidence=structureEvidence(report);
 const row=evidence.tableShapes.rows[0];
 assert.equal(row.encoding,'U16LE');assert(row.shapes.some(s=>s.firstAxisWords===4&&s.secondAxisWords===8));
 const contaminated=structuredClone(report);const shape=contaminated.tableShapes.rows[0].shapes[0];
 shape.offset=0;shape.values=[1,2,3];shape.name='not a verified table';
 const clean=structureEvidence(contaminated),entry=clean.tableShapes.rows[0].shapes[0];
 assert.deepEqual(Object.keys(entry).sort(),['count','firstAxisWords','secondAxisWords']);
 assert(explainAssetEvidence(clean,'fr').message.includes('Hypothèses de grilles'));
 for(const mutation of [
  p=>{p.tableDefinitionsVerified=true;},p=>{p.rows[0].evaluated++;},
  p=>{p.rows[0].truncated=true;},p=>{p.rows[0].shapes[0].firstAxisWords=3;},
  p=>{p.rows[0].shapes[0].count=4097;},p=>{p.rows[0].shapes.push(p.rows[0].shapes[0]);}
 ]){
  const bad=structuredClone(report);mutation(bad.tableShapes);
  assert.throws(()=>structureEvidence(bad),/invalid_asset_report/);
 }
});
