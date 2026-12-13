"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const {makePair}=require('./ecu-table-comparison.cjs');
const {prepareReviewDossier}=require('./table-review-dossier.cjs');
const [a,b,c]=['a','b','c'].map(x=>'asset-ref.'+x.repeat(64));
const request={referenceBindingId:a,candidateBindingId:b};
const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
const enc=(offset,type='U8')=>({offset,type,endian:'LE',scaleNumerator:1,biasNumerator:0,denominator:1});
const table=(id,x,y,type='U8')=>({id,name:{fr:'Scalaire fictif',en:'Synthetic scalar'},rows:1,columns:1,
 values:{unit:'unit',reference:enc(x,type),candidate:enc(y,type)},xAxis:null,yAxis:null});
function fixture(){
 const bytes=[Buffer.alloc(32,1),Buffer.alloc(32,2),Buffer.alloc(32,3)];
 bytes[1].writeFloatLE(NaN,12);
 const ref={id:'fixture.ref',controller:{manufacturer:'Fixture',family:'Family',module:'ECM',hardwarePartNumber:'HW'},
  software:{osId:'OS'},variantIds:['fixture.variant'],sourceIds:['fixture.source']};
 const corpus={sources:[{id:'fixture.source',title:'Synthetic source'}],ecu_references:[ref],
  ecu_binary_objects:bytes.map((x,i)=>({id:'object.'+i,sizeBytes:32,sha256:sha(x)})),
  ecu_asset_bindings:[a,b,c].map((id,i)=>({id,objectId:'object.'+i,kind:'calibration',format:'bin',referenceIds:[ref.id],executionAuthorized:false})),
  ecu_table_pairs:[]};
 const pair=(x,y,tables)=>makePair({referenceBindingId:x,candidateBindingId:y,referenceSize:32,candidateSize:32,
  sourceIds:['fixture.source'],tables},corpus);
 corpus.ecu_table_pairs=[pair(a,c,[table('fixture.bad',8,16,'F32'),table('fixture.good',0,4)]),
  pair(c,b,[table('fixture.bad',16,12,'F32'),table('fixture.good',4,0)]),
  pair(a,b,[table('fixture.old',20,20)])];
 const calls=[],released=[];
 const reader={withAsset:async(id,_,consume,signal)=>{
  signal?.throwIfAborted();calls.push(id);
  const plain=Buffer.from(bytes[[a,b,c].indexOf(id)]);
  try{return await consume({plain});}finally{plain.fill(0);released.push(plain);}
 }};
 return {corpus,pair,reader,calls,released,bytes};
}
test('dossier retains only numerically valid additions and all prior reviewed tables',async()=>{
 const f=fixture(),before=JSON.stringify(f.corpus);
 const report=await prepareReviewDossier({corpus:f.corpus,sequence:10,request,reader:f.reader});
 assert.equal(report.status,'documentary_review_required');
 assert.deepEqual(report.proposal.input.tables.map(t=>t.id),['fixture.good','fixture.old']);
 assert.deepEqual(report.proposal.evidence.map(e=>e.tableId),['fixture.good']);
 assert.equal(report.numericPreflight.passedCount,1);
 assert.equal(report.numericPreflight.tableCount,2);
 assert.equal(report.qualification.counts.numeric_conflict,1);
 assert.equal(report.qualification.counts.single_reference_path,1);
 assert.equal(report.qualification.independentSourcesVerified,false);
 assert.equal(report.qualification.publicationAuthorized,false);
 assert.equal(report.proposal.kind,'ecu_table_pair_extension');
 assert.equal(report.proposal.expectedPairId,f.corpus.ecu_table_pairs[2].id);
 assert.equal(report.proposal.pairId,makePair(report.proposal.input,f.corpus).id);
 assert.equal(report.sources[0].documentDigestRequired,true);
 assert.equal(report.publicationAuthorized,false);
 assert.equal(report.documentaryDefinitionsVerified,false);
 assert(!Object.hasOwn(report.proposal,'assessment'));
 assert.equal(JSON.stringify(f.corpus),before);
 assert.deepEqual(f.calls,[a,b]);
 assert(f.released.every(buf=>buf.every(n=>n===0)));
});
test('all rejected additions remain held and produce no proposal',async()=>{
 const f=fixture();
 f.corpus.ecu_table_pairs[0]=f.pair(a,c,[table('fixture.bad',8,16,'F32')]);
 f.corpus.ecu_table_pairs[1]=f.pair(c,b,[table('fixture.bad',16,12,'F32')]);
 const report=await prepareReviewDossier({corpus:f.corpus,sequence:10,request,reader:f.reader});
 assert.equal(report.status,'numeric_review_required');assert.equal(report.proposal,null);
 assert.equal(report.numericPreflight.passedCount,0);
});
test('no new candidate requires no downloads and cancellation or corrupted references fail closed',async()=>{
 const f=fixture();
 const report=await prepareReviewDossier({corpus:{...f.corpus,ecu_table_pairs:[]},sequence:10,request});
 assert.equal(report.proposal,null);assert.equal(report.numericPreflight,null);
 assert.deepEqual(f.calls,[]);
 const ac=new AbortController();ac.abort();
 await assert.rejects(prepareReviewDossier({corpus:f.corpus,sequence:10,request,reader:f.reader,signal:ac.signal}),{name:'AbortError'});
 f.bytes[0][31]^=1;
 await assert.rejects(prepareReviewDossier({corpus:f.corpus,sequence:10,request,reader:f.reader}),/asset_hash_mismatch/);
 assert(f.released.every(buf=>buf.every(n=>n===0)));
 await assert.rejects(prepareReviewDossier({corpus:f.corpus,sequence:0,request,reader:f.reader}),/invalid_documentary_sequence/);
});

test('qualification distinguishes advisory conflict and incomplete search without authorizing publication',async()=>{
 const f=fixture(),{qualifyReviewDossier}=require('./table-review-qualification.cjs');
 const dossier=await prepareReviewDossier({corpus:f.corpus,sequence:10,request,reader:f.reader});
 const advisory={status:'unverified_model_advice',publicationAuthorized:false,executionAuthorized:false,
  independentReviewRequired:true,documentaryDefinitionsVerified:false,
  rows:[{tableId:'fixture.good',status:'possible_conflict'}]};
 const conflict=qualifyReviewDossier({...dossier,semanticAdvisory:advisory});
 assert.equal(conflict.counts.semantic_conflict,1);
 const incomplete=qualifyReviewDossier({...dossier,draft:{...dossier.draft,truncated:true}});
 assert.equal(incomplete.counts.incomplete_search,1);
 assert.equal(incomplete.searchComplete,false);
 assert.throws(()=>qualifyReviewDossier({...dossier,publicationAuthorized:true}),/invalid_documentary_qualification/);
});
