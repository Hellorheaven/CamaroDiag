"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {createDiagnosticDialogue,MAX_TURNS}=require('./knowledge-dialogue.cjs');
const {createRankingRouter}=require('./knowledge-model-router.cjs');
const {createOrchestrator}=require('./knowledge-orchestrator.cjs');
const corpus={schema:'camarodiag-knowledge-seed-v1',revision:7,sources:[{id:'fixture.source',url:'https://example.invalid/ref'}],entries:['P0300','P0301'].map(code=>({id:'fixture.'+code.toLowerCase(),make:'Fixture A',model:'X',year:2013,engine:'LFX',topic:'dtc:'+code,text:'Synthetic record',source_ids:['fixture.source'],execution_authorized:false}))};
const orchestrator=createOrchestrator(corpus),vehicle={make:'Fixture A',model:'X',year:2013,engine:'LFX'};
const start={action:'start',vehicle,dtcs:['P0300'],symptoms:''};
test('dialogue retains scope and replaces rather than combines observations',async()=>{
 const d=createDiagnosticDialogue({orchestrator});
 const a=await d.turn(start);assert.equal(a.turn,1);assert.equal(a.mode,'local');assert.equal(a.evidence.length,1);assert.deepEqual(a.evidence[0].matchedDtcs,['P0300']);
 const b=await d.turn({action:'refine',dtcs:['P0301']});assert.equal(b.turn,2);assert.equal(b.evidence.length,1);assert.deepEqual(b.evidence[0].matchedDtcs,['P0301']);
 assert.equal(b.executionAuthorized,false);assert.equal(b.publicationAuthorized,false);
 await assert.rejects(d.turn({action:'refine',vehicle:{make:'Other'},dtcs:['P0300']}),/invalid_dialogue_turn/);
 await assert.rejects(d.turn({action:'refine',dtcs:null}),/invalid_dialogue_turn/);
 assert.equal((await d.turn({action:'refine',symptoms:'check'})).turn,3);
 d.reset();await assert.rejects(d.turn({action:'refine',symptoms:'check'}),/no_active_context/);
});
test('session scope and turn limit cannot be bypassed by tool or vehicle injection',async()=>{
 const d=createDiagnosticDialogue({orchestrator});
 await assert.rejects(d.turn({action:'flash'}),/invalid_dialogue_turn/);
 await assert.rejects(d.turn({...start,vehicle:{...vehicle,vin:'fixture'}}),/invalid_tool_request/);
 await d.turn(start);for(let i=1;i<MAX_TURNS;i++)await d.turn({action:'refine',dtcs:['P0300']});
 await assert.rejects(d.turn({action:'refine',dtcs:['P0300']}),/dialogue_limit/);
 assert.equal((await d.turn(start)).turn,1);d.close();await assert.rejects(d.turn(start),/dialogue_closed/);
});
test('provider never receives history or raw observations and invalidated turn cannot publish',async()=>{
 let resolve,entered;const ready=new Promise(r=>{entered=r;});
 const provider={external:true,select:async packet=>{assert(!JSON.stringify(packet).includes('Fixture'));assert(!JSON.stringify(packet).includes('private symptom'));entered();return new Promise(r=>{resolve=r;});}};
 const d=createDiagnosticDialogue({orchestrator,provider,allowExternal:true});
 const work=d.turn({...start,symptoms:'private symptom'});await ready;
 await assert.rejects(d.turn(start),/dialogue_busy/);
 d.reset();resolve({selected:['E1'],checks:['consult_documented_sources']});
 await assert.rejects(work,/dialogue_invalidated/);
 await assert.rejects(d.turn({action:'refine',dtcs:['P0301']}),/no_active_context/);
});
test('host entitlement loss and changing corpus reject subsequent turns',async()=>{
 let allowed=true,revision=7;
 const proxy={run(...args){return {...orchestrator.run(...args),corpusRevision:revision};}};
 const d=createDiagnosticDialogue({orchestrator:proxy,assertActive:()=>{if(!allowed)throw Error('not_authorized');}});
 await d.turn(start);revision=8;await assert.rejects(d.turn({action:'refine',dtcs:['P0301']}),/corpus_changed/);
 allowed=false;await assert.rejects(d.turn(start),/not_authorized/);
});

