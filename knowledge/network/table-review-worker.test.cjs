"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const {makePair,mergeTablePair}=require('./ecu-table-comparison.cjs');
const {statement,signedBytes,verifyAttestation,reviewJobId,normalizeTrustedReviewers,parseTrustedReviewers}=require('./table-review-attestation.cjs');
const {createTableReviewWorker}=require('./table-review-worker.cjs');
const a='asset-ref.'+'a'.repeat(64),b='asset-ref.'+'b'.repeat(64);
const request={referenceBindingId:a,candidateBindingId:b};
const flags=Object.fromEntries(['trustedEvaluator','bothImagesInspected','definitionsDocumented','axesAndUnitsVerified','scopeVerified','privacyCleared','rightsCleared','noExecutableInstructions'].map(k=>[k,true]));
const enc=offset=>({offset,type:'U8',endian:'LE',scaleNumerator:1,biasNumerator:0,denominator:1});
function fixture(){
 const left=Buffer.alloc(32,1),right=Buffer.alloc(32,2),sha256=x=>crypto.createHash('sha256').update(x).digest('hex');
 const reference={id:'fixture.ref',controller:{manufacturer:'Fixture',family:'Family',module:'ECM',hardwarePartNumber:'HW'},software:{osId:'OS'},variantIds:['fixture.variant'],sourceIds:['fixture.source']};
 const corpus={sources:[{id:'fixture.source',title:'Synthetic source'}],ecu_references:[reference],
  ecu_binary_objects:[{id:'object.a',sizeBytes:32,sha256:sha256(left)},{id:'object.b',sizeBytes:32,sha256:sha256(right)}],
  ecu_asset_bindings:[[a,'object.a'],[b,'object.b']].map(([id,objectId])=>({id,objectId,kind:'calibration',format:'bin',referenceIds:[reference.id],executionAuthorized:false}))};
 const input={...request,referenceSize:32,candidateSize:32,sourceIds:['fixture.source'],
  tables:[{id:'fixture.scalar',name:{fr:'Scalaire fictif',en:'Synthetic scalar'},rows:1,columns:1,values:{unit:'unit',reference:enc(0),candidate:enc(1)},xAxis:null,yAxis:null}]};
 const change={kind:'ecu_table_pair',input,assessment:{...flags,pairDigest:makePair(input,corpus).id.slice(11)}};
 const {privateKey,publicKey}=crypto.generateKeyPairSync('ed25519'),trustedReviewers=new Map([['fixture-reviewer',publicKey]]);
 const documents=[{sourceId:'fixture.source',documentDigest:sha256(Buffer.from('Synthetic documentation'))}];
 function bundle(c=corpus,sequence=10,x=change){
  const s=statement(c,sequence,request,x,'fixture-reviewer',documents);
  return {statement:s,change:structuredClone(x),signature:crypto.sign(null,signedBytes(s),privateKey).toString('base64')};
 }
 return {corpus,change,left,right,trustedReviewers,bundle,documents};
}
test('independent signature binds exact change, catalogue sources, sequence and trusted key',()=>{
 const f=fixture(),bundle=f.bundle();
 const verify=(x=bundle,c=f.corpus,sequence=10,keys=f.trustedReviewers)=>verifyAttestation({corpus:c,sequence,request,bundle:x,trustedReviewers:keys});
 const verified=verify();
 assert.deepEqual(verified.change,f.change);
 assert.match(reviewJobId(verified.changeDigest),/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-8[a-f0-9]{3}-[a-f0-9]{12}$/);
 assert.equal(reviewJobId(verified.changeDigest),reviewJobId(verify().changeDigest));
 assert.throws(()=>verify(bundle,f.corpus,11),/invalid_documentary_attestation/);
 assert.throws(()=>verify(bundle,f.corpus,10,new Map()),/unknown_documentary_reviewer/);
 const sourceChanged=structuredClone(f.corpus);sourceChanged.sources[0].title='Changed source';
 assert.throws(()=>verify(bundle,sourceChanged),/documentary_attestation_mismatch/);
 const evidenceChanged=structuredClone(bundle);evidenceChanged.statement.evidence[0].documentDigest='f'.repeat(64);
 assert.throws(()=>verify(evidenceChanged),/invalid_documentary_signature/);
 const changeChanged=structuredClone(bundle);changeChanged.change.input.tables[0].name.fr='Modification';
 changeChanged.change.assessment.pairDigest=makePair(changeChanged.change.input,f.corpus).id.slice(11);
 assert.throws(()=>verify(changeChanged),/documentary_attestation_mismatch/);
 const other=crypto.generateKeyPairSync('ed25519');
 assert.throws(()=>verify(bundle,f.corpus,10,new Map([['fixture-reviewer',other.publicKey]])),/invalid_documentary_signature/);
 assert.throws(()=>verify({...bundle,subject:'private'}),/invalid_documentary_attestation/);
});
function harness(f,overrides={}){
 const calls={queue:[],reader:0,resolve:[],loads:0};
 let snapshot={corpus:f.corpus,sequence:10},answer=f.bundle();
 const worker=createTableReviewWorker({
  loadSnapshot:async()=>{calls.loads++;return snapshot;},
  resolveReview:async(target,context)=>{calls.resolve.push({target,context});return answer;},
  openReader:async()=>{calls.reader++;return {withAsset:async(id,_,consume,signal)=>{
   signal?.throwIfAborted();const plain=Buffer.from(id===a?f.left:f.right);
   try{return await consume({plain});}finally{plain.fill(0);}
  }};},
  trustedReviewers:f.trustedReviewers,
  queue:{enqueueAttestedTableReview:async(id,bundle)=>{calls.queue.push({id,change:bundle.change,bundle});return {status:'pending'};}},
  ...overrides
 });
 return {worker,calls,setSnapshot:x=>snapshot=x,setAnswer:x=>answer=x};
}
test('worker admits independently signed numeric preflight once per pair per tick, with stable retry ID',async()=>{
 const f=fixture(),h=harness(f);
 const first=await h.worker.run([request,{referenceBindingId:b,candidateBindingId:a}]);
 assert.deepEqual(first,{attempted:1,waiting:0,held:0,queued:1,alreadyIntegrated:0,failed:0});
 assert.equal(h.calls.reader,1);assert.equal(h.calls.resolve.length,1);assert.equal(h.calls.queue.length,1);
 assert.deepEqual(h.calls.queue[0].change,f.change);
 assert(!JSON.stringify(h.calls.resolve).includes('requestId'));
 await h.worker.run([request]);
 assert.equal(h.calls.queue[0].id,h.calls.queue[1].id);
 h.setSnapshot({corpus:mergeTablePair(f.corpus,f.change).corpus,sequence:11});
 h.setAnswer(f.bundle(h.calls.queue.length?mergeTablePair(f.corpus,f.change).corpus:f.corpus,11));
 const replay=await h.worker.run([request]);
 assert.equal(replay.alreadyIntegrated,1);assert.equal(h.calls.queue.length,2);
});
test('waiting, untrusted, changed catalogue and corrupt image never reach queue',async()=>{
 const f=fixture(),h=harness(f);
 h.setAnswer(null);assert.equal((await h.worker.run([request])).waiting,1);
 h.setAnswer({...f.bundle(),signature:Buffer.alloc(64).toString('base64')});
 assert.equal((await h.worker.run([request])).failed,1);
 assert.equal(h.calls.reader,0);
 let loads=0;
 const stale=harness(f,{loadSnapshot:async()=>({corpus:f.corpus,sequence:++loads===1?10:11})});
 assert.equal((await stale.worker.run([request])).held,1);
 assert.equal(stale.calls.queue.length,0);
 const corrupt=harness(f,{openReader:async()=>({withAsset:async(id,_,consume)=>consume({plain:Buffer.alloc(32)})})});
 assert.equal((await corrupt.worker.run([request])).failed,1);
 assert.equal(corrupt.calls.queue.length,0);assert.equal(h.calls.queue.length,0);
});
test('worker serializes ticks, bounds batches and honors cancellation',async()=>{
 const f=fixture();let release,entered;
 const gate=new Promise(r=>release=r),ready=new Promise(r=>entered=r);
 const h=harness(f,{resolveReview:async()=>{entered();await gate;return null;}});
 const running=h.worker.run([request]);await ready;
 await assert.rejects(h.worker.run([request]),/documentary_worker_busy/);
 release();assert.equal((await running).waiting,1);
 await assert.rejects(h.worker.run([request],{limit:5}),/invalid_documentary_batch/);
 const ac=new AbortController();ac.abort();
 await assert.rejects(h.worker.run([request],{signal:ac.signal}),{name:'AbortError'});
 assert.equal(h.calls.queue.length,0);
});

