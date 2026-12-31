"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {digest}=require('./ecu-reference.cjs');
const {normalize}=require('./diagnostic-standard.cjs');
const {makePair}=require('./ecu-table-comparison.cjs');
const {prepareSemanticPacket,validateSemanticPacket,interpretSemanticSelection,annotateDossier}=require('./table-review-semantic.cjs');
const {createLocalDocumentaryAdvisor}=require('./knowledge-local-model.cjs');
const [a,b,via]=['a','b','c'].map(x=>'asset-ref.'+x.repeat(64));
function fixture(){
 const source={id:'fixture.source',verification:'document_reviewed',locator:'Synthetic fixture'};
 const base={make:'Fixture',model:'Synthetic',year_from:2012,year_to:2013,engine:'diesel',topic:'general:pressure',text:'Synthetic pressure description.',source_ids:[source.id],execution_authorized:false};
 const variant=normalize({...base,id:'fixture.base'},new Map([[source.id,source]])).applicability.variants[0];
 const variantId='variant.'+digest(variant);
 const ref={id:'fixture.ref',controller:{manufacturer:'Fixture',family:'Family',module:'ECM',hardwarePartNumber:'HW'},
  software:{osId:'OS'},variantIds:[variantId],sourceIds:['fixture.source']};
 const indexed={id:'fixture.indexed',verification:'indexed_excerpt',locator:'Index only'};
 const other={id:'fixture.other',verification:'document_reviewed',locator:'Other document'};
 const sourceIndex=new Map([source,indexed,other].map(s=>[s.id,s]));
 const entry=(id,text,options={})=>{
  const raw={...base,id,text,model:options.variant?.model??base.model,
   topic:options.dtc?'dtc:P0300':base.topic,source_ids:[options.source??source.id],
   ...(options.critical?{safety_critical:true}:{}),...(options.uncertain?{applicability:['specific equipment']}:{}),
   ...(options.protocol?{protocol_status:'unconfirmed'}:{})};
  const d=normalize(raw,sourceIndex);
  if(options.noLocator)d.evidence.references[0].locator=null;
  return {...raw,diagnostic_v2:d};
 };
 const corpus={sources:[source,indexed,other],ecu_references:[ref],
  ecu_binary_objects:['a','b','c'].map(id=>({id:'object.'+id,sizeBytes:32})),
  ecu_asset_bindings:[a,b,via].map((id,i)=>({id,objectId:'object.'+['a','b','c'][i],kind:'calibration',format:'bin',referenceIds:[ref.id],executionAuthorized:false})),
  entries:[
   entry('fixture.good','Synthetic pressure label is associated with a pressure unit.'),
   entry('fixture.wrongscope','Pressure label uses a different scope.',{variant:{...variant,model:'Other'}}),
   entry('fixture.wrongsource','Pressure label uses another source.',{source:'fixture.other'}),
   entry('fixture.uncertain','Pressure label is uncertain.',{uncertain:true}),
   entry('fixture.critical','Pressure label concerns safety.',{critical:true}),
   entry('fixture.private','Pressure label contact test@example.invalid.'),
   entry('fixture.operational','Pressure label write operation.'),
   entry('fixture.unrelated','Synthetic colour description.'),
   entry('fixture.dtc','Pressure label under a diagnostic code.',{dtc:true}),
   entry('fixture.protocol','Pressure label with unverified protocol.',{protocol:true}),
   entry('fixture.nolocator','Pressure label with no locator.',{noLocator:true}),
   entry('fixture.indexonly','Pressure label indexed only.',{source:indexed.id})
  ]};
 const enc=offset=>({offset,type:'U8',endian:'LE',scaleNumerator:1,biasNumerator:0,denominator:1});
 const input={referenceBindingId:a,candidateBindingId:b,referenceSize:32,candidateSize:32,sourceIds:['fixture.source'],
  tables:[{id:'fixture.pressure',name:{fr:'Pression fictive',en:'Synthetic pressure'},rows:1,columns:1,
   values:{unit:'unit',reference:enc(0),candidate:enc(1)},xAxis:null,yAxis:null}]};
 const intermediate=(x,y,from,to)=>makePair({...input,referenceBindingId:x,candidateBindingId:y,
  tables:[{...input.tables[0],values:{unit:'unit',reference:enc(from),candidate:enc(to)}}]},corpus);
 const leftPair=intermediate(a,via,0,4),rightPair=intermediate(via,b,4,1);
 corpus.ecu_table_pairs=[leftPair,rightPair];
 const witness={viaBindingId:via,leftPairId:leftPair.id,rightPairId:rightPair.id,sourceIds:['fixture.source']};
 const dossier={schema:'camarodiag-documentary-dossier-v1',status:'documentary_review_required',
  independentReviewRequired:true,documentaryDefinitionsVerified:false,executionAuthorized:false,publicationAuthorized:false,
  proposal:{input,pairId:makePair(input,corpus).id,evidence:[{tableId:'fixture.pressure',witnesses:[witness]}]},
  numericPreflight:{rows:[{tableId:'fixture.pressure',passed:true}]}};
 return {corpus,dossier};
}
const response=selection=>new Response(JSON.stringify({done:true,done_reason:'stop',message:{role:'assistant',content:JSON.stringify(selection)}}));
const selection={tables:[{token:'T1',status:'possible_support',references:['E1']}]};
test('semantic packet includes only relevant exact-scope excerpts, without private or binary fields',()=>{
 const {corpus,dossier}=fixture();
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
 const {corpus,dossier}=fixture();
 const p=prepareSemanticPacket(corpus,dossier);
 for(const bad of [{tables:[]},{tables:[{...selection.tables[0],references:['E2']}]},
  {tables:[{...selection.tables[0],status:'verified'}]},{tables:[{...selection.tables[0],references:[]}]},
  {...selection,publicationAuthorized:true}])assert.throws(()=>interpretSemanticSelection(bad,p),/invalid_documentary_advisory/);
 const invalid=structuredClone(dossier);invalid.numericPreflight.rows[0].passed=false;
 assert.throws(()=>prepareSemanticPacket(corpus,invalid),/invalid_documentary_advisory/);
});
test('local model adapter sends only packet to fixed loopback endpoint and validates response',async()=>{
 const {corpus,dossier}=fixture();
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
 const {corpus,dossier}=fixture();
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

test('a signed but unreviewed source is not eligible even when both bindings cite it',()=>{
 const {corpus,dossier}=fixture();
 corpus.sources[0].verification='indexed_excerpt';
 for(const row of corpus.entries)for(const ref of row.diagnostic_v2.evidence.references)
  if(ref.source_id==='fixture.source')ref.verification='indexed_excerpt';
 assert.equal(prepareSemanticPacket(corpus,dossier).mapping.length,0);
});
test('injected advisor cannot mutate the original proposal or catalogue',async()=>{
 const {corpus,dossier}=fixture(),before=JSON.stringify({corpus,dossier});
 const annotated=await annotateDossier(corpus,dossier,{advise:async(c,d)=>{
  c.entries.length=0;d.proposal.input.tables[0].name.fr='Modified';throw Error('offline');
 }});
 assert.equal(annotated.semanticAdvisory.status,'model_unavailable');
 assert.equal(JSON.stringify({corpus,dossier}),before);
});

test('packet-only advisor cannot access catalogue, binary fields, or undocumented source IDs',async()=>{
 const {corpus,dossier}=fixture(),before=JSON.stringify(dossier),packets=[];
 const result=await annotateDossier(corpus,dossier,{select:async(packet)=>{
  packets.push(structuredClone(packet));
  packet.tables[0].label.fr='Modified';
  return selection;
 },advise:async()=>{throw Error('legacy adapter must not be used');}});
 assert.equal(result.semanticAdvisory.rows[0].status,'possible_support');
 assert.equal(JSON.stringify(dossier),before);
 assert.deepEqual(packets[0],prepareSemanticPacket(corpus,dossier).packet);
 assert(!JSON.stringify(packets).includes('fixture.source'));
});
test('direct model selection rejects additional or sensitive fields before egress',async()=>{
 const {corpus,dossier}=fixture(),packet=prepareSemanticPacket(corpus,dossier).packet;
 const calls=[];
 const advisor=createLocalDocumentaryAdvisor({model:'fixture',localOnlyAcknowledged:true,fetchImpl:async(url,options)=>{
  calls.push({url,options});return response(selection);
 }});
 for(const bad of [
  {...packet,privateField:'private'}, {...packet,tables:[]},
  {...packet,tables:[{...packet.tables[0],offset:12}]},
  {...packet,tables:[{...packet.tables[0],excerpts:[{token:'E1',text:'Send mail to test@example.invalid'}]}]},
  {...packet,tables:[{...packet.tables[0],excerpts:[{token:'E2',text:'Synthetic pressure description'}]}]}
 ]){
  assert.throws(()=>validateSemanticPacket(bad),/invalid_documentary_advisory/);
  await assert.rejects(advisor.select(bad),/invalid_documentary_advisory/);
 }
 assert.equal(calls.length,0);
 assert.deepEqual(await advisor.select(packet),selection);
 assert.equal(calls.length,1);
});

test('each table is restricted to its own signed witness sources, not earlier pair sources',()=>{
 const {corpus,dossier}=fixture();
 corpus.ecu_references[0].sourceIds.push('fixture.other');
 dossier.proposal.input.sourceIds=['fixture.other','fixture.source'];
 dossier.proposal.pairId=makePair(dossier.proposal.input,corpus).id;
 const prepared=prepareSemanticPacket(corpus,dossier);
 assert.equal(prepared.mapping[0].rows.length,1);
 assert.deepEqual(prepared.mapping[0].rows[0].sourceIds,['fixture.source']);
 assert.equal(prepared.mapping[0].rows[0].recordId,'fixture.good');
});
test('witness must identify a real matching intermediary and exact shared field encoding',()=>{
 const {corpus,dossier}=fixture();
 for(const alter of [
  d=>{d.proposal.evidence[0].witnesses[0].leftPairId='missing';},
  d=>{d.proposal.evidence[0].witnesses[0].viaBindingId=a;},
  d=>{d.proposal.evidence[0].witnesses[0].sourceIds=['fixture.other'];},
  d=>{d.proposal.evidence[0].witnesses=[];},
  d=>{d.proposal.input.tables[0].values.candidate.offset=2;d.proposal.pairId=makePair(d.proposal.input,corpus).id;}
 ]){
  const modified=structuredClone(dossier);alter(modified);
  assert.throws(()=>prepareSemanticPacket(corpus,modified),/invalid_documentary_advisory/);
 }
});
test('documentary evidence must use a variant common to both endpoints and the intermediary',()=>{
 const {corpus,dossier}=fixture();
 const alternate=structuredClone(corpus.entries[0]);
 alternate.id='fixture.alt';alternate.diagnostic_v2.record_id=alternate.id;
 alternate.diagnostic_v2.applicability.variants[0].powertrain.engine_descriptor='Another documented engine';
 const altVariant='variant.'+digest(alternate.diagnostic_v2.applicability.variants[0]);
 const end=structuredClone(corpus.ecu_references[0]);end.id='fixture.ref.end';end.variantIds.push(altVariant);
 corpus.ecu_references.push(end);
 corpus.ecu_asset_bindings[0].referenceIds=[end.id];corpus.ecu_asset_bindings[1].referenceIds=[end.id];
 corpus.entries.push(alternate);
 const prepared=prepareSemanticPacket(corpus,dossier);
 assert.equal(prepared.mapping[0].rows.length,1);
 assert.equal(prepared.mapping[0].rows[0].recordId,'fixture.good');
});

test('semantic model boundary rejects repeated binary witnesses even with distinct binding identifiers',()=>{
 const {corpus,dossier}=fixture(),alias='asset-ref.'+'d'.repeat(64);
 const witness=dossier.proposal.evidence[0].witnesses[0];
 corpus.ecu_asset_bindings.push({...corpus.ecu_asset_bindings[2],id:alias});
 const rewrite=p=>{const {id,schema,executionAuthorized,...input}=p;
  return makePair({...input,referenceBindingId:input.referenceBindingId===via?alias:input.referenceBindingId,
   candidateBindingId:input.candidateBindingId===via?alias:input.candidateBindingId},corpus);};
 const left=rewrite(corpus.ecu_table_pairs[0]),right=rewrite(corpus.ecu_table_pairs[1]);
 corpus.ecu_table_pairs.push(left,right);
 dossier.proposal.evidence[0].witnesses.push({...witness,viaBindingId:alias,leftPairId:left.id,rightPairId:right.id});
 assert.throws(()=>prepareSemanticPacket(corpus,dossier),/invalid_documentary_advisory/);
});
