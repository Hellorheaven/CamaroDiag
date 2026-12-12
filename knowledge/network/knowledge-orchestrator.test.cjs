"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),c=require('node:crypto');
const {createOrchestrator,openOrchestrator,compareLocal}=require('./knowledge-orchestrator.cjs');
const {createCodec,createReader}=require('./encrypted-codec.cjs');
const {standardize}=require('./diagnostic-standard.cjs');
const {digest,makeCandidate,buildReference}=require('./ecu-reference.cjs');
const {applyReviewedChange}=require('./publication-engine.cjs');
const {makeCandidate:communityCandidate,digestCandidate:communityDigest}=require('./publication-privacy.cjs');
const {createObjectCodec,stageReviewedAsset}=require('./ecu-asset-library.cjs');
const source={id:'fixture.source',url:'https://example.invalid/ref',verification:'document_reviewed',locator:'Synthetic fixture'};
const entry=(id,extra={})=>({id,make:'Fixture A',model:'Model X',year:2013,engine:'gasoline only',topic:'dtc:P0299',text:'Synthetic boost pressure check',source_ids:[source.id],execution_authorized:false,...extra});
function fixture(){const corpus={schema:'camarodiag-knowledge-seed-v1',revision:9,sources:[source],entries:[entry('fixture.a'),entry('fixture.b',{topic:'dtc:P0299',dtcs:['P0299','P0300'],minimum_matching_dtcs:2}),entry('fixture.c',{topic:'dtc:P1299'}),entry('fixture.d',{safety_critical:true})]};corpus.entries=standardize(corpus);return corpus;}
const vehicle={make:'Fixture A',model:'Model X',year:2013,engine:'gasoline only',propulsion:'combustion',fuel:'gasoline'};
const request=(v=vehicle,dtcs=['P0299'])=>({vehicle:v,dtcs,symptoms:'boost pressure'});
const controller={manufacturer:'Fixture',family:'ECU-A',module:'ECM',hardwarePartNumber:'HW-100'};
const software={softwareId:'SW-200',osId:'OS-300',calibrations:[{calId:'CAL-1',cvn:'12345678'}]};
function addRef(corpus,kind='firmware'){const input={kind,format:'bin',controller,software,variantIds:['variant.'+digest(corpus.entries[0].diagnostic_v2.applicability.variants[0])],sourceIds:[source.id],origin:'manufacturer'};const r=buildReference(input,{trustedEvaluator:true,candidateDigest:digest(makeCandidate(input)),privacyCleared:true,reidentificationCleared:true,technicalIdentityCleared:true,sourcesCleared:true,rightsCleared:true});corpus.ecu_references=[...(corpus.ecu_references??[]),r];return r;}
test('documented exact scope, combined-code prerequisite and sources preserved',()=>{const r=createOrchestrator(fixture()).run('diagnose',request());assert.equal(r.evidenceOnly,true);assert.equal(r.executionAuthorized,false);assert.equal(r.data.hits.find(x=>x.recordId==='fixture.a').status,'documented_scope');assert.equal(r.data.hits.find(x=>x.recordId==='fixture.b').status,'scope_unconfirmed');assert.equal(r.data.hits[0].sourceReferences[0].id,source.id);assert(!r.data.hits.some(x=>x.recordId==='fixture.c'));});
test('generic code can yield cross-make hypothesis; sensitive or incomplete combination cannot',()=>{const o=createOrchestrator(fixture()),r=o.run('diagnose',request({...vehicle,make:'Fixture B',model:'Model Y'}));assert.deepEqual(r.data.hits.map(x=>[x.recordId,x.status]),[['fixture.a','analogy']]);assert.equal(o.run('diagnose',request({...vehicle,make:'Fixture B'},['P1299'])).data.hits.length,0);});
test('unavailable vehicle information and missing scope are not a confirmed match',()=>{const r=createOrchestrator(fixture()).run('diagnose',request({}));assert(r.data.hits.every(x=>x.status==='scope_unconfirmed'));});
test('typed tools reject arbitrary command, path, personal identifier and model-provided buffers',()=>{const o=createOrchestrator(fixture());for(const [name,args] of [['flash',{}],['diagnose',{...request(),vin:'anything'}],['diagnose',{...request(),symptoms:'user@example.invalid'}],['compare_local',{path:'/etc/passwd'}],['compare_local',{}],['list_assets',{vehicle:{market:'US'}}]])assert.throws(()=>o.run(name,args));});
test('ECU paired software identity is linked to references but not to byte equality',()=>{const corpus=fixture(),ref=addRef(corpus),o=createOrchestrator(corpus);const find=(s,ctrl=controller)=>o.run('identify_ecu',{controller:ctrl,software:s,kinds:['firmware']}).data.results[0];assert.equal(find(software).status,'known_identity');assert.deepEqual(find(software).referenceIds,[ref.id]);assert.equal(find(software).binaryIdentical,false);assert.equal(find({...software,calibrations:[{calId:'CAL-1',cvn:'87654321'}]}).status,'unknown_identity');assert.equal(find(software,{...controller,hardwarePartNumber:null}).status,'incomplete_identity');});
test('firmware index and vehicle navigation share the same approved asset; no download or flash authority',async()=>{let corpus=fixture();const ref=addRef(corpus),bytes=Buffer.from('synthetic only'),descriptor={kind:'firmware',format:'bin',sha256:c.createHash('sha256').update(bytes).digest('hex'),sizeBytes:bytes.length,origin:'open_licensed',regionClass:'generic_program'},referenceIds=[ref.id],assessment={trustedEvaluator:true,artifactDigest:digest(descriptor),bytesInspected:true,noPersonalData:true,noSecrets:true,reidentificationCleared:true,redistributionAuthorized:true,provenanceCleared:true,bindingDigest:digest({descriptor,referenceIds})};const storage={ensure:async(name,encrypted,verify)=>({releaseId:1,assetId:1,...verify(encrypted)})};corpus=applyReviewedChange(corpus,await stageReviewedAsset({bytes,descriptor,assessment,referenceIds,corpus,objectCodec:createObjectCodec(c.randomBytes(32),'a'.repeat(32)),storage})).corpus;const o=createOrchestrator(corpus),assets=o.run('list_assets',{vehicle:{make:'Fixture A',year:2013,fuel:'gasoline'},kind:'firmware'}).data;assert.equal(assets.total,1);const matching=o.run('identify_ecu',{controller,software,kinds:['firmware']}).data.results[0];assert.equal(matching.availableAssets[0].objectId,assets.assets[0].objectId);assert.equal(assets.compatibilityConfirmed,false);assert.equal(matching.flashAuthorized,false);assert.equal(o.run('list_assets',{vehicle:{fuel:'diesel'}}).data.total,0);});
test('local comparison only exposes aggregate changes, not raw content or unique fingerprints',()=>{const a=Buffer.from([1,2,3,4]),b=Buffer.from([1,9,3,8,7]);const r=compareLocal(a,b);assert.equal(r.changedBytes,2);assert.equal(r.changedRanges,2);assert.equal(r.appendedBytes,1);assert.equal(r.identical,false);assert.equal(r.executionAuthorized,false);assert(!Object.hasOwn(r,'sha256'));assert.equal(createOrchestrator(fixture()).run('compare_local',{}, {reference:a,observed:a}).data.identical,true);});
test('signed read-only package opens without signing secret; tamper and downgrade fail',async()=>{const kp=c.generateKeyPairSync('ed25519'),key=c.randomBytes(32),keyId='a'.repeat(32),publicKey=kp.publicKey.export({format:'pem',type:'spki'});const options={trustedPublicKey:publicKey,signingKeyId:'fixture',resolveKey:async()=>key};const writer=createCodec({...options,signingPrivateKey:kp.privateKey.export({format:'pem',type:'pkcs8'}),newKey:async()=>({id:keyId,key})});const prev={schema:'camarodiag-knowledge-encrypted-manifest-v1',sequence:8,release_tag:'v0.8.0',published_at:new Date().toISOString(),signing_key_id:'fixture',content_key_id:'b'.repeat(32),corpus_schema:'camarodiag-knowledge-seed-v1',corpus_revision:8,compression:'zstd',cipher:'aes-256-gcm',nonce:Buffer.alloc(12).toString('base64'),plaintext_size_bytes:1,compressed_size_bytes:1};const files=await writer.seal(fixture(),prev),reader=createReader(options);assert.deepEqual(Object.keys(reader),['open']);const expectedManifestHash=c.createHash('sha256').update(files['manifest.json']).digest('hex');const {orchestrator,sequence,manifestHash}=await openOrchestrator(files,{...options,minimumSequence:9,expectedManifestHash});assert.equal(sequence,9);assert.equal(manifestHash,expectedManifestHash);await assert.rejects(openOrchestrator(files,{...options,minimumSequence:9,expectedManifestHash:'0'.repeat(64)}),/rollback_detected/);await assert.rejects(openOrchestrator(files,{...options,minimumSequence:9,expectedManifestHash:'invalid'}),/invalid_release_floor/);assert.equal((await openOrchestrator(files,{...options,minimumSequence:8,expectedManifestHash:'0'.repeat(64)})).sequence,9);assert.equal(orchestrator.run('diagnose',request()).data.hits[0].status,'documented_scope');await assert.rejects(openOrchestrator(files,{...options,minimumSequence:10}),/rollback_detected/);const bad=Buffer.from(files['knowledge.enc']);bad[0]^=1;await assert.rejects(openOrchestrator({...files,'knowledge.enc':bad},options));assert.throws(()=>createCodec(options));});

