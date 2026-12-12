"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {digest}=require('./ecu-reference.cjs');
const {makePair}=require('./ecu-table-comparison.cjs');
const {prepareSemanticPacket,interpretSemanticSelection,annotateDossier}=require('./table-review-semantic.cjs');
const {createLocalDocumentaryAdvisor}=require('./knowledge-local-model.cjs');
const [a,b]=['a','b'].map(x=>'asset-ref.'+x.repeat(64));
function fixture(){
 const variant={scope_status:'documented_scope',make:'Fixture',model:'Synthetic',model_year:{from:2012,to:2013}};
 const variantId='variant.'+digest(variant);
 const ref={id:'fixture.ref',controller:{manufacturer:'Fixture',family:'Family',module:'ECM',hardwarePartNumber:'HW'},
  software:{osId:'OS'},variantIds:[variantId],sourceIds:['fixture.source']};
 const entry=(id,text,options={})=>({id,execution_authorized:false,diagnostic_v2:{
  applicability:{variants:[options.variant??variant],requires_individual_verification:options.uncertain??false},
  diagnostic:{safety_critical:options.critical??false},content:{original_text:text},
  evidence:{execution_authorized:false,references:[{source_id:options.source??'fixture.source'}]}}});
 const corpus={sources:[{id:'fixture.source'}],ecu_references:[ref],
  ecu_binary_objects:[{id:'object.a',sizeBytes:32},{id:'object.b',sizeBytes:32}],
  ecu_asset_bindings:[a,b].map((id,i)=>({id,objectId:i?'object.b':'object.a',kind:'calibration',format:'bin',referenceIds:[ref.id],executionAuthorized:false})),
  entries:[
   entry('fixture.good','Synthetic pressure label is associated with a pressure unit.'),
   entry('fixture.wrongscope','Pressure label uses a different scope.',{variant:{...variant,model:'Other'}}),
   entry('fixture.wrongsource','Pressure label uses another source.',{source:'fixture.other'}),
   entry('fixture.uncertain','Pressure label is uncertain.',{uncertain:true}),
   entry('fixture.critical','Pressure label concerns safety.',{critical:true}),
   entry('fixture.private','Pressure label contact test@example.invalid.'),
   entry('fixture.operational','Pressure label write operation.'),
   entry('fixture.unrelated','Synthetic colour description.')
  ]};
 const enc=offset=>({offset,type:'U8',endian:'LE',scaleNumerator:1,biasNumerator:0,denominator:1});
 const input={referenceBindingId:a,candidateBindingId:b,referenceSize:32,candidateSize:32,sourceIds:['fixture.source'],
  tables:[{id:'fixture.pressure',name:{fr:'Pression fictive',en:'Synthetic pressure'},rows:1,columns:1,
   values:{unit:'unit',reference:enc(0),candidate:enc(1)},xAxis:null,yAxis:null}]};
 const dossier={schema:'camarodiag-documentary-dossier-v1',status:'documentary_review_required',
  independentReviewRequired:true,documentaryDefinitionsVerified:false,executionAuthorized:false,publicationAuthorized:false,
  proposal:{input,pairId:makePair(input,corpus).id,evidence:[{tableId:'fixture.pressure'}]},
  numericPreflight:{rows:[{tableId:'fixture.pressure',passed:true}]}};
 return {corpus,dossier};
}
const response=selection=>new Response(JSON.stringify({done:true,done_reason:'stop',message:{role:'assistant',content:JSON.stringify(selection)}}));
const selection={tables:[{token:'T1',status:'possible_support',references:['E1']}]};
test('semantic packet includes only relevant exact-scope excerpts, without private or binary fields',()=>{
 const {corpus,dossier}=fixture();
 // The unrelated record shares the generic word Synthetic; remove it from this fixture.
 corpus.entries.pop();
 const prepared=prepareSemanticPacket(corpus,dossier);
 assert.equal(prepared.packet.tables.length,1);assert.equal(prepared.mapping[0].rows.length,1);
 assert.equal(prepared.mapping[0].rows[0].recordId,'fixture.good');
 const json=JSON.stringify(prepared.packet);
 for(const hidden of ['fixture.good','fixture.source','offset','referenceBindingId','test@example.invalid','write operation','different scope'])assert(!json.includes(hidden));
 const result=interpretSemanticSelection(selection,prepared);
 assert.equal(result.rows[0].status,'possible_support');
 assert.deepEqual(result.rows[0].references,[{recordId:'fixture.good',sourceIds:['fixture.source']}]);
 assert.equal(result.documentaryDefinitionsVerified,false);assert.equal(result.publicationAuthorized,false);
});
test('unknown tokens, false authority and invalid numeric proposal are rejected',()=>{
 const {corpus,dossier}=fixture();corpus.entries.pop();
 const p=prepareSemanticPacket(corpus,dossier);
 for(const bad of [{tables:[]},{tables:[{...selection.tables[0],references:['E2']}]},
  {tables:[{...selection.tables[0],status:'verified'}]},{tables:[{...selection.tables[0],references:[]}]},
  {...selection,publicationAuthorized:true}])assert.throws(()=>interpretSemanticSelection(bad,p),/invalid_documentary_advisory/);
 const invalid=structuredClone(dossier);invalid.numericPreflight.rows[0].passed=false;
 assert.throws(()=>prepareSemanticPacket(corpus,invalid),/invalid_documentary_advisory/);
});
test('local model adapter sends only packet to fixed loopback endpoint and validates response',async()=>{
 const {corpus,dossier}=fixture();corpus.entries.pop();
 const calls=[];
 const advisor=createLocalDocumentaryAdvisor({model:'fixture',localOnlyAcknowledged:true,fetchImpl:async(url,options)=>{
  calls.push({url,options});return response(selection);
 }});
 const result=await advisor.advise(corpus,dossier);
 assert.equal(result.rows[0].status,'possible_support');
 assert.equal(calls[0].url,'http://127.0.0.1:11434/api/chat');assert.equal(calls[0].options.redirect,'error');
 const body=JSON.parse(calls[0].options.body);
 assert.equal(body.stream,false);assert(!Object.hasOwn(body,'tools'));assert(!JSON.stringify(body).includes(a));
 assert.equal((await advisor.advise({...corpus,entries:[]},dossier)).status,'no_eligible_evidence');
 assert.equal(calls.length,1);
 assert.throws(()=>createLocalDocumentaryAdvisor({model:'fixture'}),/local_model_unavailable/);
 const ac=new AbortController();ac.abort();
 await assert.rejects(advisor.advise(corpus,dossier,{signal:ac.signal}),{name:'AbortError'});
});
test('annotation preserves unsigned proposal when model fails and rejects foreign references',async()=>{
 const {corpus,dossier}=fixture();corpus.entries.pop();
 const advisor=createLocalDocumentaryAdvisor({model:'fixture',localOnlyAcknowledged:true,fetchImpl:async()=>response(selection)});
 const good=await annotateDossier(corpus,dossier,advisor);
 assert.equal(good.semanticAdvisory.rows[0].status,'possible_support');assert.equal(good.publicationAuthorized,false);
 const broken=await annotateDossier(corpus,dossier,{advise:async()=>{throw Error('offline');}});
 assert.equal(broken.semanticAdvisory.status,'model_unavailable');assert.deepEqual(broken.proposal,dossier.proposal);
 const contaminated=structuredClone(good.semanticAdvisory);contaminated.rows[0].references[0].recordId='private';
 const bad=await annotateDossier(corpus,dossier,{advise:async()=>contaminated});
 assert.equal(bad.semanticAdvisory.status,'model_unavailable');
 assert(!JSON.stringify(bad).includes('"private"'));
});
