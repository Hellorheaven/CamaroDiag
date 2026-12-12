"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {createLocalModel}=require('./knowledge-local-model.cjs');
const evidence={intent:'diagnose',executionAuthorized:false,publicationAuthorized:false,
 queryCodes:['P0300'],privateQuestion:'do not send',evidence:[{recordId:'fixture.record',status:'scope_unconfirmed',executionAuthorized:false,vehicleVerified:false,safetyCritical:false,modelExcerptEligible:true,queryCodes:['P0300'],originalText:'Synthetic misfire reference',sourceReferences:[{url:'https://example.invalid/ref'}]}]};
function reply(claims){return new Response(JSON.stringify({done:true,done_reason:'stop',message:{role:'assistant',content:JSON.stringify({claims})}}),{status:200,headers:{'Content-Type':'application/json'}});}
test('local model receives only bounded excerpts and ephemeral tokens at fixed loopback endpoint',async()=>{
 let called=0;
 const provider=createLocalModel({model:'fixture:local',localOnlyAcknowledged:true,fetchImpl:async(url,request)=>{
  called++;assert.equal(url,'http://127.0.0.1:11434/api/chat');assert.equal(request.redirect,'error');
  const body=JSON.parse(request.body);assert.equal(body.stream,false);assert.equal(body.keep_alive,0);assert(!Object.hasOwn(body,'tools'));
  assert(!request.body.includes('do not send'));assert(!request.body.includes('fixture.record'));assert(!request.body.includes('example.invalid'));assert(!request.body.includes('P0300'));
  const packet=JSON.parse(body.messages[1].content);assert.deepEqual(packet,{language:'fr',candidates:[{token:'E1',excerpt:'Synthetic misfire reference',status:'scope_unconfirmed'}]});
  return reply([{text:'Cette référence décrit une piste documentaire.',references:['E1']}]);
 }});
 const result=await provider.draft(evidence,'fr');assert.equal(called,1);
 assert.equal(result.status,'unverified_model_draft');assert.deepEqual(result.claims[0].recordIds,['fixture.record']);
 assert.equal(result.executionAuthorized,false);assert.equal(result.publicationAuthorized,false);
});
test('local-only configuration and invalid model output fail closed',async()=>{
 assert.throws(()=>createLocalModel({model:'fixture'}));
 assert.throws(()=>createLocalModel({model:'fixture:cloud',localOnlyAcknowledged:true}));
 for(const claim of [{text:'invented',references:['E9']},{text:'Flash this ECU',references:['E1']},
  {text:'test@example.invalid',references:['E1']},{text:'0x1234',references:['E1']},{text:'no evidence',references:[]}]){
  const provider=createLocalModel({model:'fixture',localOnlyAcknowledged:true,fetchImpl:async()=>reply([claim])});
  await assert.rejects(provider.draft(evidence,'en'),/local_model_unavailable_or_invalid/);
 }
});
test('obviously private or empty source excerpts are skipped without a model call',async()=>{
 const provider=createLocalModel({model:'fixture',localOnlyAcknowledged:true,fetchImpl:async()=>{throw Error('must not fetch');}});
 for(const text of ['','2G1FA1E3XC0000001','https://example.invalid','account@example.invalid'])
  assert.equal(await provider.draft({...evidence,evidence:[{...evidence.evidence[0],originalText:text}]},'fr'),null);
});

test('critical and truncated evidence never enters the optional local model',async()=>{
 const provider=createLocalModel({model:'fixture',localOnlyAcknowledged:true,fetchImpl:async()=>{throw Error('must not fetch');}});
 for(const row of [{safetyCritical:true},{modelExcerptEligible:false},{safetyCritical:undefined},{originalText:'Safe prefix '+ 'x'.repeat(700)+' test@example.invalid'},{originalText:'Flasher un ECU'}])
  assert.equal(await provider.draft({...evidence,evidence:[{...evidence.evidence[0],...row}]},'fr'),null);
});
