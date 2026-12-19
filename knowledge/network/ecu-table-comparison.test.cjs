"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const {standardize}=require('./diagnostic-standard.cjs');
const {digest,makeCandidate,buildReference}=require('./ecu-reference.cjs');
const {applyReviewedChange,validate}=require('./publication-engine.cjs');
const {createObjectCodec,stageReviewedAsset}=require('./ecu-asset-library.cjs');
const {makePair,verifyTablePairChange,validateTablePairs,compareTablePairs}=require('./ecu-table-comparison.cjs');
const {createCodec}=require('./encrypted-codec.cjs');
const {openAssetReader}=require('./knowledge-asset-reader.cjs');
const {createGitHubPublicationQueue,envelopeCodec}=require('./github-publication-queue.cjs');
const {comparisonEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
const hash=b=>crypto.createHash('sha256').update(b).digest('hex');
const source={id:'fixture.source',url:'https://example.invalid/ref'};
function enc(offset,type='U8',endian='LE',scaleNumerator=1,biasNumerator=0,denominator=1){return {offset,type,endian,scaleNumerator,biasNumerator,denominator};}
const field=(unit,reference,candidate)=>({unit,reference,candidate});
async function fixture({changedAxis=false,invalidAxis=false,invalidValue=false,missingAxis=false}={}){
 const key=crypto.randomBytes(32),keyId='a'.repeat(32),kp=crypto.generateKeyPairSync('ed25519');
 let corpus={schema:'camarodiag-knowledge-seed-v1',revision:8,sources:[source],entries:[{id:'fixture.a',make:'Fixture',model:'Model',year:2013,engine:'diesel',topic:'dtc:P0299',text:'Synthetic',source_ids:[source.id],execution_authorized:false}]};corpus.entries=standardize(corpus);
 const variantId='variant.'+digest(corpus.entries[0].diagnostic_v2.applicability.variants[0]);
 const input={kind:'calibration',format:'bin',controller:{manufacturer:'Fixture',family:'ECU-A',module:'ECM',hardwarePartNumber:'HW-100'},software:{softwareId:'SW-200',osId:'OS-300',calibrations:[{calId:'CAL-1',cvn:'12345678'}]},variantIds:[variantId],sourceIds:[source.id],origin:'manufacturer'};
 const ref=buildReference(input,{trustedEvaluator:true,candidateDigest:digest(makeCandidate(input)),privacyCleared:true,reidentificationCleared:true,technicalIdentityCleared:true,sourcesCleared:true,rightsCleared:true});corpus.ecu_references=[ref];
 // Toy arrays, not automotive tables or real values. The candidate uses a
 // different file offset and encoding; independent review binds both layouts.
 const a=Buffer.alloc(24),b=Buffer.alloc(28);
 [10,20,30,40].forEach((v,i)=>a.writeUInt16LE(v,i*2));
 [22,40,64,80].forEach((v,i)=>b.writeUInt16BE(v,2+i*2));
 a.set([1,2],10);b.set([1,invalidAxis?1:changedAxis?3:2],12);
 a.set([3,4],14);b.set([3,4],16);
 a.writeFloatLE(1.5,20);b.writeFloatBE(invalidValue?NaN:2.5,24);
 const ciphertext=new Map();
 for(const bytes of [a,b]){
  const descriptor={kind:'calibration',format:'bin',sha256:hash(bytes),sizeBytes:bytes.length,origin:'open_licensed',regionClass:'generic_calibration'},referenceIds=[ref.id];
  const assessment={trustedEvaluator:true,artifactDigest:digest(descriptor),bytesInspected:true,noPersonalData:true,noSecrets:true,reidentificationCleared:true,redistributionAuthorized:true,provenanceCleared:true,bindingDigest:digest({descriptor,referenceIds})};
  const storage={ensure:async(name,encrypted,verify)=>{const assetId=ciphertext.size+1;ciphertext.set(assetId,Buffer.from(encrypted));return {releaseId:11,assetId,...verify(encrypted)};}};
  corpus=applyReviewedChange(corpus,await stageReviewedAsset({bytes,descriptor,assessment,referenceIds,corpus,objectCodec:createObjectCodec(key,keyId),storage})).corpus;
 }
 const binding=bytes=>corpus.ecu_asset_bindings.find(x=>x.objectId==='object.'+hash(bytes)).id;
 const referenceBindingId=binding(a),candidateBindingId=binding(b);
 const pairInput={referenceBindingId,candidateBindingId,referenceSize:a.length,candidateSize:b.length,sourceIds:[source.id],tables:[
  {id:'fixture.grid',name:{fr:'Matrice fictive',en:'Synthetic grid'},rows:2,columns:2,
   values:field('unit',enc(0,'U16'),enc(2,'U16','BE',1,0,2)),
   xAxis:missingAxis?null:field('x',enc(10),enc(12)),yAxis:field('y',enc(14),enc(16))},
  {id:'fixture.scalar',name:{fr:'Scalaire fictif',en:'Synthetic scalar'},rows:1,columns:1,
   values:field('unit',enc(20,'F32'),enc(24,'F32','BE')),xAxis:null,yAxis:null}
 ]};
 const row=makePair(pairInput,corpus),change={kind:'ecu_table_pair',input:pairInput,assessment:{pairDigest:row.id.slice(11),
  trustedEvaluator:true,bothImagesInspected:true,definitionsDocumented:true,axesAndUnitsVerified:true,scopeVerified:true,
  privacyCleared:true,rightsCleared:true,noExecutableInstructions:true}};
 const options={trustedPublicKey:kp.publicKey.export({format:'pem',type:'spki'}),signingKeyId:'fixture',resolveKey:async id=>{assert.equal(id,keyId);return key;},minimumSequence:corpus.revision};
 const codec=createCodec({...options,signingPrivateKey:kp.privateKey.export({format:'pem',type:'pkcs8'}),allowExistingContentKey:true,newKey:async()=>({id:keyId,key})});
 const previous={schema:'camarodiag-knowledge-encrypted-manifest-v1',sequence:corpus.revision-1,release_tag:'v0.'+(corpus.revision-1)+'.0',published_at:new Date().toISOString(),signing_key_id:'fixture',content_key_id:keyId,corpus_schema:corpus.schema,corpus_revision:corpus.revision-1,compression:'zstd',cipher:'aes-256-gcm',nonce:Buffer.alloc(12).toString('base64'),plaintext_size_bytes:1,compressed_size_bytes:1};
 return {a,b,corpus,change,referenceBindingId,candidateBindingId,codec,options,previous,ciphertext};
}
function run(f,local=f.b){
 const corpus=applyReviewedChange(f.corpus,f.change).corpus;
 return compareTablePairs(corpus,validateTablePairs(corpus),f.referenceBindingId,f.a,local);
}
test('exact reviewed images with different encodings and lengths yield aligned numeric summaries',async()=>{
 const f=await fixture(),a=Buffer.from(f.a),b=Buffer.from(f.b),result=run(f);
 assert.equal(result.status,'reviewed_pair');assert.equal(result.candidateDigestMatched,true);
 assert.equal(result.physicalOriginVerified,false);assert.equal(result.executionAuthorized,false);
 const [grid,scalar]=result.tables;
 assert.equal(grid.status,'aligned');assert.equal(grid.xAxis.changedCount,0);assert.equal(grid.yAxis.changedCount,0);
 assert.deepEqual(grid.values,{unit:'unit',count:4,changedCount:2,referenceMin:10,referenceMax:40,candidateMin:11,candidateMax:40,minDelta:0,maxDelta:2});
 assert.equal(scalar.values.maxDelta,1);assert.deepEqual(f.a,a);assert.deepEqual(f.b,b);
 assert(!JSON.stringify(result).includes('"offset"'));assert(!JSON.stringify(result).includes(hash(b)));
 const altered=Buffer.from(b);altered[0]^=1;
 assert.equal(run(f,altered).status,'unknown_candidate');assert.deepEqual(run(f,altered).tables,[]);
 assert.equal(run(f,f.a).status,'unknown_candidate');
 assert.equal(compareTablePairs(f.corpus,validateTablePairs(f.corpus),f.referenceBindingId,f.a,f.b).status,'no_reviewed_pair');
});
test('axes changed or missing suppress value comparison, invalid numbers and repeated axes are distinct',async()=>{
 for(const option of [{changedAxis:true},{missingAxis:true}]){
  const result=run(await fixture(option));assert.equal(result.tables[0].status,'axes_unaligned');assert.equal(result.tables[0].values,null);
 }
 assert.equal(run(await fixture({invalidAxis:true})).tables[0].status,'invalid_numeric_data');
 const invalid=run(await fixture({invalidValue:true}));assert.equal(invalid.tables[0].status,'aligned');assert.equal(invalid.tables[1].status,'invalid_numeric_data');
});
test('review attestation and exact signed references are required; replay and tampering are checked',async()=>{
 const f=await fixture(),first=applyReviewedChange(f.corpus,f.change);
 assert.equal(first.corpus.revision,f.corpus.revision+1);
 assert.equal(applyReviewedChange(first.corpus,f.change).changed,false);
 assert.throws(()=>verifyTablePairChange({...f.change,assessment:{...f.change.assessment,axesAndUnitsVerified:false}}),/table_pair_review_required/);
 const conflict=structuredClone(f.change);conflict.input.tables[0].name.fr='Autre matrice';conflict.assessment.pairDigest=makePair(conflict.input,f.corpus).id.slice(11);
 assert.throws(()=>applyReviewedChange(first.corpus,conflict),/record_conflict/);
 for(const modify of [
  c=>{c.ecu_table_pairs[0].tables[0].values.reference.offset=99;},
  c=>{c.ecu_table_pairs[0].tables[0].values.reference.denominator=0;},
  c=>{c.ecu_table_pairs[0].sourceIds=['unknown'];},
  c=>{c.ecu_table_pairs[0].candidateBindingId=c.ecu_table_pairs[0].referenceBindingId;},
  c=>{c.ecu_table_pairs[0].tables[0].name.fr='test@example.invalid';}
 ]){
  const c=structuredClone(first.corpus);modify(c);assert.throws(()=>validate(c));
 }
});
test('encrypted publication queue carries reviewed pair and authenticated reader projects local chat evidence',async()=>{
 const f=await fixture();let head=1;
 const files=new Map(Object.entries(await f.codec.seal(f.corpus,f.previous)));
 const repo={readSnapshot:async()=>({sha:head,rows:new Map(files)}),readFile:async(s,p)=>s.rows.get(p),readPackage:async s=>Object.fromEntries(['knowledge.enc','manifest.json','manifest.sig'].map(k=>[k,s.rows.get(k)])),
  commitCAS:async(s,edits)=>{if(s.sha!==head)return null;for(const [p,b] of Object.entries(edits)){if(b===null)files.delete(p);else files.set(p,b);}return String(++head);}};
 const queue=createGitHubPublicationQueue({repository:repo,envelopes:envelopeCodec(crypto.randomBytes(32))}),id=crypto.randomUUID();
 assert.equal((await queue.enqueueReviewed(id,f.change)).status,'pending');
 assert(files.has('pending/definitions/'+id+'.enc'));
 assert.equal((await queue.processOne(id,f.codec)).status,'published');
 const published=await repo.readPackage(await repo.readSnapshot());
 let calls=0;
 const reader=await openAssetReader(published,{...f.options,fetchImpl:async()=>{calls++;throw Error('offline');}});
 const object=f.corpus.ecu_binary_objects.find(x=>x.id==='object.'+hash(f.a));
 const report=await reader.compare(f.referenceBindingId,f.b,f.ciphertext.get(object.storage.assetId));
 assert.equal(report.referenceRegions.status,'no_reviewed_layout');
 assert.equal(report.tableComparison.status,'reviewed_pair');
 const evidence=comparisonEvidence(report);
 assert.equal(evidence.tables.status,'reviewed_pair');assert.equal(evidence.tables.tables[0].values.changedCount,2);
 const answer=explainAssetEvidence(evidence,'fr');assert(answer.message.includes('Matrice fictive'));assert.equal(answer.sources[0].id,source.id);
 assert(!JSON.stringify(evidence).includes('"offset"'));assert(!JSON.stringify(evidence).includes(hash(f.b)));
 assert.equal(answer.executionAuthorized,false);assert.equal(calls,0);
});

test('reviewed pair is reversible without redefining axes, scales or units',async()=>{
 const f=await fixture(),corpus=applyReviewedChange(f.corpus,f.change).corpus,pairs=validateTablePairs(corpus);
 const result=compareTablePairs(corpus,pairs,f.candidateBindingId,f.b,f.a);
 assert.equal(result.status,'reviewed_pair');assert.equal(result.tables[0].status,'aligned');
 assert.deepEqual(result.tables[0].values,{unit:'unit',count:4,changedCount:2,referenceMin:11,referenceMax:40,candidateMin:10,candidateMax:40,minDelta:-2,maxDelta:0});
 assert.equal(result.tables[1].values.minDelta,-1);
 assert.deepEqual(result.sourceIds,[source.id]);
 const altered=Buffer.from(f.a);altered[0]^=1;
 assert.equal(compareTablePairs(corpus,pairs,f.candidateBindingId,f.b,altered).status,'unknown_candidate');
 const input={...f.change.input,referenceBindingId:f.candidateBindingId,candidateBindingId:f.referenceBindingId,
  referenceSize:f.b.length,candidateSize:f.a.length,tables:f.change.input.tables.map(t=>{
   const swap=x=>x===null?null:field(x.unit,x.candidate,x.reference);
   return {...t,values:swap(t.values),xAxis:swap(t.xAxis),yAxis:swap(t.yAxis)};
  })};
 const reviewed=makePair(input,corpus);
 const reverseChange={...f.change,input,assessment:{...f.change.assessment,pairDigest:reviewed.id.slice(11)}};
 const replay=applyReviewedChange(corpus,reverseChange);
 assert.equal(replay.changed,false);
 assert.equal(replay.corpus.revision,corpus.revision);
 const conflicting=structuredClone(reverseChange);
 conflicting.input.tables[0].name.fr='Conflit de définition';
 conflicting.assessment.pairDigest=makePair(conflicting.input,corpus).id.slice(11);
 assert.throws(()=>applyReviewedChange(corpus,conflicting),/record_conflict/);
 // Previously published contradictory pairs remain readable but ambiguous.
 const both={...corpus,ecu_table_pairs:[...corpus.ecu_table_pairs,reviewed]};
 assert.equal(compareTablePairs(both,validateTablePairs(both),f.candidateBindingId,f.b,f.a).status,'ambiguous_candidate');
});

test('unknown image attaches raw identity hints through signed reader without promoting table semantics',async()=>{
 const f=await fixture(),corpus=applyReviewedChange(f.corpus,f.change).corpus;
 const files=await f.codec.seal(corpus,{...f.previous,corpus_revision:f.corpus.revision});
 const reader=await openAssetReader(files,{...f.options,fetchImpl:async()=>{throw Error('offline');}});
 const object=f.corpus.ecu_binary_objects.find(x=>x.id==='object.'+hash(f.a));
 const local=Buffer.from(f.a);local[0]^=1;
 const report=await reader.compare(f.referenceBindingId,local,f.ciphertext.get(object.storage.assetId));
 assert.equal(report.tableComparison.status,'unknown_candidate');
 assert.equal(report.tableIdentity.definitionCount,2);
 assert(report.tableIdentity.rows.every(r=>r.status==='insufficient_pattern'));
 assert.equal(report.tableIdentity.tableDefinitionsVerified,false);
 const evidence=comparisonEvidence(report);
 assert.equal(evidence.tableIdentity.reportedCount,2);
 assert.equal(evidence.tables.status,'unknown_candidate');
 const contaminated=structuredClone(report);contaminated.tableIdentity.rows[0].offset=0;
 assert(!Object.hasOwn(comparisonEvidence(contaminated).tableIdentity.rows[0],'offset'));
 assert(explainAssetEvidence(evidence,'fr').message.includes('Correspondances binaires'));
 assert.equal(explainAssetEvidence(evidence,'fr').executionAuthorized,false);
 const invalid=structuredClone(report);invalid.tableIdentity.rows[0].status='verified_table';
 assert.throws(()=>comparisonEvidence(invalid),/invalid_asset_report/);
 const reviewed=await reader.compare(f.referenceBindingId,f.b,f.ciphertext.get(object.storage.assetId));
 assert.equal(reviewed.tableComparison.status,'reviewed_pair');
 assert.equal(reviewed.tableIdentity,undefined);
});

test('local chat preserves axis observations but rejects impossible counts or ambiguous measurements',()=>{
 const {inspectTableIdentity}=require('./binary-table-identity.cjs');
 const a=Buffer.alloc(112,238);
 for(let i=0;i<64;i++)a[24+i]=i+1;
 for(let i=0;i<8;i++){a[4+i]=100+i;a[96+i]=150+i;}
 const b=Buffer.from(a);b[30]=200;b[70]=201;
 const definition={name:{fr:'Grille fictive',en:'Synthetic grid'},rows:8,columns:8,complete:true,
  fields:[{offset:24,length:64},{offset:4,length:8},{offset:96,length:8}]};
 const report={
  metadata:{executionAuthorized:false,sourceReferences:[]},
  data:{referenceSize:112,observedSize:112,changedBytes:2,changedRanges:2,comparedBytes:112,identical:false,executionAuthorized:false},
  referenceRegions:{status:'no_reviewed_layout',regions:[],unclassifiedComparedBytes:null,unclassifiedChangedBytes:null,executionAuthorized:false},
  tableComparison:{status:'unknown_candidate',tables:[],executionAuthorized:false},
  tableIdentity:inspectTableIdentity(a,b,[definition])
 };
 const evidence=comparisonEvidence(report);
 assert.equal(evidence.tableIdentity.rows[0].axisHint.changedBytes,2);
 assert.equal(evidence.tables.status,'unknown_candidate');
 assert(explainAssetEvidence(evidence,'fr').message.includes('2 / 64'));
 assert.equal(explainAssetEvidence(evidence,'fr').publicationAuthorized,false);
 const contaminated=structuredClone(report);contaminated.tableIdentity.rows[0].axisHint.displacement=0;
 assert(!Object.hasOwn(comparisonEvidence(contaminated).tableIdentity.rows[0].axisHint,'displacement'));
 for(const mutate of [
  h=>{h.changedBytes=65;},h=>{h.comparedBytes=128;},h=>{h.status='ambiguous';},h=>{h.changedBytes=0;}
 ]){
  const invalid=structuredClone(report);mutate(invalid.tableIdentity.rows[0].axisHint);
  assert.throws(()=>comparisonEvidence(invalid),/invalid_asset_report/);
 }
});

test('local chat distinguishes unchanged raw payload from a verified table and rejects invalid axis counts',()=>{
 const {inspectTableIdentity}=require('./binary-table-identity.cjs');
 const a=Buffer.alloc(112,238);
 for(let i=0;i<64;i++)a[24+i]=i+1;
 for(let i=0;i<8;i++){a[4+i]=100+i;a[96+i]=150+i;}
 const b=Buffer.from(a);b[4]^=1;b[97]^=1;b[98]^=1;
 const definition={name:{fr:'Grille fictive',en:'Synthetic grid'},rows:8,columns:8,complete:true,
  fields:[{offset:24,length:64},{offset:4,length:8},{offset:96,length:8}]};
 const report={
  metadata:{executionAuthorized:false,sourceReferences:[]},
  data:{referenceSize:112,observedSize:112,changedBytes:3,changedRanges:2,comparedBytes:112,identical:false,executionAuthorized:false},
  referenceRegions:{status:'no_reviewed_layout',regions:[],unclassifiedComparedBytes:null,unclassifiedChangedBytes:null,executionAuthorized:false},
  tableComparison:{status:'unknown_candidate',tables:[],executionAuthorized:false},
  tableIdentity:inspectTableIdentity(a,b,[definition])
 };
 const evidence=comparisonEvidence(report);
 assert.equal(evidence.tableIdentity.rows[0].valuesHint.changedBytes,3);
 assert.equal(evidence.tables.status,'unknown_candidate');
 assert(explainAssetEvidence(evidence,'fr').message.includes('3 / 16'));
 assert.equal(explainAssetEvidence(evidence,'fr').publicationAuthorized,false);
 const contaminated=structuredClone(report);contaminated.tableIdentity.rows[0].valuesHint.displacement=0;
 assert(!Object.hasOwn(comparisonEvidence(contaminated).tableIdentity.rows[0].valuesHint,'displacement'));
 for(const mutate of [
  h=>{h.changedBytes=17;},h=>{h.axisCount=1;},h=>{h.changedFields=0;},h=>{h.status='ambiguous';},h=>{h.comparedBytes=64;}
 ]){
  const invalid=structuredClone(report);mutate(invalid.tableIdentity.rows[0].valuesHint);
  assert.throws(()=>comparisonEvidence(invalid),/invalid_asset_report/);
 }
});

test('signed reader corroboration selects reviewed assets and reports incomplete evidence without leaking local data',async()=>{
 const f=await fixture(),corpus=applyReviewedChange(f.corpus,f.change).corpus;
 const files=await f.codec.seal(corpus,{...f.previous,corpus_revision:f.corpus.revision});
 const calls=[];
 const reader=await openAssetReader(files,{...f.options,fetchImpl:async(url,opts)=>{
  calls.push(url);assert.equal(opts.method,'GET');assert.equal(opts.body,undefined);
  const match=/^https:\/\/api\.github\.com\/repos\/Hellorheaven\/CamaroDiag-Knowledge\/releases\/assets\/(\d+)$/.exec(url);
  assert(match);const cipher=f.ciphertext.get(Number(match[1]));assert(cipher);
  return new Response(cipher);
 }});
 const vehicle={make:'Fixture',model:'Model',year:2013,engine:'diesel',fuel:'diesel'};
 const local=Buffer.from(f.a);local[0]^=1;const before=Buffer.from(local);
 const result=await reader.corroborateTables(local,vehicle);
 assert.equal(result.candidateCount,2);assert.equal(result.shortlistCount,2);
 assert.equal(result.attemptedCount,2);assert.equal(result.analyzedReferenceCount,2);
 // These deliberately tiny synthetic anchors are too weak to produce a match.
 assert.deepEqual(result.rows,[]);assert.equal(result.independentSourcesVerified,false);
 assert.equal(result.publicationAuthorized,false);assert.equal(calls.length,2);
 assert.deepEqual(local,before);assert(!JSON.stringify(result).includes(hash(local)));
 const {corroborationEvidence}=require('./asset-chat-evidence.cjs');
 assert.equal(corroborationEvidence(result).analyzedReferenceCount,2);
 const exact=await reader.corroborateTables(f.a,vehicle);
 assert.equal(exact.attemptedCount,0);assert.equal(calls.length,2);
 const controller=new AbortController();controller.abort();
 await assert.rejects(reader.corroborateTables(local,vehicle,{signal:controller.signal}),{name:'AbortError'});
 assert.equal(calls.length,2);
});

function extension(f,corpus,tableId='fixture.scalar2'){
 const old=corpus.ecu_table_pairs[0],input=structuredClone(f.change.input);
 input.tables.push({...structuredClone(input.tables[1]),id:tableId,name:{fr:'Autre scalaire fictif',en:'Another synthetic scalar'},values:field('unit',enc(18),enc(22))});
 input.tables.sort((a,b)=>a.id.localeCompare(b.id));
 const pair=makePair(input,corpus),{pairDigest,...flags}=f.change.assessment;
 return {kind:'ecu_table_pair_extension',expectedPairId:old.id,input,
  assessment:{...flags,extensionDigest:digest({expectedPairId:old.id,pairId:pair.id})}};
}
test('reviewed extension preserves existing tables and supports exact replay without revision increment',async()=>{
 const f=await fixture(),initial=applyReviewedChange(f.corpus,f.change).corpus;
 const change=extension(f,initial),first=applyReviewedChange(initial,change);
 assert.equal(first.changed,true);assert.equal(first.corpus.revision,initial.revision+1);
 assert.equal(first.corpus.ecu_table_pairs.length,1);
 assert.equal(first.corpus.ecu_table_pairs[0].tables.length,3);
 assert.deepEqual(first.corpus.ecu_table_pairs[0].tables.slice(0,2),initial.ecu_table_pairs[0].tables);
 assert.equal(applyReviewedChange(first.corpus,change).changed,false);
 assert.equal(compareTablePairs(first.corpus,validateTablePairs(first.corpus),f.candidateBindingId,f.b,f.a).tables.length,3);
});
test('extension rejects stale review, modified previous definitions and missing independent attestations',async()=>{
 const f=await fixture(),initial=applyReviewedChange(f.corpus,f.change).corpus;
 const change=extension(f,initial),other=extension(f,initial,'fixture.scalar3');
 const integrated=applyReviewedChange(initial,change).corpus;
 assert.throws(()=>applyReviewedChange(integrated,other),/record_conflict/);
 assert.throws(()=>applyReviewedChange(initial,{...change,assessment:{...change.assessment,privacyCleared:false}}),/table_pair_review_required/);
 const modified=structuredClone(change);modified.input.tables[0].name.fr='Modification non additive';
 modified.assessment.extensionDigest=digest({expectedPairId:modified.expectedPairId,pairId:makePair(modified.input,initial).id});
 assert.throws(()=>applyReviewedChange(initial,modified),/record_conflict/);
 const removed=structuredClone(change);removed.input.tables.shift();
 removed.assessment.extensionDigest=digest({expectedPairId:removed.expectedPairId,pairId:makePair(removed.input,initial).id});
 assert.throws(()=>applyReviewedChange(initial,removed),/record_conflict/);
 const duplicate=structuredClone(change);
 duplicate.input.tables[2].values=structuredClone(duplicate.input.tables[1].values);
 duplicate.assessment.extensionDigest=digest({expectedPairId:duplicate.expectedPairId,pairId:makePair(duplicate.input,initial).id});
 assert.throws(()=>applyReviewedChange(initial,duplicate),/record_conflict/);
 assert.throws(()=>applyReviewedChange(f.corpus,change),/missing_table_reference/);
});
test('review intake resolves reverse orientation and only admits already reviewed additive changes',async()=>{
 const {inspectReviewTarget,enqueueTableReview}=require('./ecu-table-review.cjs');
 const f=await fixture(),initial=applyReviewedChange(f.corpus,f.change).corpus;
 const request={referenceBindingId:f.candidateBindingId,candidateBindingId:f.referenceBindingId};
 const target=inspectReviewTarget(initial,request);
 assert.equal(target.status,'extension_available');assert.equal(target.referenceBindingId,f.referenceBindingId);
 assert.equal(target.expectedPairId,initial.ecu_table_pairs[0].id);
 assert.deepEqual(target.existingTableIds,['fixture.grid','fixture.scalar']);
 assert.equal(target.independentReviewRequired,true);assert.equal(target.publicationAuthorized,false);
 assert.throws(()=>inspectReviewTarget(initial,{...request,localDigest:'private'}),/invalid_table_review/);
 let calls=0;const queue={enqueueReviewed:async(id,change)=>{calls++;assert.equal(change.kind,'ecu_table_pair_extension');return {status:'pending'};}};
 const change=extension(f,initial);
 assert.deepEqual(await enqueueTableReview({corpus:initial,request,change,queue,jobId:crypto.randomUUID()}),{status:'pending'});
 assert.equal(calls,1);
 const published=applyReviewedChange(initial,change).corpus;
 assert.deepEqual(await enqueueTableReview({corpus:published,request,change,queue,jobId:crypto.randomUUID()}),{status:'already_integrated'});
 assert.equal(calls,1);
 await assert.rejects(enqueueTableReview({corpus:initial,request,change:{...change,assessment:{...change.assessment,rightsCleared:false}},queue,jobId:crypto.randomUUID()}),/table_pair_review_required/);
 assert.equal(calls,1);
});
test('existing encrypted queue publishes reviewed extensions and holds stale independent reviews',async()=>{
 const f=await fixture(),initial=applyReviewedChange(f.corpus,f.change).corpus;
 const initialFiles=await f.codec.seal(f.corpus,f.previous),opened=await f.codec.open(initialFiles);
 const files=new Map(Object.entries(await f.codec.seal(initial,opened.manifest)));let head=1;
 const repo={readSnapshot:async()=>({sha:head,rows:new Map(files)}),readFile:async(s,p)=>s.rows.get(p),readPackage:async s=>Object.fromEntries(['knowledge.enc','manifest.json','manifest.sig'].map(k=>[k,s.rows.get(k)])),
  commitCAS:async(s,edits)=>{if(s.sha!==head)return null;for(const [p,b] of Object.entries(edits)){if(b===null)files.delete(p);else files.set(p,b);}return String(++head);}};
 const queue=createGitHubPublicationQueue({repository:repo,envelopes:envelopeCodec(crypto.randomBytes(32))});
 const a=crypto.randomUUID(),b=crypto.randomUUID(),change=extension(f,initial),stale=extension(f,initial,'fixture.scalar3');
 await queue.enqueueReviewed(a,change);await queue.enqueueReviewed(b,stale);
 assert(files.has('pending/definitions/'+a+'.enc'));
 assert.equal((await queue.processOne(a,f.codec)).status,'published');
 assert.equal((await queue.processOne(b,f.codec)).status,'review');
 assert(files.has('review/definitions/'+b+'.enc'));
 const actual=await f.codec.open(await repo.readPackage(await repo.readSnapshot()));
 assert.equal(actual.corpus.ecu_table_pairs[0].tables.length,3);
 assert.equal(actual.corpus.revision,initial.revision+1);
});

async function attestedQueueFixture(){
 const {statement,signedBytes,reviewJobId}=require('./table-review-attestation.cjs');
 const f=await fixture(),change=structuredClone(f.change),input=change.input;
 // New pair reviews use canonical orientation, independent of fixture order.
 if(input.referenceBindingId>input.candidateBindingId){
  [input.referenceBindingId,input.candidateBindingId]=[input.candidateBindingId,input.referenceBindingId];
  [input.referenceSize,input.candidateSize]=[input.candidateSize,input.referenceSize];
  const swap=x=>x===null?null:field(x.unit,x.candidate,x.reference);
  input.tables=input.tables.map(t=>({...t,values:swap(t.values),xAxis:swap(t.xAxis),yAxis:swap(t.yAxis)}));
 }
 change.assessment.pairDigest=makePair(input,f.corpus).id.slice(11);
 const request={referenceBindingId:input.referenceBindingId,candidateBindingId:input.candidateBindingId};
 const signer=crypto.generateKeyPairSync('ed25519'),trustedReviewers=new Map([['fixture-reviewer',signer.publicKey]]);
 const documents=[{sourceId:source.id,documentDigest:hash(Buffer.from('Synthetic documentation'))}];
 const bundle=(corpus,sequence)=>{
  const s=statement(corpus,sequence,request,change,'fixture-reviewer',documents);
  return {statement:s,change:structuredClone(change),signature:crypto.sign(null,signedBytes(s),signer.privateKey).toString('base64')};
 };
 let head=1;
 const files=new Map(Object.entries(await f.codec.seal(f.corpus,f.previous)));
 const repo={readSnapshot:async()=>({sha:head,rows:new Map(files)}),readFile:async(s,p)=>s.rows.get(p),
  readPackage:async s=>Object.fromEntries(['knowledge.enc','manifest.json','manifest.sig'].map(k=>[k,s.rows.get(k)])),
  commitCAS:async(s,edits)=>{if(s.sha!==head)return null;for(const [p,b] of Object.entries(edits)){if(b===null)files.delete(p);else files.set(p,b);}return String(++head);}};
 const envelopes=envelopeCodec(crypto.randomBytes(32));
 const queue=createGitHubPublicationQueue({repository:repo,envelopes,trustedReviewers,documentaryAdmissionCodec:f.codec});
 const noKeys=createGitHubPublicationQueue({repository:repo,envelopes});
 const read=async()=>f.codec.open(await repo.readPackage(await repo.readSnapshot()));
 const advance=async update=>{
  const current=await read(),next=structuredClone(current.corpus);next.revision++;update(next);
  const pkg=await f.codec.seal(next,current.manifest);await repo.commitCAS(await repo.readSnapshot(),pkg);return read();
 };
 const current=await read(),initial=bundle(current.corpus,current.manifest.sequence);
 return {f,change,files,queue,noKeys,envelopes,read,advance,bundle,initial,id:reviewJobId(initial.statement.changeDigest)};
}
test('attested queue retains encrypted proof, defers without keys and permits unrelated later release',async()=>{
 const h=await attestedQueueFixture(),{id,initial}=h;
 assert.equal((await h.queue.enqueueAttestedTableReview(id,initial)).status,'pending');
 assert.equal((await h.queue.enqueueAttestedTableReview(id,initial)).status,'pending');
 const pending='pending/definitions/'+id+'.enc',job=h.envelopes.open(id,'job',h.files.get(pending));
 assert.equal(job.schema,2);assert.deepEqual(job.attestation,{statement:initial.statement,signature:initial.signature});
 assert.equal((await h.noKeys.processOne(id,h.f.codec)).status,'deferred');
 assert(h.files.has(pending));
 await h.advance(c=>c.sources.push({id:'fixture.unrelated',url:'https://example.invalid/other'}));
 assert.equal((await h.queue.processOne(id,h.f.codec)).status,'published');
 const receipt=h.envelopes.open(id,'receipt',h.files.get('receipts/'+id+'.enc'));
 assert.deepEqual(receipt.attestation,job.attestation);assert.equal(receipt.attestationHash,job.attestationHash);
 assert.equal((await h.read()).corpus.ecu_table_pairs.length,1);assert(!h.files.has(pending));
 assert.equal((await h.queue.processOne(id,h.f.codec)).status,'published');
});
test('attested queue holds changed sources and only a fresh signed review can requeue the same change',async()=>{
 const h=await attestedQueueFixture(),{id,initial}=h;
 await h.queue.enqueueAttestedTableReview(id,initial);
 const current=await h.advance(c=>{c.sources[0].url='https://example.invalid/revised';});
 assert.equal((await h.queue.processOne(id,h.f.codec)).status,'review');
 assert(h.files.has('review/definitions/'+id+'.enc'));
 await assert.rejects(h.queue.enqueueReviewed(id,h.change),/documentary_attestation_required/);
 await assert.rejects(h.queue.replaceReviewed(id,initial.statement.changeDigest,h.change),/documentary_attestation_required/);
 await assert.rejects(h.queue.enqueueAttestedTableReview(id,initial),/invalid_documentary_attestation/);
 const fresh=h.bundle(current.corpus,current.manifest.sequence);
 assert.equal(fresh.statement.changeDigest,initial.statement.changeDigest);
 assert.equal((await h.queue.enqueueAttestedTableReview(id,fresh)).status,'pending');
 assert.equal((await h.queue.processOne(id,h.f.codec)).status,'published');
 assert(!h.files.has('review/definitions/'+id+'.enc'));
 const receipt=h.envelopes.open(id,'receipt',h.files.get('receipts/'+id+'.enc'));
 assert.deepEqual(receipt.attestation,{statement:fresh.statement,signature:fresh.signature});
});