test('publisher accepts later unchanged sources but rejects rollback, changed sources and untrusted key configuration',()=>{
 const f=fixture(),bundle=f.bundle(),opts={corpus:f.corpus,sequence:11,request,bundle,trustedReviewers:f.trustedReviewers,allowLaterSequence:true};
 assert.deepEqual(verifyAttestation(opts).change,f.change);
 assert.throws(()=>verifyAttestation({...opts,sequence:9}),/invalid_documentary_attestation/);
 const changed=structuredClone(f.corpus);changed.sources[0].title='Another source version';
 assert.throws(()=>verifyAttestation({...opts,corpus:changed}),/documentary_attestation_mismatch/);
 const pub=f.trustedReviewers.get('fixture-reviewer'),pem=pub.export({type:'spki',format:'pem'});
 assert.equal(parseTrustedReviewers(JSON.stringify({'fixture-reviewer':pem})).size,1);
 assert.equal(parseTrustedReviewers('').size,0);
 assert.throws(()=>normalizeTrustedReviewers(f.trustedReviewers,{releasePublicKey:pub}),/documentary_keys_must_be_distinct/);
 assert.throws(()=>normalizeTrustedReviewers(new Map([['first',pub],['second',pub]])),/documentary_keys_must_be_distinct/);
 const other=crypto.generateKeyPairSync('ed25519');
 assert.throws(()=>normalizeTrustedReviewers(new Map([['private',other.privateKey]])),/invalid_documentary_reviewer/);
 assert.throws(()=>parseTrustedReviewers('[]'),/invalid_documentary_reviewers/);
});

