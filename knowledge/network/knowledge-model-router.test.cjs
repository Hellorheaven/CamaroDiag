"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {createRankingRouter}=require('./knowledge-model-router.cjs');
const {configuredProvider,createOllamaProvider}=require('./knowledge-model-provider.cjs');
const packet={schema:'camarodiag-minimized-advice-v1',operation:'diagnose',candidates:[
 {token:'E1',status:'documented_scope',dtcs:['P0300'],conditionMet:true,sourceCount:2},
 {token:'E2',status:'analogy',dtcs:['P0300'],conditionMet:true,sourceCount:1}],
 allowedChecks:['verify_vehicle_scope','confirm_dtc_conditions','read_freeze_frame','review_supported_live_data','consult_documented_sources','no_sufficient_evidence']};
const ok={selected:['E2','E1'],checks:['read_freeze_frame','consult_documented_sources']};
function entry(name,fn){return {name,provider:{external:name!=='ollama',select:fn}};}
test('auto prefers valid local model and never calls cloud unnecessarily',async()=>{
 const router=createRankingRouter({local:entry('ollama',async()=>ok),cloud:entry('gemini',async()=>assert.fail('unnecessary cloud'))});
 const r=await router.selectWithReport(packet,{allowExternal:true});
 assert.equal(r.routing.status,'local_model');assert.equal(r.routing.cloudCallsUsed,0);
 assert.deepEqual(r.selection.selected,['E1','E2']);assert.deepEqual(r.routing.attempts,[{provider:'ollama',outcome:'accepted'}]);
});
test('auto permits one configured cloud only with explicit permission and quota',async()=>{
 let calls=0;
 const router=createRankingRouter({local:entry('ollama',async()=>{throw Error('private failure');}),cloud:entry('gemini',async()=>{calls++;return ok;}),maxCloudCalls:1});
 let r=await router.selectWithReport(packet);assert.equal(r.selection,null);assert.equal(calls,0);assert.equal(r.routing.attempts[1].outcome,'not_enabled');
 r=await router.selectWithReport(packet,{allowExternal:true});assert.equal(r.routing.status,'cloud_model');assert.equal(calls,1);
 r=await router.selectWithReport(packet,{allowExternal:true});assert.equal(r.routing.attempts[1].outcome,'budget_exhausted');assert.equal(r.selection,null);assert.equal(calls,1);
 assert(!JSON.stringify(r).includes('private failure'));
});
test('a failed cloud attempt consumes quota and does not retry or select another cloud',async()=>{
 let calls=0;
 const router=createRankingRouter({cloud:entry('openai',async()=>{calls++;throw Error('429');}),maxCloudCalls:1});
 assert.equal((await router.selectWithReport(packet,{allowExternal:true})).routing.status,'documentary_fallback');
 assert.equal((await router.selectWithReport(packet,{allowExternal:true})).routing.attempts[0].outcome,'budget_exhausted');assert.equal(calls,1);
});
test('crosscheck agrees only after evidence-strength normalization and matching checks',async()=>{
 const local=entry('ollama',async()=>ok);
 const agreement=createRankingRouter({mode:'crosscheck',local,cloud:entry('gemini',async()=>({selected:['E1','E2'],checks:ok.checks.slice().reverse()}))});
 assert.equal((await agreement.selectWithReport(packet,{allowExternal:true})).routing.status,'crosscheck_agreement');
 const disagreement=createRankingRouter({mode:'crosscheck',local,cloud:entry('gemini',async()=>({selected:['E1','E2'],checks:['verify_vehicle_scope']}))});
 const r=await disagreement.selectWithReport(packet,{allowExternal:true});assert.equal(r.selection,null);assert.equal(r.routing.status,'crosscheck_disagreement');
 assert.equal((await agreement.selectWithReport(packet)).routing.status,'crosscheck_incomplete');
});
test('malformed output, ineligible operation and missing evidence never become recommendations',async()=>{
 let calls=0;
 const router=createRankingRouter({local:entry('ollama',async p=>{calls++;p.candidates.length=0;return {selected:['E9'],checks:['flash']};})});
 const r=await router.selectWithReport(packet);assert.equal(r.selection,null);assert.equal(packet.candidates.length,2);
 for(const p of [{...packet,candidates:[]},{...packet,operation:'compare_local'}])assert.equal((await router.selectWithReport(p)).routing.status,'no_eligible_evidence');
 assert.equal(calls,1);
});
test('parallel calls cannot race cloud budget, and generic select never enables cloud',async()=>{
 let finish,entered;const ready=new Promise(r=>{entered=r;});
 const router=createRankingRouter({cloud:entry('gemini',async()=>{entered();return new Promise(r=>{finish=r;});}),maxCloudCalls:1});
 await assert.rejects(router.select(packet),/invalid_model_routing/);
 const work=router.selectWithReport(packet,{allowExternal:true});await ready;
 await assert.rejects(router.selectWithReport(packet,{allowExternal:true}),/invalid_model_routing/);
 finish(ok);assert.equal((await work).routing.cloudCallsUsed,1);
});
test('Ollama pins loopback and sends only bounded ranking data',async()=>{
 let calls=0;
 const p=createOllamaProvider({model:'gemma3:4b',localOnlyAcknowledged:true,fetchImpl:async(url,opts)=>{
  calls++;assert.equal(url,'http://127.0.0.1:11434/api/chat');assert.equal(opts.redirect,'error');
  const body=JSON.parse(opts.body);assert.equal(body.stream,false);assert.equal(body.keep_alive,0);assert(!body.tools);
  assert.deepEqual(JSON.parse(body.messages[1].content),packet);
  return new Response(JSON.stringify({done:true,done_reason:'stop',message:{role:'assistant',content:JSON.stringify(ok)}}));
 }});
 assert.deepEqual(await p.select(packet),ok);assert.equal(calls,1);
 await assert.rejects(p.select({...packet,private:'anything'}));assert.equal(calls,1);
 assert.throws(()=>createOllamaProvider({model:'gemma3:4b'}));assert.throws(()=>createOllamaProvider({model:'example-cloud',localOnlyAcknowledged:true}));
});
test('configuration is explicit, bounded and never discovers cloud credentials automatically',async()=>{
 const noFetch=async()=>assert.fail('unexpected egress');
 const env={CAMARODIAG_AI_PROVIDER:'auto',CAMARODIAG_LOCAL_MODEL:'gemma3:4b',CAMARODIAG_LOCAL_ONLY_ACK:'1',GEMINI_API_KEY:'fixture-not-real-key'};
 assert.equal(configuredProvider(env,noFetch).external,false);
 assert.throws(()=>configuredProvider({...env,CAMARODIAG_AI_CLOUD_PROVIDER:'gemini'},noFetch));
 const both={...env,CAMARODIAG_AI_CLOUD_PROVIDER:'gemini',CAMARODIAG_AI_ALLOW_CLOUD:'1',CAMARODIAG_AI_MODEL:'gemini-fixture'};
 assert.equal(configuredProvider(both,noFetch).external,true);
 assert.throws(()=>configuredProvider({...both,CAMARODIAG_AI_MAX_CLOUD_CALLS:'17'},noFetch));
 assert.throws(()=>configuredProvider({...env,CAMARODIAG_AI_PROVIDER:'crosscheck'},noFetch));
 assert.throws(()=>configuredProvider({...both,CAMARODIAG_AI_PROVIDER:'crosscheck',CAMARODIAG_AI_MAX_CLOUD_CALLS:'0'},noFetch));
});

