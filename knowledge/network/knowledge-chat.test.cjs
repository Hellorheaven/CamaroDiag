"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {createKnowledgeChat,parseQuestion,MAX_TURNS}=require('./knowledge-chat.cjs');
const {createRankingRouter}=require('./knowledge-model-router.cjs');
const {createOrchestrator}=require('./knowledge-orchestrator.cjs');
const {standardize}=require('./diagnostic-standard.cjs');
const source={id:'fixture.source',url:'https://example.invalid/ref'};
const vehicle={make:'Fixture A',model:'Model X',year:2013,engine:'LFX'};
const corpus={schema:'camarodiag-knowledge-seed-v1',revision:7,sources:[source],entries:['P0300','P0301'].map(code=>({id:'fixture.'+code.toLowerCase(),make:vehicle.make,model:vehicle.model,year:2013,engine:'LFX',topic:'dtc:'+code,text:'Synthetic diagnostic record',source_ids:[source.id],execution_authorized:false}))};
corpus.entries=standardize(corpus);
const orchestrator=createOrchestrator(corpus);
test('question DTCs never establish physical observation, combination or community evidence',async()=>{
 const chat=createKnowledgeChat({orchestrator,vehicle});
 const a=await chat.ask('Que signifie p0300 ?');
 assert.equal(a.intent,'diagnose');assert.deepEqual(a.queryCodes,['P0300']);assert.equal(a.evidence.length,1);
 assert.deepEqual(a.evidence[0].matchedDtcs,[]);assert.equal(a.evidence[0].conditionMet,false);
 assert.equal(a.observationConfirmed,false);assert.deepEqual(a.communityLeads,[]);
 assert.equal(a.executionAuthorized,false);assert.equal(a.publicationAuthorized,false);
 const b=await chat.ask('Sources');assert.equal(b.sources[0].id,source.id);
 const c=await chat.ask('Que vérifier ?');assert(c.checks.includes('confirm_dtc_conditions'));
 const d=await chat.ask('Et P0301 ?');assert.deepEqual(d.queryCodes,['P0301']);assert.equal(d.evidence.length,1);
 chat.reset();assert.equal((await chat.ask('Sources')).sources,undefined);
});
test('fixed vehicle, read-only catalogue intents and bounded session',async()=>{
 const chat=createKnowledgeChat({orchestrator,vehicle,language:'en'});
 assert.equal((await chat.ask('Which firmware files?')).kind,'firmware');
 assert.equal((await chat.ask('Which calibrations?')).kind,'calibration');
 assert.equal((await chat.ask('ECU identity')).requiresIdentity,true);
 assert.equal((await chat.ask('Clear P0300')).intent,'execution_unavailable');
 for(let i=4;i<MAX_TURNS;i++)await chat.ask('hello');
 await assert.rejects(chat.ask('hello'),/chat_limit/);
 chat.close();await assert.rejects(chat.ask('hello'),/chat_closed/);
 assert.throws(()=>createKnowledgeChat({orchestrator,vehicle:{...vehicle,vin:'fixture'}}),/invalid_chat_host/);
 for(const q of ['','x'.repeat(513),'email@example.invalid','https://example.invalid','2G1FA1E3XC0000001'])assert.throws(()=>parseQuestion(q));
});
test('local model failure cannot erase documentary results; reset invalidates an in-flight model turn',async()=>{
 let release,entered;
 const ready=new Promise(r=>{entered=r;});
 const model={draft:async()=>{entered();return new Promise(r=>{release=r;});}};
 const chat=createKnowledgeChat({orchestrator,vehicle,localModel:model});
 const work=chat.ask('P0300');await ready;
 await assert.rejects(chat.ask('P0301'),/chat_busy/);chat.reset();release(null);
 await assert.rejects(work,/chat_invalidated/);
 const offline=createKnowledgeChat({orchestrator,vehicle,localModel:{draft:async()=>{throw Error('offline');}}});
 const result=await offline.ask('P0300');assert.equal(result.evidence.length,1);assert.equal(result.modelFallback,'local_model_unavailable_or_invalid');
});
test('no change in revision can be silently added to a conversation',async()=>{
 let revision=7;const proxy={run(...args){return {...orchestrator.run(...args),corpusRevision:revision};}};
 const chat=createKnowledgeChat({orchestrator:proxy,vehicle});await chat.ask('P0300');revision++;
 await assert.rejects(chat.ask('P0301'),/corpus_changed/);
});

