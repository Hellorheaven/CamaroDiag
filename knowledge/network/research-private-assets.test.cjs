"use strict";
const test=require('node:test'),a=require('node:assert/strict'),c=require('node:crypto'),fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
const {inspectPrivateAsset,inspectPrivateStructure,compareIntake,compareIntakeCohort}=require('./research-private-assets.cjs');
const {openPrivateIntake}=require('./private-research-intake.cjs');
const {digest,makeCandidate,buildReference}=require('./ecu-reference.cjs');
const {standardize}=require('./diagnostic-standard.cjs');
const {createObjectCodec,stageReviewedAsset}=require('./ecu-asset-library.cjs');
const {applyReviewedChange}=require('./publication-engine.cjs');
const meta={kindHint:'firmware',origin:'authorized_generic',sourceRef:'Fixture'};
const sha=b=>c.createHash('sha256').update(b).digest('hex');
const bytes=Buffer.from([1,2,3,4,0xff,0,6,7]);
const record={recordId:'a'.repeat(64),objectId:sha(bytes),sizeBytes:bytes.length,formatHint:'unknown',metadata:meta};
async function catalogue(){
 let corpus={schema:'camarodiag-knowledge-seed-v1',revision:1,sources:[{id:'fixture.source',url:'https://example.invalid/ref'}],
  entries:[{id:'fixture.vehicle',make:'Fixture',model:'Model',year:2013,engine:'diesel',topic:'general',text:'Synthetic documentation.',source_ids:['fixture.source'],execution_authorized:false}]};
 corpus.entries=standardize(corpus);
 const input={kind:'firmware',format:'bin',controller:{manufacturer:'Fixture',family:'ECU',module:'ECM',hardwarePartNumber:'HW'},
  software:{softwareId:'SW',osId:'OS',calibrations:[]},variantIds:['variant.'+digest(corpus.entries[0].diagnostic_v2.applicability.variants[0])],
  sourceIds:['fixture.source'],origin:'open_licensed'};
 const ref=buildReference(input,{trustedEvaluator:true,candidateDigest:digest(makeCandidate(input)),privacyCleared:true,reidentificationCleared:true,technicalIdentityCleared:true,sourcesCleared:true,rightsCleared:true});
 corpus.ecu_references=[ref];
 const descriptor={kind:'firmware',format:'bin',sha256:sha(bytes),sizeBytes:bytes.length,origin:'open_licensed',regionClass:'generic_program'},referenceIds=[ref.id];
 const assessment={trustedEvaluator:true,artifactDigest:digest(descriptor),bytesInspected:true,noPersonalData:true,noSecrets:true,reidentificationCleared:true,redistributionAuthorized:true,provenanceCleared:true,bindingDigest:digest({descriptor,referenceIds})};
 const objectCodec=createObjectCodec(c.randomBytes(32),'a'.repeat(32)),storage={ensure:async(name,encrypted,verify)=>({releaseId:1,assetId:1,...verify(encrypted)})};
 const change=await stageReviewedAsset({bytes,descriptor,referenceIds,assessment,corpus,objectCodec,storage});
 return applyReviewedChange(corpus,change).corpus;
}
test('exact signed digest and logical vehicle paths do not grant compatibility or publication',async()=>{
 const corpus=await catalogue(),r=inspectPrivateAsset(bytes,record,corpus,12);
 a.equal(r.catalogueDigestMatched,true);a.equal(r.exactBindingCount,1);a.equal(r.documentedPathCount,1);
 a(r.documentedPaths[0].path.includes('firmware/Fixture/Model/2013/diesel'));
 a.equal(r.compatibilityConfirmed,false);a.equal(r.publicationAuthorized,false);
 const other=Buffer.from(bytes);other[0]^=1;
 const unknown=inspectPrivateAsset(other,{...record,objectId:sha(other)},corpus,12);
 a.equal(unknown.catalogueDigestMatched,false);a.equal(unknown.sameSizeCatalogueObjectCount,1);
 a.equal(unknown.documentedPathCount,0);
 a.throws(()=>inspectPrivateAsset(other,record,corpus,12),/invalid_private_asset/);
});
test('structure analysis is local and descriptive, and rejects known non-binary formats',()=>{
 const r=inspectPrivateStructure(bytes,record);a.equal(r.structure.localSizeBytes,bytes.length);a.equal(r.structure.tableDefinitionsVerified,false);
 a.equal(r.publicationAuthorized,false);a.throws(()=>inspectPrivateStructure(bytes,{...record,formatHint:'pdf'}),/raw_binary_review_required/);
 const ac=new AbortController();ac.abort();a.throws(()=>inspectPrivateStructure(bytes,record,{signal:ac.signal}),{name:'AbortError'});
});
test('two actual private intake objects compare without remote access or raw bytes in output',async t=>{
 const root=await fs.mkdtemp(path.join(os.tmpdir(),'cd-private-assets-'));t.after(()=>fs.rm(root,{recursive:true,force:true}));
 const store=await openPrivateIntake(root);
 const first=await store.importBytes(bytes,meta),other=Buffer.from(bytes);other[0]^=1;other[3]^=1;
 const second=await store.importBytes(other,meta);
 const r=await compareIntake(store,first.recordId,second.recordId);
 a.equal(r.comparison.changedBytes,2);a.equal(r.comparison.changedRanges,2);
 a.equal(r.compatibilityConfirmed,false);a.equal(r.publicationAuthorized,false);
 a.equal((await compareIntake(store,first.recordId,first.recordId)).comparison.identical,true);
});