test('community references are isolated, scope-bound and require every observed code',()=>{
 const corpus=fixture(),variantId='variant.'+digest(corpus.entries[0].diagnostic_v2.applicability.variants[0]);
 const input={kind:'repair_confirmed',variantId,dtcs:['P0299','P0300'],findingId:'fixture.finding',resolutionId:'fixture.resolution',referenceIds:[source.id]};
 const catalog={variantIds:new Set([variantId]),findingIds:new Set([input.findingId]),resolutionIds:new Set([input.resolutionId]),referenceIds:new Set([source.id])};
 const assessment={trustedEvaluator:true,candidateDigest:communityDigest(communityCandidate(input,catalog)),noPersonalData:true,reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};
 const shared=applyReviewedChange(corpus,{kind:'community',input,catalog,assessment}).corpus;
 const o=createOrchestrator(shared),r=o.run('diagnose',request(vehicle,['P0299','P0300'])).data;
 assert.equal(r.communityLeads.length,1);assert.equal(r.communityLeads[0].findingResolved,false);assert.equal(r.communityLeads[0].resolutionResolved,false);
 assert.equal(r.communityLeads[0].sourceReferences[0].id,source.id);assert.equal(r.communityLeads[0].executionAuthorized,false);
 assert(!r.hits.some(h=>h.recordId.startsWith('community.')));
 for(const query of [request(vehicle,['P0299']),request({...vehicle,year:2014},['P0299','P0300']),request({},['P0299','P0300'])])
  assert.equal(o.run('diagnose',query).data.communityLeads.length,0);
 assert.throws(()=>createOrchestrator({...shared,community_entries:[{...shared.community_entries[0],uid:'private'}]}),/invalid_community/);
});