test('optional ranking sends question codes as unconfirmed technical leads only',async()=>{
 let calls=0;
 const provider=createRankingRouter({cloud:{name:'gemini',provider:{external:true,select:async p=>{
  calls++;assert.equal(p.operation,'diagnose');assert.equal(p.candidates[0].conditionMet,false);
  assert.equal(p.candidates[0].status,'scope_unconfirmed');assert.deepEqual(p.candidates[0].dtcs,['P0300']);
  for(const s of ['Fixture','private symptom','Synthetic diagnostic record','fixture.source'])assert(!JSON.stringify(p).includes(s));
  return {selected:p.candidates.map(c=>c.token),checks:['consult_documented_sources']};
 }}}});
 const chat=createKnowledgeChat({orchestrator,vehicle,rankingProvider:provider,allowExternalRanking:true});
 const result=await chat.ask('P0300 private symptom');
 assert.equal(result.routing.status,'cloud_model');assert.equal(result.observationConfirmed,false);
 assert.equal(result.evidence[0].conditionMet,false);assert.deepEqual(result.evidence[0].matchedDtcs,[]);
 assert.equal(result.executionAuthorized,false);assert.equal(result.publicationAuthorized,false);
 for(const q of ['Sources','Que vérifier','Which firmware files?','ECU identity','Clear P0300','Explain file analysis','P0123'])await chat.ask(q);
 assert.equal(calls,1);
});
test('chat ranking preserves local results without cloud permission or when quota is exhausted',async()=>{
 let calls=0;
 const provider=createRankingRouter({maxCloudCalls:1,cloud:{name:'gemini',provider:{external:true,select:async p=>{calls++;return {selected:p.candidates.map(c=>c.token),checks:['consult_documented_sources']};}}}});
 const offline=createKnowledgeChat({orchestrator,vehicle,rankingProvider:provider});
 const a=await offline.ask('P0300');assert.equal(a.routing.status,'documentary_fallback');assert.equal(a.routing.attempts[0].outcome,'not_enabled');assert.equal(calls,0);
 const chat=createKnowledgeChat({orchestrator,vehicle,rankingProvider:provider,allowExternalRanking:true});
 assert.equal((await chat.ask('P0300')).routing.status,'cloud_model');
 chat.reset();const b=await chat.ask('P0300');assert.equal(b.routing.attempts[0].outcome,'budget_exhausted');assert.equal(b.evidence.length,1);assert.equal(calls,1);
});
test('asynchronous cache invalidation between local and cloud ranking prevents cloud egress',async()=>{
 let finish,entered,calls=0,active=true;const ready=new Promise(r=>{entered=r;});
 const provider=createRankingRouter({
  local:{name:'ollama',provider:{external:false,select:async()=>{entered();return new Promise(r=>{finish=r;});}}},
  cloud:{name:'gemini',provider:{external:true,select:async()=>{calls++;return {selected:['E1'],checks:['consult_documented_sources']};}}}});
 const chat=createKnowledgeChat({orchestrator,vehicle,rankingProvider:provider,allowExternalRanking:true,assertActive:async()=>{if(!active)throw Object.assign(Error('context_changed'),{code:'context_changed'});}});
 const work=chat.ask('P0300');await ready;active=false;finish({selected:['E9'],checks:['consult_documented_sources']});
 await assert.rejects(work,/context_changed/);assert.equal(calls,0);
});
test('file-attached sessions reject a ranking provider at construction',()=>{
 const provider=createRankingRouter();
 assert.throws(()=>createKnowledgeChat({orchestrator,vehicle,rankingProvider:provider,fileEvidence:{}}),/invalid_chat_host/);
});