test('optional draft delivery never substitutes for independent signed review',async()=>{
 const f=fixture(),delivered=[],h=harness(f,{deliverDossier:async d=>delivered.push(d)});
 h.setAnswer(null);
 const waiting=await h.worker.run([request]);
 assert.equal(waiting.waiting,1);assert.equal(waiting.dossiersPrepared,1);
 assert.equal(h.calls.queue.length,0);assert.equal(delivered.length,1);
 assert.equal(delivered[0].publicationAuthorized,false);
 assert.equal(delivered[0].proposal,null);
 h.setAnswer(f.bundle());
 const result=await h.worker.run([request]);
 assert.equal(result.queued,1);assert.equal(result.dossiersPrepared,0);
 assert.equal(delivered.length,1);assert.equal(h.calls.queue.length,1);
});

test('delivered dossier cache is bounded by the exact catalogue and successful delivery',async()=>{
 const f=fixture(),delivered=[],h=harness(f,{deliverDossier:async d=>delivered.push(d)});
 h.setAnswer(null);
 assert.equal((await h.worker.run([request])).dossiersPrepared,1);
 const reused=await h.worker.run([{referenceBindingId:b,candidateBindingId:a}]);
 assert.equal(reused.dossiersPrepared,0);assert.equal(reused.dossiersReused,1);
 assert.equal(h.calls.reader,1);assert.equal(delivered.length,1);
 h.setSnapshot({corpus:f.corpus,sequence:11});
 assert.equal((await h.worker.run([request])).dossiersPrepared,1);
 const changed=structuredClone(f.corpus);changed.sources[0].title='Revised source';
 h.setSnapshot({corpus:changed,sequence:11});
 assert.equal((await h.worker.run([request])).dossiersPrepared,1);
 assert.equal(delivered.length,3);
 const disabled=harness(f,{dossierCacheLimit:0,deliverDossier:async()=>{}});
 disabled.setAnswer(null);
 await disabled.worker.run([request]);
 assert.equal((await disabled.worker.run([request])).dossiersPrepared,1);
 let failures=0;
 const flaky=harness(f,{deliverDossier:async()=>{if(failures++===0)throw Error('delivery failed');}});
 flaky.setAnswer(null);
 assert.equal((await flaky.worker.run([request])).failed,1);
 assert.equal((await flaky.worker.run([request])).dossiersPrepared,1);
 assert.equal((await flaky.worker.run([request])).dossiersReused,1);
});
test('optional source evidence gate checks signed evidence before binary preflight',async()=>{
 const f=fixture(),seen=[];let allMatched=false;
 const h=harness(f,{verifyDocuments:async evidence=>{seen.push(evidence);return {allMatched};}});
 const held=await h.worker.run([request]);
 assert.equal(held.held,1);assert.equal(held.documentaryFilesHeld,1);
 assert.equal(h.calls.reader,0);assert.equal(h.calls.queue.length,0);
 assert.deepEqual(seen[0],f.bundle().statement.evidence);
 allMatched=true;
 const passed=await h.worker.run([request]);
 assert.equal(passed.queued,1);assert.equal(passed.documentaryFilesHeld,0);
 assert.equal(h.calls.reader,1);assert.equal(h.calls.queue.length,1);
});

test('draft delivery cache expires and can recreate a missing delivery after six hours',async()=>{
 const f=fixture(),delivered=[];let time=1000;
 const h=harness(f,{deliverDossier:async d=>delivered.push(d),clock:()=>time});
 h.setAnswer(null);
 assert.equal((await h.worker.run([request])).dossiersPrepared,1);
 time+=6*60*60*1000-1;
 assert.equal((await h.worker.run([request])).dossiersReused,1);
 time++;
 assert.equal((await h.worker.run([request])).dossiersPrepared,1);
 time=1;
 assert.equal((await h.worker.run([request])).dossiersPrepared,1);
 assert.equal(delivered.length,3);
});