test('direct model adapters enforce identical ranking output contracts',async()=>{
 const {createOpenAIProvider,createGeminiProvider}=require('./knowledge-model-provider.cjs');
 const make=(name,value)=>{
  const raw=JSON.stringify(value);
  const fetchImpl=async()=>new Response(JSON.stringify(name==='openai'?
   {status:'completed',output:[{type:'message',role:'assistant',content:[{type:'output_text',text:raw}]}]}:
   name==='gemini'?{candidates:[{finishReason:'STOP',content:{role:'model',parts:[{text:raw}]}}]}:
   {done:true,done_reason:'stop',message:{role:'assistant',content:raw}}));
  if(name==='openai')return createOpenAIProvider({apiKey:'fixture-not-real-key',model:'fixture',fetchImpl});
  if(name==='gemini')return createGeminiProvider({apiKey:'fixture-not-real-key',model:'gemini-fixture',fetchImpl});
  return createOllamaProvider({model:'gemma3:4b',localOnlyAcknowledged:true,fetchImpl});
 };
 for(const name of ['openai','gemini','ollama']){
  assert.deepEqual(await make(name,ok).select(packet),ok);
  for(const invalid of [
   null,{...ok,extra:true},{...ok,selected:['E1','E1']},
   {...ok,selected:['E1','E9']},{...ok,selected:['E1']},
   {...ok,checks:[]},{...ok,checks:['flash']},
   {...ok,checks:['read_freeze_frame','read_freeze_frame']}
  ])await assert.rejects(make(name,invalid).select(packet),/model_provider_unavailable/,name);
 }
});