test('routed dialogue reports actual model selection and applies cloud quota across turns',async()=>{
 let localCalls=0,cloudCalls=0;
 const provider=createRankingRouter({maxCloudCalls:1,
  local:{name:'ollama',provider:{external:false,select:async()=>{localCalls++;throw Error('offline');}}},
  cloud:{name:'gemini',provider:{external:true,select:async packet=>{cloudCalls++;return {selected:packet.candidates.map(c=>c.token),checks:['consult_documented_sources']};}}}});
 const d=createDiagnosticDialogue({orchestrator,provider,allowExternal:true});
 const first=await d.turn(start);assert.equal(first.mode,'model_assisted');assert.equal(first.routing.status,'cloud_model');assert.equal(first.routing.cloudCallsUsed,1);
 const second=await d.turn({action:'refine',dtcs:['P0301']});assert.equal(second.mode,'local');assert.equal(second.routing.status,'documentary_fallback');assert.equal(second.routing.attempts[1].outcome,'budget_exhausted');
 d.reset();assert.equal((await d.turn(start)).routing.cloudCallsUsed,1);assert.equal(cloudCalls,1);assert.equal(localCalls,3);d.close();
});
test('reset between local and cloud calls prevents further egress',async()=>{
 let finish,entered,cloudCalls=0;const ready=new Promise(r=>{entered=r;});
 const provider=createRankingRouter({
  local:{name:'ollama',provider:{external:false,select:async()=>{entered();return new Promise(r=>{finish=r;});}}},
  cloud:{name:'gemini',provider:{external:true,select:async()=>{cloudCalls++;return {selected:['E1'],checks:['consult_documented_sources']};}}}});
 const d=createDiagnosticDialogue({orchestrator,provider,allowExternal:true});
 const work=d.turn(start);await ready;d.reset();finish({selected:['E9'],checks:['consult_documented_sources']});
 await assert.rejects(work,/dialogue_invalidated/);assert.equal(cloudCalls,0);
});
test('model disagreement is documentary fallback rather than authorization',async()=>{
 const provider=createRankingRouter({mode:'crosscheck',
  local:{name:'ollama',provider:{external:false,select:async()=>({selected:['E1'],checks:['read_freeze_frame']})}},
  cloud:{name:'openai',provider:{external:true,select:async()=>({selected:['E1'],checks:['consult_documented_sources']})}}});
 const d=createDiagnosticDialogue({orchestrator,provider,allowExternal:true});
 const r=await d.turn(start);assert.equal(r.mode,'local');assert.equal(r.routing.status,'crosscheck_disagreement');assert.equal(r.evidence.length,1);assert.equal(r.executionAuthorized,false);assert.equal(r.publicationAuthorized,false);
});

test('structured dialogue retains mandatory documentary checks and per-code gaps',async()=>{
 const provider={external:false,select:async packet=>({selected:packet.candidates.map(c=>c.token),checks:['read_freeze_frame']})};
 const d=createDiagnosticDialogue({orchestrator,provider});
 const a=await d.turn({...start,dtcs:['P0300','P0123']});
 assert.equal(a.mode,'model_assisted');
 assert(a.suggestedChecks.includes('verify_vehicle_scope'));
 assert(a.suggestedChecks.includes('confirm_dtc_conditions'));
 assert(a.suggestedChecks.includes('consult_documented_sources'));
 assert.deepEqual(a.modelSuggestedChecks,['read_freeze_frame']);
 assert.equal(a.coverage.codes.find(c=>c.code==='P0123').status,'no_matching_reference');
 const next=await d.turn({action:'refine',dtcs:['P0301']});
 assert.deepEqual(next.coverage.codes.map(c=>c.code),['P0301']);
});
test('async initial authorization cannot race a second turn or survive reset',async()=>{
 let release,entered,checks=0;
 const ready=new Promise(r=>{entered=r;});
 const d=createDiagnosticDialogue({orchestrator,assertActive:async()=>{
  if(++checks===1){entered();await new Promise(r=>{release=r;});}
 }});
 const work=d.turn(start);await ready;
 await assert.rejects(d.turn(start),/dialogue_busy/);
 d.reset();release();await assert.rejects(work,/dialogue_invalidated/);
 await assert.rejects(d.turn({action:'refine',dtcs:['P0301']}),/no_active_context/);
 assert.equal((await d.turn(start)).turn,1);
});
