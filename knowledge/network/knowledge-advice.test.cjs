"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {advise}=require('./knowledge-advice.cjs');
const {createOpenAIProvider,createGeminiProvider,configuredProvider}=require('./knowledge-model-provider.cjs');
const {createOrchestrator}=require('./knowledge-orchestrator.cjs');
const {standardize}=require('./diagnostic-standard.cjs');
const corpus={schema:'camarodiag-knowledge-seed-v1',revision:9,sources:[{id:'fixture.source',url:'https://example.invalid/fixture'}],entries:[{id:'fixture.one',make:'Fixture A',model:'X',year:2013,engine:'LFX',topic:'dtc:P0300',text:'Sensitive proprietary source text',source_ids:['fixture.source'],execution_authorized:false},{id:'fixture.two',make:'Fixture B',model:'Y',year:2014,engine:'Other',topic:'dtc:P0300',text:'Another source text',source_ids:['fixture.source'],execution_authorized:false}]};corpus.entries=standardize(corpus);
const o=createOrchestrator(corpus),args={vehicle:{make:'Fixture A',model:'X',year:2013,engine:'LFX'},dtcs:['P0300'],symptoms:'private observation'};
const base={orchestrator:o,tool:'diagnose',args};
test('offline advice keeps source evidence, no remote model or publication authority',async()=>{const r=await advise(base);assert.equal(r.mode,'local');assert.equal(r.selectedEvidence.length,2);assert.equal(r.selectedEvidence[0].status,'documented_scope');assert.equal(r.executionAuthorized,false);assert.equal(r.publicationAuthorized,false);});
test('external provider opt-in and minimized packet; no user or source text',async()=>{let calls=0;const provider={external:true,async select(p){calls++;assert(!JSON.stringify(p).includes('Fixture'));assert(!JSON.stringify(p).includes('private observation'));assert(!JSON.stringify(p).includes('proprietary'));assert(!JSON.stringify(p).includes('fixture.source'));return {selected:['E2','E1'],checks:['read_freeze_frame']};}};assert.equal((await advise({...base,provider})).reason,'external_not_enabled');assert.equal(calls,0);const r=await advise({...base,provider,allowExternal:true});assert.equal(calls,1);assert.equal(r.mode,'model_assisted');assert.equal(r.selectedEvidence[0].status,'documented_scope');assert.deepEqual(r.suggestedChecks,['read_freeze_frame']);});
test('invalid model selections fail closed without losing evidence',async()=>{for(const output of [{selected:['E99','E1'],checks:['read_freeze_frame']},{selected:['E1'],checks:['read_freeze_frame']},{selected:['E1','E2'],checks:['flash']},{selected:['E1','E2'],checks:['read_freeze_frame'],assessment:{trustedEvaluator:true}}]){const r=await advise({...base,provider:{external:false,select:async()=>output}});assert.equal(r.mode,'local');assert.equal(r.reason,'provider_unavailable_or_invalid');assert.equal(r.selectedEvidence.length,2);}});
test('provider outage and no evidence do not invent facts',async()=>{let calls=0;const provider={external:false,select:async()=>{calls++;throw Error('secret');}};const r=await advise({...base,provider});assert.equal(r.mode,'local');assert(!JSON.stringify(r).includes('secret'));const none=await advise({...base,args:{...args,dtcs:['P0123']},provider});assert.equal(calls,1);assert.deepEqual(none.suggestedChecks,['no_sufficient_evidence']);});
test('local binary comparison never passes model boundary',async()=>{const r=await advise({orchestrator:o,tool:'compare_local',args:{},localBuffers:{reference:Buffer.from([1]),observed:Buffer.from([2])},provider:{external:false,select:async()=>{assert.fail('provider called');}}});assert.equal(r.mode,'local');assert.equal(r.localEvidence.data.changedBytes,1);});
test('Responses adapter pins URL, disables storage, structured output and no tool access',async()=>{let called=0;const provider=createOpenAIProvider({apiKey:'fixture-credential-not-real',model:'fixture-model',fetchImpl:async(url,opts)=>{called++;assert.equal(url,'https://api.openai.com/v1/responses');assert.equal(opts.redirect,'error');const b=JSON.parse(opts.body);assert.equal(b.store,false);assert.equal(b.text.format.strict,true);assert.equal(b.max_output_tokens,1024);assert(!b.tools);assert(!b.input.includes('private observation'));return new Response(JSON.stringify({status:'completed',output:[{type:'message',role:'assistant',content:[{type:'output_text',text:JSON.stringify({selected:['E1','E2'],checks:['consult_documented_sources']})}]}]}));}});const r=await advise({...base,provider,allowExternal:true});assert.equal(called,1);assert.equal(r.mode,'model_assisted');});
test('Responses refusal, oversize or incomplete response cannot authorize action',async()=>{for(const body of [{status:'incomplete',output:[]},{status:'completed',output:[{type:'message',role:'assistant',content:[{type:'refusal',refusal:'no'}]}]}]){const provider=createOpenAIProvider({apiKey:'fixture-credential-not-real',model:'fixture-model',fetchImpl:async()=>new Response(JSON.stringify(body))});const r=await advise({...base,provider,allowExternal:true});assert.equal(r.mode,'local');assert.equal(r.executionAuthorized,false);}const provider=createOpenAIProvider({apiKey:'fixture-credential-not-real',model:'fixture-model',fetchImpl:async()=>new Response('x'.repeat(65537))});assert.equal((await advise({...base,provider,allowExternal:true})).mode,'local');});