test('alternative community outcomes remain separate and are surfaced even when display is limited',()=>{
 const {makeDefinition,definitionBundleDigest}=require('./community-definitions.cjs');
 const extra={id:'fixture.second',url:'https://example.invalid/second'};
 const corpus=fixture();corpus.sources.push(extra);
 const variantId='variant.'+digest(corpus.entries[0].diagnostic_v2.applicability.variants[0]);
 function job(resolution,referenceIds=[source.id],dtcs=['P0299']){
  const scope={variantId,dtcs,referenceIds};
  const definitions=[makeDefinition({kind:'finding',...scope,text:{fr:'Anomalie de contact',en:'Contact fault'}}),
    makeDefinition({kind:'resolution',...scope,text:resolution})];
  const input={kind:'repair_confirmed',...scope,findingId:definitions[0].id,resolutionId:definitions[1].id};
  const catalog={variantIds:new Set([variantId]),findingIds:new Set([input.findingId]),resolutionIds:new Set([input.resolutionId]),referenceIds:new Set([source.id,extra.id])};
  const candidate=communityCandidate(input,catalog);
  const assessment={trustedEvaluator:true,candidateDigest:communityDigest(candidate),noPersonalData:true,
   reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};
  const definitionAssessment={bundleDigest:definitionBundleDigest(candidate,definitions),trustedEvaluator:true,noPersonalData:true,
   reidentificationRiskCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true,independentReview:true};
  return {kind:'community',input,catalog,assessment,definitions,definitionAssessment};
 }
 const outcome={fr:'Connexion remise en état',en:'Connection restored'};
 const first=applyReviewedChange(corpus,job(outcome,[source.id,extra.id].sort())).corpus;
 // Content-addressed definition IDs change when references change. Exact
 // bilingual definitions still identify an equivalent technical observation.
 assert.equal(applyReviewedChange(first,job(outcome)).changed,false);
 const onlyOne=applyReviewedChange(corpus,job(outcome)).corpus;
 assert.throws(()=>applyReviewedChange(onlyOne,job(outcome,[extra.id])),{code:'community_reference_reconciliation_required'});
 const other={fr:'Connecteur remplacé',en:'Connector replaced'};
 const shared=applyReviewedChange(first,job(other)).corpus;
 const o=createOrchestrator(shared);
 const result=o.run('diagnose',request()).data;
 assert.equal(result.communityLeads.length,2);
 assert(result.communityLeads.every(x=>x.alternativeOutcome===true&&!x.vehicleVerified&&!x.executionAuthorized));
 const limited=o.run('diagnose',{...request(),limit:1}).data;
 assert.equal(limited.communityLeads.length,1);assert.equal(limited.communityLeads[0].alternativeOutcome,true);
 const {renderAnswer}=require('./knowledge-chat-console.cjs');
 assert.match(renderAnswer({communityLeads:result.communityLeads},'fr'),/pistes alternatives/);
 assert.match(renderAnswer({communityLeads:result.communityLeads},'en'),/alternatives, not a consensus/);
 assert.equal(createOrchestrator(first).run('diagnose',request()).data.communityLeads[0].alternativeOutcome,undefined);
});

