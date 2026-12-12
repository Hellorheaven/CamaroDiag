"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),c=require('node:crypto');
const {standardize}=require('./diagnostic-standard.cjs');
const {digest,makeCandidate,buildReference}=require('./ecu-reference.cjs');
const {applyReviewedChange}=require('./publication-engine.cjs');
const {createObjectCodec,stageReviewedAsset}=require('./ecu-asset-library.cjs');
const {createCodec}=require('./encrypted-codec.cjs');
const {openAssetReader,publicAssetTransport}=require('./knowledge-asset-reader.cjs');
const {makeLayout,validateLayouts}=require('./ecu-comparison-layout.cjs');
const {identificationEvidence,comparisonEvidence,candidateEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
const {createKnowledgeChat}=require('./knowledge-chat.cjs');
const {createOrchestrator}=require('./knowledge-orchestrator.cjs');
const hash=b=>c.createHash('sha256').update(b).digest('hex');
async function fixture(withLayout=false){
 const key=c.randomBytes(32),keyId='a'.repeat(32),kp=c.generateKeyPairSync('ed25519'),source={id:'fixture.source',url:'https://example.invalid/ref'};
 let corpus={schema:'camarodiag-knowledge-seed-v1',revision:8,sources:[source],entries:[{id:'fixture.a',make:'Fixture',model:'Model',year:2013,engine:'diesel',topic:'dtc:P0299',text:'Synthetic',source_ids:[source.id],execution_authorized:false}]};corpus.entries=standardize(corpus);
 const input={kind:'firmware',format:'bin',controller:{manufacturer:'Fixture',family:'ECU-A',module:'ECM',hardwarePartNumber:'HW-100'},software:{softwareId:'SW-200',osId:'OS-300',calibrations:[{calId:'CAL-1',cvn:'12345678'}]},variantIds:['variant.'+digest(corpus.entries[0].diagnostic_v2.applicability.variants[0])],sourceIds:[source.id],origin:'manufacturer'};
 const ref=buildReference(input,{trustedEvaluator:true,candidateDigest:digest(makeCandidate(input)),privacyCleared:true,reidentificationCleared:true,technicalIdentityCleared:true,sourcesCleared:true,rightsCleared:true});corpus.ecu_references=[ref];
 const bytes=Buffer.from('synthetic image, no real firmware'),descriptor={kind:'firmware',format:'bin',sha256:hash(bytes),sizeBytes:bytes.length,origin:'open_licensed',regionClass:'generic_program'},referenceIds=[ref.id],assessment={trustedEvaluator:true,artifactDigest:digest(descriptor),bytesInspected:true,noPersonalData:true,noSecrets:true,reidentificationCleared:true,redistributionAuthorized:true,provenanceCleared:true,bindingDigest:digest({descriptor,referenceIds})};
 let cipher;const storage={ensure:async(name,encrypted,verify)=>{cipher=Buffer.from(encrypted);return {releaseId:11,assetId:23,...verify(encrypted)};}};
 corpus=applyReviewedChange(corpus,await stageReviewedAsset({bytes,descriptor,assessment,referenceIds,corpus,objectCodec:createObjectCodec(key,keyId),storage})).corpus;
 let layoutChange=null;
 if(withLayout){
  const layoutInput={bindingId:corpus.ecu_asset_bindings[0].id,referenceSize:bytes.length,regions:[{kind:'program',offset:0,length:4},{kind:'calibration',offset:4,length:4},{kind:'metadata',offset:12,length:2}],sourceIds:[source.id]};
  const layout=makeLayout(layoutInput,corpus);
  layoutChange={kind:'ecu_comparison_layout',input:layoutInput,assessment:{layoutDigest:layout.id.slice(7),trustedEvaluator:true,referenceBytesInspected:true,layoutDocumented:true,privacyCleared:true,rightsCleared:true,noExecutableInstructions:true}};
  corpus=applyReviewedChange(corpus,layoutChange).corpus;
 }
 const options={trustedPublicKey:kp.publicKey.export({format:'pem',type:'spki'}),signingKeyId:'fixture',resolveKey:async id=>{assert.equal(id,keyId);return key;},minimumSequence:corpus.revision};
 const writer=createCodec({...options,signingPrivateKey:kp.privateKey.export({format:'pem',type:'pkcs8'}),newKey:async()=>({id:keyId,key})});
 const prev={schema:'camarodiag-knowledge-encrypted-manifest-v1',sequence:corpus.revision-1,release_tag:'v0.'+(corpus.revision-1)+'.0',published_at:new Date().toISOString(),signing_key_id:'fixture',content_key_id:'b'.repeat(32),corpus_schema:corpus.schema,corpus_revision:corpus.revision-1,compression:'zstd',cipher:'aes-256-gcm',nonce:Buffer.alloc(12).toString('base64'),plaintext_size_bytes:1,compressed_size_bytes:1};
 const files=await writer.seal(corpus,prev),bindingId=corpus.ecu_asset_bindings[0].id,meta=corpus.ecu_binary_objects[0].storage;
 let calls=[];const fetchImpl=async(url,opts)=>{calls.push(url);assert.equal(opts.method,'GET');assert(!opts.headers.Authorization);assert(!opts.body);assert.equal(opts.redirect,'manual');if(url.startsWith('https://api.github.com/'))return new Response(null,{status:302,headers:{location:'https://release-assets.githubusercontent.com/fixture'}});return new Response(cipher);};
 return {key,files,options:{...options,fetchImpl},bindingId,meta,cipher,bytes,calls,corpus,layoutChange};
}
test('signed binding resolves approved binary; download and compare without sending local bytes',async()=>{const f=await fixture(),r=await openAssetReader(f.files,f.options);let held;const m=await r.withAsset(f.bindingId,undefined,({metadata,plain,cipher})=>{assert.deepEqual(plain,f.bytes);assert.deepEqual(cipher,f.cipher);held=plain;return metadata;});assert(held.every(x=>x===0));assert.equal(m.executionAuthorized,false);assert.equal(m.compatibilityConfirmed,false);assert.equal(f.calls.length,2);const local=Buffer.from(f.bytes);local[0]^=1;const compared=await r.compare(f.bindingId,local);assert.equal(compared.data.changedBytes,1);assert.equal(compared.data.identical,false);assert.equal(f.calls.length,4);assert(!JSON.stringify(compared).includes(f.bytes.toString()));});
test('verified encrypted cache enables offline exact comparison and remains unchanged',async()=>{const f=await fixture(),r=await openAssetReader(f.files,f.options),before=Buffer.from(f.cipher);assert.equal((await r.compare(f.bindingId,f.bytes,f.cipher)).data.identical,true);assert.equal(f.calls.length,0);assert.deepEqual(f.cipher,before);});
test('invalid binding, raw object ID or arbitrary URL rejected before network',async()=>{const f=await fixture(),r=await openAssetReader(f.files,f.options);for(const id of ['https://example.invalid/file','object.'+'a'.repeat(64),'asset-ref.'+'b'.repeat(64)])await assert.rejects(r.compare(id,f.bytes));assert.equal(f.calls.length,0);});
test('corrupt cache and signed ciphertext mismatch do not expose plaintext',async()=>{const f=await fixture(),r=await openAssetReader(f.files,f.options),bad=Buffer.from(f.cipher);bad[20]^=1;let invoked=false;await assert.rejects(r.withAsset(f.bindingId,bad,()=>{invoked=true;}),/asset_hash_mismatch/);assert.equal(invoked,false);assert.equal(f.calls.length,0);const network=await openAssetReader(f.files,{...f.options,fetchImpl:async()=>new Response(bad)});await assert.rejects(network.compare(f.bindingId,f.bytes),/asset_hash_mismatch/);});
test('rollback, equivocation and signature tampering fail before download',async()=>{const f=await fixture();await assert.rejects(openAssetReader(f.files,{...f.options,minimumSequence:10}),/rollback_detected/);await assert.rejects(openAssetReader(f.files,{...f.options,expectedManifestHash:'b'.repeat(64)}),/rollback_detected/);const good=await openAssetReader(f.files,{...f.options,expectedManifestHash:hash(f.files['manifest.json'])});assert.equal(good.sequence,9);const signature=Buffer.alloc(88);await assert.rejects(openAssetReader({...f.files,'manifest.sig':signature},f.options));assert.equal(f.calls.length,0);});
test('redirect restriction, size limit and unexpected JSON fail closed',async()=>{const f=await fixture();for(const url of ['http://release-assets.githubusercontent.com/a','https://evil.invalid/a','https://u@release-assets.githubusercontent.com/a','https://release-assets.githubusercontent.com:8443/a']){let n=0;const get=publicAssetTransport(async()=>{n++;return new Response(null,{status:302,headers:{location:url}});});await assert.rejects(get(f.meta),/invalid_asset_redirect/);assert.equal(n,1);}for(const payload of [Buffer.alloc(f.cipher.length+1),Buffer.alloc(f.cipher.length-1)])await assert.rejects(publicAssetTransport(async()=>new Response(payload))(f.meta),/asset_size_mismatch/);await assert.rejects(publicAssetTransport(async()=>Response.json({id:23}))(f.meta));});
test('key mismatch after package verification is rejected before download',async()=>{const f=await fixture();let n=0;const r=await openAssetReader(f.files,{...f.options,resolveKey:async()=>++n===1?f.key:Buffer.alloc(32,99)});await assert.rejects(r.compare(f.bindingId,f.bytes),/asset_hash_mismatch/);assert.equal(f.calls.length,0);});

test('local catalogue identification is offline and separates digest match from exact vehicle scope',async()=>{
 const f=await fixture(),reader=await openAssetReader(f.files,f.options);
 const vehicle={make:'Fixture',model:'Model',year:2013,engine:'diesel',fuel:'diesel'};
 const result=reader.identifyLocal(f.bytes,vehicle);
 assert.equal(result.status,'catalogue_digest_match');assert.equal(result.matches.length,1);
 assert.equal(result.matches[0].scopeStatus,'match');assert.equal(result.exactScopeSameSizeObjects,1);
 assert.equal(result.referenceBytesCompared,false);assert.equal(result.physicalOriginVerified,false);
 assert.equal(result.compatibilityConfirmed,false);assert.equal(result.executionAuthorized,false);
 assert.equal(reader.identifyLocal(f.bytes,{...vehicle,year:2014}).matches[0].scopeStatus,'other');
 assert.equal(reader.identifyLocal(f.bytes,{...vehicle,engine:''}).matches[0].scopeStatus,'unknown');
 const changed=Buffer.from(f.bytes);changed[0]^=1;
 const missing=reader.identifyLocal(changed,vehicle);assert.equal(missing.status,'not_indexed');assert.equal(missing.exactScopeSameSizeObjects,1);
 assert.equal(result.comparisonCandidateCount,0);assert.deepEqual(result.comparisonCandidates,[]);
 assert.equal(missing.comparisonCandidateCount,1);assert.equal(missing.comparisonCandidates.length,1);
 const lead=missing.comparisonCandidates[0];assert.equal(lead.bindingId,f.bindingId);assert.equal(lead.sameSize,true);
 assert.equal(lead.referenceBytesCompared,false);assert.equal(lead.compatibilityConfirmed,false);
 assert.equal(reader.identifyLocal(changed,{...vehicle,year:2014}).comparisonCandidateCount,0);
 assert.equal(reader.identifyLocal(changed,{...vehicle,fuel:''}).comparisonCandidateCount,0);
 const short=reader.identifyLocal(changed.subarray(0,-1),vehicle);
 assert.equal(short.comparisonCandidates[0].sameSize,false);
 const detached=identificationEvidence(missing);assert.equal(detached.comparisonCandidateCount,1);
 assert.equal(detached.sameSizeComparisonCandidates,1);assert(!JSON.stringify(detached).includes(f.bindingId));
 assert(!JSON.stringify(missing).includes(hash(changed)));assert(!JSON.stringify(result).includes(hash(f.bytes)));
 assert.equal(f.calls.length,0);
 assert.throws(()=>reader.identifyLocal(changed,{...vehicle,vin:'fixture'}),/invalid_asset_scope/);
 const attached=identificationEvidence(result);assert.equal(attached.matchedReferenceCount,1);assert.equal(attached.scopeCounts.match,1);
});
test('reviewed reference region classification accounts for every changed byte, not candidate semantics',async()=>{
 const f=await fixture(true),reader=await openAssetReader(f.files,f.options);
 const changed=Buffer.from(f.bytes);for(const n of [0,5,9,13])changed[n]^=1;
 const result=await reader.compare(f.bindingId,changed,f.cipher);
 assert.equal(result.data.changedBytes,4);assert.equal(result.referenceRegions.status,'reference_regions_only');
 assert.equal(result.referenceRegions.candidateLayoutVerified,false);
 const regions=Object.fromEntries(result.referenceRegions.regions.map(r=>[r.kind,r]));
 assert.equal(regions.program.changedBytes,1);assert.equal(regions.calibration.changedBytes,1);
 assert.equal(regions.metadata.changedBytes,1);assert.equal(result.referenceRegions.unclassifiedChangedBytes,1);
 assert.equal(result.referenceRegions.unclassifiedComparedBytes,f.bytes.length-10);
 assert(!JSON.stringify(result.referenceRegions).includes('"offset"'));assert.equal(f.calls.length,0);
 assert.equal((await reader.compare(f.bindingId,changed.subarray(0,-1),f.cipher)).referenceRegions.status,'different_length');
 assert.equal((await reader.compare(f.bindingId,f.bytes,f.cipher)).referenceRegions.unclassifiedChangedBytes,0);
 assert.equal(applyReviewedChange(f.corpus,f.layoutChange).changed,false);
 const changedLayout={...f.layoutChange,input:{...f.layoutChange.input,regions:[{kind:'program',offset:0,length:1}]}};
 changedLayout.assessment={...changedLayout.assessment,layoutDigest:makeLayout(changedLayout.input,f.corpus).id.slice(7)};
 assert.throws(()=>applyReviewedChange(f.corpus,changedLayout),/record_conflict/);
 assert.throws(()=>applyReviewedChange(f.corpus,{...f.layoutChange,assessment:{...f.layoutChange.assessment,layoutDocumented:false}}),/layout_review_required/);
 const corrupted=structuredClone(f.corpus);corrupted.ecu_comparison_layouts[0].regions[1].offset=1;
 assert.throws(()=>validateLayouts(corrupted),/invalid_reference_layout/);
 const unrelated=structuredClone(f.corpus);unrelated.ecu_comparison_layouts[0].sourceIds=['other'];
 assert.throws(()=>validateLayouts(unrelated),/invalid_reference_layout/);
 const noLayout=await fixture(),noReader=await openAssetReader(noLayout.files,noLayout.options);
 assert.equal((await noReader.compare(noLayout.bindingId,noLayout.bytes,noLayout.cipher)).referenceRegions.status,'no_reviewed_layout');
});
test('explicit file report can be explained in local chat without model, and reset detaches it',async()=>{
 const f=await fixture(true),r=await openAssetReader(f.files,f.options),local=Buffer.from(f.bytes);local[5]^=1;
 const report=await r.compare(f.bindingId,local,f.cipher),evidence=comparisonEvidence(report);
 let calls=0;
 const chat=createKnowledgeChat({orchestrator:createOrchestrator(f.corpus),vehicle:{make:'Fixture',model:'Model',year:2013,engine:'diesel',fuel:'diesel'},fileEvidence:evidence,
  localModel:{draft:async()=>{calls++;throw Error('must not call model');}}});
 const answer=await chat.ask('Expliquer l’analyse du fichier');
 assert.equal(answer.intent,'file_analysis');assert(answer.message.includes('calibration: 1 / 4 B'));
 assert.equal(answer.vehicleVerified,false);assert.equal(answer.publicationAuthorized,false);assert.equal(answer.executionAuthorized,false);
 assert.equal((await chat.ask('Sources')).sources[0].id,'fixture.source');
 assert.equal(calls,0);assert.equal(f.calls.length,0);
 assert(!JSON.stringify(evidence).includes(hash(local)));assert(!JSON.stringify(evidence).includes(f.bytes.toString()));
 chat.reset();assert((await chat.ask('Analyse du fichier')).message.includes('Aucun rapport'));
 chat.close();
});

test('candidate comparison uses one local snapshot and retains only aggregate evidence',async()=>{
 const f=await fixture(),reader=await openAssetReader(f.files,f.options);
 const vehicle={make:'Fixture',model:'Model',year:2013,engine:'diesel',fuel:'diesel'};
 const local=Buffer.from(f.bytes);local[0]^=1;const before=Buffer.from(local);
 const report=await reader.compareCandidates(local,vehicle);
 assert.equal(report.candidateCount,1);assert.equal(report.attemptedCount,1);assert.equal(report.comparedCount,1);
 const group=report.groups.find(x=>x.kind==='firmware');assert.equal(group.closestCount,1);
 assert.equal(group.ranked[0].changedBytes,1);assert.equal(group.ranked[0].bindingId,f.bindingId);
 assert.equal(report.executionAuthorized,false);assert.equal(report.publicationAuthorized,false);
 assert.deepEqual(local,before);assert(!JSON.stringify(report).includes(hash(local)));
 const short=await reader.compareCandidates(local.subarray(0,-1),vehicle);
 assert.equal(short.groups[0].ranked.length,0);assert.equal(short.groups[0].unranked[0].status,'compared');
 assert.equal((await reader.compareCandidates(f.bytes,vehicle)).attemptedCount,0);
 const failure=await openAssetReader(f.files,{...f.options,fetchImpl:async()=>new Response(null,{status:503})});
 const unavailable=await failure.compareCandidates(local,vehicle);
 assert.equal(unavailable.comparedCount,0);assert.equal(unavailable.groups[0].unranked[0].status,'unavailable');
 await assert.rejects(reader.compareCandidates(local,vehicle,{limit:13}),/invalid_candidate_request/);
 const abort=new AbortController();abort.abort();
 await assert.rejects(reader.compareCandidates(local,vehicle,{signal:abort.signal}),{name:'AbortError'});
});

test('candidate chat summary excludes binding identifiers and refuses inconsistent rankings',async()=>{
 const f=await fixture(),reader=await openAssetReader(f.files,f.options);
 const vehicle={make:'Fixture',model:'Model',year:2013,engine:'diesel',fuel:'diesel'};
 const local=Buffer.from(f.bytes);local[0]^=1;
 const report=await reader.compareCandidates(local,vehicle);
 const evidence=candidateEvidence(report),explanation=explainAssetEvidence(evidence,'fr');
 assert.equal(evidence.kind,'candidate_comparison');assert.equal(evidence.groups[0].minimumChangedBytes,1);
 assert.equal(evidence.groups[0].closestCount,1);assert.equal(evidence.sources.length,1);
 for(const value of [f.bindingId,hash(local),local.toString()])assert(!JSON.stringify(evidence).includes(value));
 assert(explanation.message.includes('Distance minimale en octets : 1'));
 assert.equal(explanation.executionAuthorized,false);assert.equal(explanation.publicationAuthorized,false);
 const broken=structuredClone(report);broken.groups[0].closestCount=0;
 assert.throws(()=>candidateEvidence(broken),/invalid_asset_report/);
});

test('dedicated reviewed shortlist filters before truncation and prioritizes common ECU groups',async()=>{
 const {createAssetIdentifier}=require('./asset-identification.cjs');
 const f=await fixture(),base=f.corpus.ecu_references[0],original=f.corpus.ecu_asset_bindings[0],object=f.corpus.ecu_binary_objects[0];
 const corpus={...f.corpus,ecu_references:[],ecu_asset_bindings:[],ecu_binary_objects:[]};
 for(let i=0;i<20;i++){
  const id=String(i).padStart(3,'0'),kind=i<13?'firmware':'calibration';
  const ref={...base,id:'fixture.ref.'+id,kind,software:{...base.software,osId:i>=15?'COMMON':'OTHER-'+id}};
  const obj={...object,id:'fixture.object.'+id,sizeBytes:i<13?f.bytes.length:f.bytes.length+1};
  const b={...original,id:'fixture.binding.'+id,kind,objectId:obj.id,referenceIds:[ref.id]};
  corpus.ecu_references.push(ref);corpus.ecu_binary_objects.push(obj);corpus.ecu_asset_bindings.push(b);
 }
 const identify=createAssetIdentifier(corpus),local=Buffer.from(f.bytes);local[0]^=1;
 const vehicle={make:'Fixture',model:'Model',year:2013,engine:'diesel',fuel:'diesel'};
 const generic=identify(local,vehicle);
 assert.equal(generic.comparisonCandidateCount,20);assert.equal(generic.comparisonCandidates.length,12);
 assert(generic.comparisonCandidates.every(x=>x.kind==='firmware'));
 const reviewed=identify(local,vehicle,{candidateFilter:lead=>lead.kind==='calibration',
  candidateGroup:lead=>corpus.ecu_references.find(r=>r.id===lead.referenceId).software.osId});
 assert.equal(reviewed.comparisonCandidateCount,7);assert.equal(reviewed.comparisonCandidates.length,7);
 assert.deepEqual(reviewed.comparisonCandidates.slice(0,4).map(x=>x.referenceId),
  ['fixture.ref.015','fixture.ref.016','fixture.ref.017','fixture.ref.018']);
 // Excluded aliases must not suppress an eligible binding to the same binary.
 const alias={...corpus.ecu_asset_bindings[15],id:'fixture.binding.000alias',kind:'firmware',referenceIds:['fixture.ref.000']};
 const aliasCorpus={...corpus,ecu_asset_bindings:[alias,...corpus.ecu_asset_bindings]};
 const aliased=createAssetIdentifier(aliasCorpus)(local,vehicle,{candidateFilter:lead=>lead.kind==='calibration'});
 assert.equal(aliased.comparisonCandidateCount,7);
 assert(aliased.comparisonCandidates.some(x=>x.bindingId==='fixture.binding.015'));
});