test('private cohort uses verified distinct intake bytes and returns only detached statistics',async t=>{
 const root=await fs.mkdtemp(path.join(os.tmpdir(),'cd-private-cohort-'));t.after(()=>fs.rm(root,{recursive:true,force:true}));
 const store=await openPrivateIntake(root),m={kindHint:'calibration',origin:'manual_review',sourceRef:'Fixture'};
 const ids=[];
 for(const raw of [[0,0,0,0],[1,2,0,0],[1,3,4,0]])ids.push((await store.importBytes(Buffer.from(raw),m)).recordId);
 const r=await compareIntakeCohort(store,ids[0],ids.slice(1));
 a.deepEqual(r.comparison.changedByExactly,[1,1,2]);a.equal(r.comparison.unanimousChangedBytes,1);
 a.equal(r.comparison.conflictingChangedBytes,1);a.equal(r.publicationAuthorized,false);
 for(const id of ids)a(!JSON.stringify(r).includes(id));
 const alias=await store.importBytes(Buffer.from([1,2,0,0]),{...m,sourceRef:'Alias'});
 await a.rejects(compareIntakeCohort(store,ids[0],[ids[1],alias.recordId]),/invalid_calibration_cohort/);
 const ac=new AbortController();ac.abort();
 await a.rejects(compareIntakeCohort(store,ids[0],ids.slice(1),{signal:ac.signal}),{name:'AbortError'});
});

test('private comparison reports boundary alignment for unequal lengths without declaring equivalence',async t=>{
 const root=await fs.mkdtemp(path.join(os.tmpdir(),'cd-private-align-'));t.after(()=>fs.rm(root,{recursive:true,force:true}));
 const store=await openPrivateIntake(root);
 const x=await store.importBytes(Buffer.from([1,2,3,4]),meta);
 const y=await store.importBytes(Buffer.from([9,8,1,2,3,4]),meta);
 for(const [aId,bId] of [[x.recordId,y.recordId],[y.recordId,x.recordId]]){
  const r=await compareIntake(store,aId,bId);
  a.equal(r.comparison.identical,false);
  a.equal(r.endAlignedOverlap.comparedBytes,4);
  a.equal(r.endAlignedOverlap.changedBytes,0);
  a.equal(r.endAlignedOverlap.uncomparedBytes,2);
  a.equal(r.endAlignedOverlap.equivalenceVerified,false);
  a.equal(r.publicationAuthorized,false);
 }
 a.equal((await compareIntake(store,x.recordId,x.recordId)).endAlignedOverlap,null);
 const far=await store.importBytes(Buffer.alloc(5000,0x55),meta);
 a.equal((await compareIntake(store,x.recordId,far.recordId)).endAlignedOverlap,null);
});
