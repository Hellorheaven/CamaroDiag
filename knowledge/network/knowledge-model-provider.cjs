"use strict";
// Optional remote ranking adapters; no tool calls, remote URLs chosen by
// users/models, conversation persistence, auto retries or key logging.
const URL='https://api.openai.com/v1/responses';
const MAX=64*1024;
const {CHECKS}=require('./knowledge-advice.cjs');
const fail=()=>{throw Error('model_provider_unavailable');};
const INSTRUCTIONS='Rank all supplied candidate tokens within their evidence strength. Return each token exactly once and select one to four allowed read-only verification categories. These are only documentary leads, not verified diagnoses, repairs or permissions. Do not invent evidence, tools, or operations.';
async function boundedJSON(response){if(!response.ok||!response.body)fail();const declared=response.headers.get('content-length');if(declared!==null&&Number(declared)>MAX)fail();const reader=response.body.getReader(),chunks=[];let total=0;try{for(;;){const {done,value}=await reader.read();if(done)break;total+=value.length;if(total>MAX){await reader.cancel();fail();}chunks.push(Buffer.from(value));}}finally{reader.releaseLock();}return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks,total)));}
// Enforce minimization again at the actual egress boundary, even if a future
// caller bypasses the normal advice adapter. No free text in the packet.
function validatePacket(p){
 const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
 const count=(n,max)=>Number.isInteger(n)&&n>=0&&n<=max;
 const ops={diagnose:['verify_vehicle_scope','confirm_dtc_conditions','read_freeze_frame','review_supported_live_data','consult_documented_sources','no_sufficient_evidence'],identify_ecu:['verify_ecu_identity','collect_missing_identity','consult_documented_sources','compare_verified_reference','no_sufficient_evidence'],list_assets:['verify_vehicle_scope','verify_ecu_identity','consult_documented_sources','compare_verified_reference','no_sufficient_evidence']};
 if(!exact(p,['schema','operation','candidates','allowedChecks'])||p.schema!=='camarodiag-minimized-advice-v1'||!Object.hasOwn(ops,p.operation)||!Array.isArray(p.candidates)||p.candidates.length<1||p.candidates.length>12||!Array.isArray(p.allowedChecks)||p.allowedChecks.length!==ops[p.operation].length||new Set(p.allowedChecks).size!==p.allowedChecks.length||p.allowedChecks.some(x=>!CHECKS.includes(x)||!ops[p.operation].includes(x)))fail();
 p.candidates.forEach((c,i)=>{
  if(c?.token!=='E'+(i+1))fail();
  if(p.operation==='diagnose'){
   if(!exact(c,['token','status','dtcs','conditionMet','sourceCount'])||!['documented_scope','scope_unconfirmed','analogy'].includes(c.status)||!Array.isArray(c.dtcs)||c.dtcs.length>8||new Set(c.dtcs).size!==c.dtcs.length||c.dtcs.some(x=>typeof x!=='string'||! /^[PBCU][0-3][0-9A-F]{3}$/.test(x))||typeof c.conditionMet!=='boolean'||!count(c.sourceCount,32))fail();
  }else if(p.operation==='identify_ecu'){
   if(!exact(c,['token','kind','status','referenceCount','availableAssetCount'])||!['firmware','calibration','calibration_definition','diagnostic_definition','memory_layout'].includes(c.kind)||!['known_identity','unknown_identity','incomplete_identity'].includes(c.status)||!count(c.referenceCount,100)||!count(c.availableAssetCount,50))fail();
  }else if(!exact(c,['token','status','referenceCount'])||c.status!=='indexed_asset'||!count(c.referenceCount,128))fail();
 });
}
// Keep the same response contract for every provider, including direct callers
// that do not pass through the ranking router.
function validateSelection(raw,packet){
 if(typeof raw!=='string'||raw.length>4096)fail();
 const result=JSON.parse(raw),tokens=packet.candidates.map(c=>c.token);
 if(!result||Object.getPrototypeOf(result)!==Object.prototype||Object.keys(result).sort().join(',')!=='checks,selected'||!Array.isArray(result.selected)||result.selected.length!==tokens.length||new Set(result.selected).size!==tokens.length||result.selected.some(t=>!tokens.includes(t))||!Array.isArray(result.checks)||result.checks.length<1||result.checks.length>4||new Set(result.checks).size!==result.checks.length||result.checks.some(c=>!packet.allowedChecks.includes(c)))fail();
 return result;
}
function createOpenAIProvider({apiKey,model,fetchImpl=fetch,timeoutMs=15000}){
 if(typeof apiKey!=='string'||apiKey.length<16||apiKey.length>512||/\s/.test(apiKey)||typeof model!=='string'||! /^[A-Za-z0-9_.:-]{1,128}$/.test(model)||!Number.isInteger(timeoutMs)||timeoutMs<1000||timeoutMs>30000)fail();
 return Object.freeze({external:true,async select(packet){
  // packet is constructed only by knowledge-advice. No tool or arbitrary URL.
  validatePacket(packet);
  const tokens=packet.candidates.map(c=>c.token);if(!tokens.length||tokens.length>12)fail();
  const schema={type:'object',properties:{selected:{type:'array',items:{type:'string',enum:tokens}},checks:{type:'array',items:{type:'string',enum:packet.allowedChecks}}},required:['selected','checks'],additionalProperties:false};
  const body={model,store:false,instructions:INSTRUCTIONS,input:JSON.stringify(packet),max_output_tokens:1024,text:{format:{type:'json_schema',name:'camarodiag_advice',strict:true,schema}}};
  const r=await fetchImpl(URL,{method:'POST',headers:{Authorization:'Bearer '+apiKey,'Content-Type':'application/json'},body:JSON.stringify(body),redirect:'error',signal:AbortSignal.timeout(timeoutMs)});
  const data=await boundedJSON(r);if(data.status!=='completed'||!Array.isArray(data.output))fail();const messages=data.output.filter(o=>o.type==='message');if(messages.length!==1||messages[0].role!=='assistant'||!Array.isArray(messages[0].content)||messages[0].content.length!==1||messages[0].content[0].type!=='output_text')fail();
  return validateSelection(messages[0].content[0].text,packet);
 }});
}
// The cloud adapter is intentionally not a general chat or file-upload API.
const GEMINI_ORIGIN='https://generativelanguage.googleapis.com/v1beta/models/';
function createGeminiProvider({apiKey,model,fetchImpl=fetch,timeoutMs=15000}){
 if(typeof apiKey!=='string'||apiKey.length<16||apiKey.length>512||!/^[A-Za-z0-9_-]+$/.test(apiKey)||typeof model!=='string'||!/^gemini-[A-Za-z0-9_.-]{1,100}$/.test(model)||!Number.isInteger(timeoutMs)||timeoutMs<1000||timeoutMs>30000)fail();
 const url=GEMINI_ORIGIN+model+':generateContent';
 return Object.freeze({external:true,async select(packet){
  validatePacket(packet);
  const tokens=packet.candidates.map(c=>c.token);
  const schema={type:'object',properties:{selected:{type:'array',items:{type:'string',enum:tokens},minItems:tokens.length,maxItems:tokens.length},checks:{type:'array',items:{type:'string',enum:packet.allowedChecks},minItems:1,maxItems:4}},required:['selected','checks'],additionalProperties:false};
  const body={systemInstruction:{parts:[{text:INSTRUCTIONS}]},contents:[{role:'user',parts:[{text:JSON.stringify(packet)}]}],generationConfig:{candidateCount:1,maxOutputTokens:1024,responseMimeType:'application/json',responseJsonSchema:schema}};
  const r=await fetchImpl(url,{method:'POST',headers:{'x-goog-api-key':apiKey,'Content-Type':'application/json'},body:JSON.stringify(body),redirect:'error',signal:AbortSignal.timeout(timeoutMs)});
  const data=await boundedJSON(r);
  if(data.promptFeedback?.blockReason||!Array.isArray(data.candidates)||data.candidates.length!==1)fail();
  const candidate=data.candidates[0];
  if(candidate.finishReason!=='STOP'||candidate.content?.role!=='model'||!Array.isArray(candidate.content.parts))fail();
  const parts=candidate.content.parts;
  // Thought parts are not exposed as output. Reject all tool and mixed payloads.
  if(parts.some(p=>!p||typeof p.text!=='string'||Object.keys(p).some(k=>!['text','thought','thoughtSignature'].includes(k))||('thought' in p&&typeof p.thought!=='boolean')))fail();
  const answer=parts.filter(p=>p.thought!==true);
  if(answer.length!==1||answer[0].text.length>4096)fail();
  return validateSelection(answer[0].text,packet);
 }});
}
// Ollama ranking is separate from prose generation. Only the same minimized
// packet is sent, even on loopback. A host must explicitly disable cloud mode.
function createOllamaProvider({model,localOnlyAcknowledged=false,fetchImpl=fetch,timeoutMs=15000}){
 if(localOnlyAcknowledged!==true||typeof model!=='string'||model.length>100||!/^[A-Za-z0-9_.-]+(?::[A-Za-z0-9_.-]+)?$/.test(model)||/cloud/i.test(model)||!Number.isInteger(timeoutMs)||timeoutMs<1000||timeoutMs>30000)fail();
 return Object.freeze({external:false,async select(packet){
  validatePacket(packet);
  const tokens=packet.candidates.map(c=>c.token);
  const schema={type:'object',properties:{selected:{type:'array',items:{type:'string',enum:tokens}},checks:{type:'array',items:{type:'string',enum:packet.allowedChecks}}},required:['selected','checks'],additionalProperties:false};
  const body={model,messages:[{role:'system',content:INSTRUCTIONS},{role:'user',content:JSON.stringify(packet)}],format:schema,stream:false,keep_alive:0,options:{temperature:0.1,num_predict:512}};
  const r=await fetchImpl('http://127.0.0.1:11434/api/chat',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body),redirect:'error',signal:AbortSignal.timeout(timeoutMs)});
  const data=await boundedJSON(r);
  if(data.done!==true||data.done_reason!=='stop'||data.message?.role!=='assistant'||data.message.tool_calls?.length||typeof data.message.content!=='string'||data.message.content.length>4096)fail();
  return validateSelection(data.message.content,packet);
 }});
}
// Only explicit host configuration enables network access. No model-selected
// endpoint, no default paid model and no switching between cloud providers.
function configuredProvider(env=process.env,fetchImpl=fetch){
 const choice=env.CAMARODIAG_AI_PROVIDER;
 if(!choice||choice==='local')return undefined;
 const options={model:env.CAMARODIAG_AI_MODEL,fetchImpl};
 function cloud(name){
  if(name==='openai')return createOpenAIProvider({...options,apiKey:env.OPENAI_API_KEY});
  if(name==='gemini')return createGeminiProvider({...options,apiKey:env.GEMINI_API_KEY});
  fail();
 }
 function ollama(model){
  return createOllamaProvider({model,localOnlyAcknowledged:env.CAMARODIAG_LOCAL_ONLY_ACK==='1',fetchImpl});
 }
 if(choice==='openai'||choice==='gemini')return cloud(choice);
 if(choice==='ollama')return ollama(env.CAMARODIAG_LOCAL_MODEL||options.model);
 if(choice==='auto'||choice==='crosscheck'){
  const {createRankingRouter}=require('./knowledge-model-router.cjs');
  const localModel=env.CAMARODIAG_LOCAL_MODEL;
  const remote=env.CAMARODIAG_AI_CLOUD_PROVIDER;
  if(remote&&env.CAMARODIAG_AI_ALLOW_CLOUD!=='1')fail();
  const rawBudget=env.CAMARODIAG_AI_MAX_CLOUD_CALLS;
  if(rawBudget!==undefined&&!/^(?:[0-9]|1[0-6])$/.test(rawBudget))fail();
  const maxCloudCalls=rawBudget===undefined?3:Number(rawBudget);
  return createRankingRouter({mode:choice,
   local:localModel?{name:'ollama',provider:ollama(localModel)}:null,
   cloud:remote?{name:remote,provider:cloud(remote)}:null,maxCloudCalls});
 }
 fail();
}
module.exports={createOpenAIProvider,createGeminiProvider,createOllamaProvider,configuredProvider};