test('bilingual diagnostic summaries reuse current evidence without additional model calls',async()=>{
 for(const [language,question,summary] of [['fr','P0300','Fais un résumé'],['en','P0301','Explain these results']]){
  let calls=0;
  const provider=createRankingRouter({cloud:{name:'gemini',provider:{external:true,select:async p=>{
   calls++;return {selected:p.candidates.map(c=>c.token),checks:['consult_documented_sources']};
  }}}});
  const chat=createKnowledgeChat({orchestrator,vehicle,language,rankingProvider:provider,allowExternalRanking:true});
  assert.equal((await chat.ask(summary)).evidence,undefined);
  const original=await chat.ask(question);
  await chat.ask('Sources');
  const recap=await chat.ask(summary);
  assert.equal(recap.intent,'summary');assert.deepEqual(recap.evidence,original.evidence);
  assert.deepEqual(recap.sources,original.sources);assert.deepEqual(recap.checks,original.checks);
  assert.deepEqual(recap.queryCodes,original.queryCodes);assert.equal(recap.observationConfirmed,false);
  assert.equal(recap.executionAuthorized,false);assert.equal(recap.publicationAuthorized,false);
  assert.equal(recap.routing,undefined);assert.equal(calls,1);
  recap.evidence.length=0;
  assert.equal((await chat.ask(summary)).evidence.length,1);
  await chat.ask('Which firmware files?');
  assert.equal((await chat.ask(summary)).evidence,undefined);
  chat.reset();assert.equal((await chat.ask(summary)).evidence,undefined);
 }
});

test('unavailable identity or missing attachment invalidates previous diagnostic summary',async()=>{
 const chat=createKnowledgeChat({orchestrator,vehicle});
 for(const question of ['ECU identity','Explain file analysis']){
  await chat.ask('P0300');
  await chat.ask(question);
  assert.equal((await chat.ask('Summary')).evidence,undefined);
  assert.equal((await chat.ask('Sources')).sources,undefined);
 }
});

test('model recommendations augment rather than replace documentary checks',async()=>{
 const provider=createRankingRouter({local:{name:'ollama',provider:{external:false,select:async p=>({
  selected:p.candidates.map(c=>c.token),checks:['read_freeze_frame']
 })}}});
 const chat=createKnowledgeChat({orchestrator,vehicle,rankingProvider:provider});
 const answer=await chat.ask('P0300');
 assert.deepEqual(answer.modelSuggestedChecks,['read_freeze_frame']);
 assert(answer.checks.includes('verify_vehicle_scope'));
 assert(answer.checks.includes('confirm_dtc_conditions'));
 assert(answer.checks.includes('consult_documented_sources'));
 assert(answer.checks.includes('read_freeze_frame'));
 const summary=await chat.ask('Summary');
 assert.deepEqual(summary.modelSuggestedChecks,answer.modelSuggestedChecks);
 assert.deepEqual(summary.checks,answer.checks);
 const {renderAnswer}=require('./knowledge-chat-console.cjs');
 assert.match(renderAnswer(summary,'fr'),/Contrôles suggérés par le modèle/);
 assert.match(renderAnswer(summary,'en'),/Model-suggested checks/);
});

test('per-code coverage is contextual, bilingual, isolated and consumes no extra model calls',async()=>{
 let calls=0;
 const provider=createRankingRouter({local:{name:'ollama',provider:{external:false,select:async packet=>{
  calls++;assert.equal(Object.hasOwn(packet,'coverage'),false);
  return {selected:packet.candidates.map(c=>c.token),checks:['consult_documented_sources']};
 }}}});
 const chat=createKnowledgeChat({orchestrator,vehicle,rankingProvider:provider});
 assert.equal((await chat.ask('Couverture documentaire')).coverage,undefined);
 const original=await chat.ask('P0300 P0123');
 assert.equal(original.coverage.questionOnly,true);assert.equal(original.coverage.vehicleVerified,false);
 const rows=Object.fromEntries(original.coverage.codes.map(c=>[c.code,c]));
 assert.equal(rows.P0300.status,'documented_scope');
 assert.equal(rows.P0300.documentaryMatches,1);assert.equal(rows.P0300.metadataIncomplete,true);
 assert.equal(rows.P0123.status,'no_matching_reference');assert.equal(rows.P0123.documentaryMatches,0);
 assert.equal(original.evidence[0].conditionMet,false);
 for(const question of ['Connaissances manquantes','What information is missing','Summary']){
  const followup=await chat.ask(question);
  assert.deepEqual(followup.coverage,original.coverage);
  followup.coverage.codes.length=0;
 }
 assert.equal(calls,1);
 const {renderAnswer}=require('./knowledge-chat-console.cjs');
 assert.match(renderAnswer(await chat.ask('Coverage'),'en'),/P0123.*No matching reference/);
 assert.match(renderAnswer(await chat.ask('Couverture'),'fr'),/P0123.*Aucune référence correspondante/);
 await chat.ask('ECU identity');
 assert.equal((await chat.ask('Coverage')).coverage,undefined);
 chat.reset();assert.equal((await chat.ask('Coverage')).coverage,undefined);
 assert.equal(parseQuestion('Couverture P0300').intent,'diagnose');
});