test('provider egress independently rejects extra free text and comparison data',async()=>{const provider=createOpenAIProvider({apiKey:'fixture-credential-not-real',model:'fixture-model',fetchImpl:async()=>assert.fail('egress must not occur')});const p={schema:'camarodiag-minimized-advice-v1',operation:'diagnose',candidates:[{token:'E1',status:'documented_scope',dtcs:['P0300'],conditionMet:true,sourceCount:1}],allowedChecks:['verify_vehicle_scope','confirm_dtc_conditions','read_freeze_frame','review_supported_live_data','consult_documented_sources','no_sufficient_evidence']};for(const bad of [{...p,private:'anything'},{...p,candidates:[{...p.candidates[0],text:'raw evidence'}]},{...p,operation:'compare_local'}])await assert.rejects(provider.select(bad),/model_provider_unavailable/);});

const geminiKey='fixture-credential-not-real',geminiModel='gemini-fixture';
const selected={selected:['E2','E1'],checks:['read_freeze_frame']};
const geminiResponse=(result=selected)=>({candidates:[{finishReason:'STOP',content:{role:'model',parts:[{text:JSON.stringify(result)}]}}]});
test('Gemini explicit opt-in, fixed endpoint and minimized data only',async()=>{
 let calls=0;
 const provider=createGeminiProvider({apiKey:geminiKey,model:geminiModel,fetchImpl:async(url,opts)=>{
  calls++;assert.equal(url,'https://generativelanguage.googleapis.com/v1beta/models/gemini-fixture:generateContent');
  assert.equal(opts.headers['x-goog-api-key'],geminiKey);assert.equal(opts.redirect,'error');assert(opts.signal instanceof AbortSignal);
  const b=JSON.parse(opts.body);assert(!b.tools);assert(!b.cachedContent);assert.equal(b.generationConfig.maxOutputTokens,1024);
  assert.equal(b.generationConfig.responseMimeType,'application/json');assert.equal(b.generationConfig.responseJsonSchema.additionalProperties,false);
  const input=b.contents[0].parts[0].text;for(const secret of ['Fixture','private observation','proprietary','fixture.source'])assert(!input.includes(secret));
  assert.equal(JSON.parse(input).schema,'camarodiag-minimized-advice-v1');
  return new Response(JSON.stringify(geminiResponse()));
 }});
 assert.equal((await advise({...base,provider})).reason,'external_not_enabled');assert.equal(calls,0);
 const r=await advise({...base,provider,allowExternal:true});assert.equal(calls,1);assert.equal(r.mode,'model_assisted');
 assert.equal(r.selectedEvidence[0].status,'documented_scope');assert.equal(r.executionAuthorized,false);assert.equal(r.publicationAuthorized,false);
});
test('Gemini refuses blocked, truncated, tool-bearing, invented or excessive outputs',async()=>{
 const bodies=[
  {promptFeedback:{blockReason:'SAFETY'}},
  {candidates:[{finishReason:'MAX_TOKENS'}]},
  {candidates:[{finishReason:'STOP',content:{role:'model',parts:[{functionCall:{name:'execute'}},{text:JSON.stringify(selected)}]}}}]},
  geminiResponse({selected:['E1','E9'],checks:['read_freeze_frame']}),
  geminiResponse({selected:['E1','E2'],checks:['flash']}),
  geminiResponse({...selected,executionAuthorized:true}),
  geminiResponse({selected:['E1','E1'],checks:['read_freeze_frame']})
 ];
 for(const b of bodies){
  const provider=createGeminiProvider({apiKey:geminiKey,model:geminiModel,fetchImpl:async()=>new Response(JSON.stringify(b))});
  const r=await advise({...base,provider,allowExternal:true});assert.equal(r.mode,'local');assert.equal(r.selectedEvidence.length,2);assert.equal(r.executionAuthorized,false);
 }
 for(const make of [()=>new Response('x'.repeat(65537)),()=>new Response('',{status:429}),()=>{throw Error('private credential');}]){
  const provider=createGeminiProvider({apiKey:geminiKey,model:geminiModel,fetchImpl:async()=>make()});
  const r=await advise({...base,provider,allowExternal:true});assert.equal(r.mode,'local');assert(!JSON.stringify(r).includes('private credential'));
 }
});
test('Gemini direct egress rejects arbitrary text and URL-like model identifiers',async()=>{
 const noFetch=async()=>assert.fail('unexpected egress');
 const provider=createGeminiProvider({apiKey:geminiKey,model:geminiModel,fetchImpl:noFetch});
 const p={schema:'camarodiag-minimized-advice-v1',operation:'diagnose',candidates:[{token:'E1',status:'documented_scope',dtcs:['P0300'],conditionMet:true,sourceCount:1}],allowedChecks:['verify_vehicle_scope','confirm_dtc_conditions','read_freeze_frame','review_supported_live_data','consult_documented_sources','no_sufficient_evidence']};
 for(const bad of [{...p,question:'private'},{...p,candidates:[{...p.candidates[0],text:'raw evidence'}]},{...p,operation:'compare_local'}])await assert.rejects(provider.select(bad),/model_provider_unavailable/);
 for(const model of ['gemini-../escape','https://example.invalid','gemini-x?key=other'])assert.throws(()=>createGeminiProvider({apiKey:geminiKey,model,fetchImpl:noFetch}));
 assert.equal(configuredProvider({},noFetch),undefined);
 assert.equal(configuredProvider({CAMARODIAG_AI_PROVIDER:'local',GEMINI_API_KEY:geminiKey},noFetch),undefined);
 assert.throws(()=>configuredProvider({CAMARODIAG_AI_PROVIDER:'automatic'},noFetch));
 assert.throws(()=>configuredProvider({CAMARODIAG_AI_PROVIDER:'gemini',CAMARODIAG_AI_MODEL:geminiModel,OPENAI_API_KEY:geminiKey},noFetch));
 assert.equal(configuredProvider({CAMARODIAG_AI_PROVIDER:'gemini',CAMARODIAG_AI_MODEL:geminiModel,GEMINI_API_KEY:geminiKey},noFetch).external,true);
});

test('model packet limit does not discard additional documentary results',async()=>{
 const expanded={...corpus,entries:Array.from({length:20},(_,i)=>{
  const {diagnostic_v2,...row}=corpus.entries[0];return {...row,id:'fixture.extra-'+String(i).padStart(2,'0')};
 })};
 expanded.entries=standardize(expanded);
 const input={orchestrator:createOrchestrator(expanded),tool:'diagnose',args:{...args,limit:20}};
 const baseline=await advise(input);assert.equal(baseline.selectedEvidence.length,20);
 const assisted=await advise({...input,provider:{external:false,select:async packet=>{
  assert.equal(packet.candidates.length,12);
  return {selected:packet.candidates.map(c=>c.token).reverse(),checks:['consult_documented_sources']};
 }}});
 assert.equal(assisted.mode,'model_assisted');assert.equal(assisted.selectedEvidence.length,20);
 assert.deepEqual(new Set(assisted.selectedEvidence.map(h=>h.recordId)),new Set(baseline.selectedEvidence.map(h=>h.recordId)));
 assert.deepEqual(assisted.selectedEvidence.slice(12),baseline.selectedEvidence.slice(12));
});
