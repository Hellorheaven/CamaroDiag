"use strict";
// One optional OpenAI Responses adapter; no tool calls, remote URLs chosen by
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
  const result=messages[0].content[0].text;if(typeof result!=='string'||result.length>4096)fail();return JSON.parse(result);
 }});
}
module.exports={createOpenAIProvider};