test('FlexFuel chat routes exact bilingual PID topics without physical claims or cloud ranking',async()=>{
 const raw={schema:'camarodiag-knowledge-seed-v1',revision:7,sources:[source],entries:[
  ['fuel','flexfuel',vehicle.model],['ethanol','pid:01:52',vehicle.model],
  ['coolant','pid:01:05',vehicle.model],['other','flexfuel','Other model'],
  ['unrelated','general',vehicle.model],['wrongengine','flexfuel',vehicle.model,'LS3']
 ].map(([id,topic,model,engine='LFX'])=>({id:'fixture.'+id,make:vehicle.make,model,year:2013,engine,topic,text:'Synthetic diagnostic record',source_ids:[source.id],execution_authorized:false}))};
 raw.entries=standardize(raw);
 const fuelOrchestrator=createOrchestrator(raw);
 let calls=0;
 const provider={selectWithReport:async()=>{calls++;throw Error('unexpected ranking');}};
 const chat=createKnowledgeChat({orchestrator:fuelOrchestrator,vehicle,rankingProvider:provider,allowExternalRanking:true});
 const result=await chat.ask('E85 et liquide de refroidissement ?');
 assert.deepEqual(result.evidence.map(x=>x.recordId).sort(),['fixture.coolant','fixture.ethanol','fixture.fuel']);
 assert.equal(result.coverage.totalDocumentaryMatches,3);
 assert(result.evidence.every(x=>!x.conditionMet&&x.status==='scope_unconfirmed'));
 assert.equal(result.observationConfirmed,false);
 assert.equal(calls,0);
 assert.deepEqual(parseQuestion('E85 P0300').codes,['P0300']);
 assert.equal(parseQuestion('E85 P0300').fuelTopics,undefined);
 for(const q of ['PID 01 0C','PID 010C','PID 0x0C','PID 0C'])
  assert.deepEqual(parseQuestion(q).fuelTopics,['pid:01:0c']);
 assert.equal(parseQuestion('PID 01520').fuelTopics,undefined);
 assert.throws(()=>fuelOrchestrator.run('diagnose',{vehicle,dtcs:[],symptoms:'',fuelTopics:['arbitrary']}),/invalid_tool_request/);
 assert.throws(()=>fuelOrchestrator.run('diagnose',{vehicle,dtcs:['P0300'],symptoms:'',fuelTopics:['flexfuel']}),/invalid_tool_request/);
});

test('FlexFuel documentary coverage is local, independent of previous diagnosis and provider',async()=>{
 const provider={selectWithReport:async()=>{throw Error('must not call ranking');}};
 const chat=createKnowledgeChat({orchestrator,vehicle,rankingProvider:provider,localModel:{draft:async()=>{throw Error('must not call model');}}});
 for(const question of ['Couverture FlexFuel','Tables documentées E39A','E85 documentary coverage']){
  assert.equal(parseQuestion(question).intent,'flexfuel_coverage');
  const r=await chat.ask(question);
  assert.equal(r.intent,'flexfuel_coverage');
  assert.deepEqual(r.flexFuelCoverage.rows,[]);
  assert.equal(r.publicationAuthorized,false);
 }
});

test('collective calibration report is explained without transmitting or retaining raw file data',async()=>{
 const {compareCohort}=require('./calibration-cohort.cjs');
 const {cohortEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
 const report=compareCohort(Buffer.alloc(3),[Buffer.from([1,2,0]),Buffer.from([1,3,4])]);
 const evidence=cohortEvidence(report);
 const chat=createKnowledgeChat({orchestrator,vehicle,language:'en',fileEvidence:evidence,
  localModel:{draft:async()=>{throw Error('must not call model');}}});
 const result=await chat.ask('Explain file analysis');
 assert.match(result.message,/Changed everywhere, same value: 1/);
 assert.match(result.message,/Changed everywhere, divergent values: 1/);
 assert.deepEqual(result.sources,[]);assert.equal(result.executionAuthorized,false);
 assert.throws(()=>explainAssetEvidence({...evidence,raw:'private'},'en'),/invalid_asset_report/);
 assert.throws(()=>cohortEvidence({...report,publicationAuthorized:true}),/invalid_calibration_cohort/);
});