test('traceability distinguishes declared source review, locator and vehicle applicability',()=>{
 const corpus=fixture(),hit=()=>createOrchestrator(corpus).run('diagnose',request()).data.hits.find(h=>h.recordId==='fixture.a');
 assert.deepEqual(hit().traceability,{uniqueSources:1,sourcesWithLocator:1,sourcesWithReviewDeclared:1,recordVerification:null,vehicleVerified:false});
 const {renderAnswer}=require('./knowledge-chat-console.cjs');
 assert.match(renderAnswer({evidence:[hit()]},'fr'),/Traçabilité : 1 source/);
 assert.match(renderAnswer({evidence:[hit()]},'en'),/declared document review/);
 const legacy={schema:corpus.schema,revision:corpus.revision,
  sources:[{id:source.id,url:source.url}],entries:[entry('fixture.a')]};
 const unknown=createOrchestrator(legacy).run('diagnose',request()).data.hits[0];
 assert.equal(unknown.traceability.uniqueSources,1);
 assert.equal(unknown.traceability.sourcesWithLocator,0);
 assert.equal(unknown.traceability.sourcesWithReviewDeclared,0);
 assert.equal(unknown.traceability.vehicleVerified,false);
 assert.match(renderAnswer({evidence:[unknown]},'fr'),/Métadonnées documentaires incomplètes/);
 assert.match(renderAnswer({evidence:[unknown]},'en'),/Incomplete documentary metadata/);
});

test('coverage counts all eligible local references before limit and identifies codes with no matching record',()=>{
 const corpus=fixture();
 corpus.entries=standardize({...corpus,entries:[
  ...Array.from({length:35},(_,i)=>entry('fixture.covered-'+String(i).padStart(2,'0'))),
  entry('fixture.analogy',{make:'Other A',model:'Other X',topic:'dtc:P0300'})
 ]});
 const r=createOrchestrator(corpus).run('diagnose',{...request(vehicle,['P0299','P0300','P0123']),limit:1}).data;
 assert.equal(r.hits.length,1);
 assert.equal(r.coverage.totalDocumentaryMatches,36);
 const rows=Object.fromEntries(r.coverage.codes.map(c=>[c.code,c]));
 assert.equal(rows.P0299.documentaryMatches,35);
 assert.equal(rows.P0299.status,'documented_scope');
 assert.equal(rows.P0300.status,'analogy');
 assert.equal(rows.P0123.status,'no_matching_reference');
 assert.equal(r.coverage.vehicleVerified,false);
});

test('qualification explains distinct vehicle alternatives without merging their requirements',()=>{
 const corpus=fixture();
 const row=entry('fixture.alternatives',{dtcs:['P0299','P0300'],minimum_matching_dtcs:2,applications:[
  {year:2013,engine:'gasoline only',market:'Europe'},
  {year:2013,engine:'gasoline only',transmission:'Manual'}
 ]});
 corpus.entries=standardize({...corpus,entries:[row]});
 const o=createOrchestrator(corpus);
 const first=o.run('diagnose',request()).data.hits[0];
 assert.equal(first.status,'scope_unconfirmed');
 assert.equal(first.qualification.scopeOptionCount,2);
 assert.deepEqual(first.qualification.scopeOptions.map(x=>x.missing),[['market'],['transmission']]);
 assert.deepEqual(first.qualification.prerequisites,['required_dtc_combination']);
 const matched=o.run('diagnose',request({...vehicle,transmission:'Manual'},['P0299','P0300'])).data.hits[0];
 assert.equal(matched.status,'documented_scope');
 assert.deepEqual(matched.qualification.scopeOptions,[{status:'match',missing:[],conflicting:[]}]);
 assert.deepEqual(matched.qualification.prerequisites,[]);
 const {renderAnswer}=require('./knowledge-chat-console.cjs');
 assert.match(renderAnswer({evidence:[first]},'fr'),/Variante possible 1: à vérifier : marché/);
 assert.match(renderAnswer({evidence:[first]},'en'),/Scope option 2: verify: transmission/);
});
