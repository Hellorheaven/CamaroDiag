"use strict";
// The host owns the verified corpus, the selected operation, and its inputs.
// A model receives a bounded, minimized packet and may only rank local evidence
// and choose from fixed read-only follow-up categories. Never call an ECU or
// publisher, accept an assessment, or interpret model output as a repair.
const DTC=/^[PBCU][0-3][0-9A-F]{3}$/;
const CHECKS=Object.freeze(['verify_vehicle_scope','confirm_dtc_conditions','read_freeze_frame','review_supported_live_data','consult_documented_sources','verify_ecu_identity','compare_verified_reference','collect_missing_identity','no_sufficient_evidence']);
const fail=code=>{throw Object.assign(Error(code),{code});};
function exact(x,keys){if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).sort().join(',')!==keys.slice().sort().join(','))fail('invalid_advice');}
function optionsFor(evidence){
  if(evidence.tool==='diagnose')return ['verify_vehicle_scope','confirm_dtc_conditions','read_freeze_frame','review_supported_live_data','consult_documented_sources','no_sufficient_evidence'];
  if(evidence.tool==='identify_ecu')return ['verify_ecu_identity','collect_missing_identity','consult_documented_sources','compare_verified_reference','no_sufficient_evidence'];
  if(evidence.tool==='list_assets')return ['verify_vehicle_scope','verify_ecu_identity','consult_documented_sources','compare_verified_reference','no_sufficient_evidence'];
  if(evidence.tool==='compare_local')return ['compare_verified_reference','verify_ecu_identity','no_sufficient_evidence'];
  fail('unsupported_advice_tool');
}
function prepare(evidence){
  if(evidence?.schema!=='camarodiag-evidence-v1'||evidence.evidenceOnly!==true||evidence.executionAuthorized!==false||!Number.isSafeInteger(evidence.corpusRevision)||evidence.corpusRevision<1)fail('invalid_evidence');
  const rows=[];const add=(item,facts)=>{if(rows.length<12)rows.push({token:'E'+(rows.length+1),item,facts});};
  const data=evidence.data;
  if(evidence.tool==='diagnose')for(const h of data.hits){
    if(!['documented_scope','scope_unconfirmed','analogy'].includes(h.status)||h.executionAuthorized!==false||!Array.isArray(h.matchedDtcs)||h.matchedDtcs.some(x=>!DTC.test(x)))fail('invalid_evidence');
    add(h,{status:h.status,dtcs:[...new Set(h.matchedDtcs)].slice(0,8),conditionMet:h.conditionMet===true,sourceCount:Math.min(32,new Set(h.sourceReferences.map(ref=>ref.id)).size)});
  }else if(evidence.tool==='identify_ecu')for(const h of data.results){
    if(!['firmware','calibration','calibration_definition','diagnostic_definition','memory_layout'].includes(h.kind)||!['known_identity','unknown_identity','incomplete_identity'].includes(h.status)||h.flashAuthorized!==false)fail('invalid_evidence');
    add(h,{kind:h.kind,status:h.status,referenceCount:Math.min(100,h.matchingReferenceCount),availableAssetCount:Math.min(50,h.availableAssets.length)});
  }else if(evidence.tool==='list_assets')for(const h of data.assets){
    if(h.executionAuthorized!==false)fail('invalid_evidence');add(h,{status:'indexed_asset',referenceCount:Math.min(128,h.referenceIds.length)});
  }else if(evidence.tool!=='compare_local')fail('unsupported_advice_tool');
  // Deliberately excludes all free text, scopes, source URLs, identifiers,
  // object hashes, sizes, raw measurements, and user-provided request fields.
  const packet={schema:'camarodiag-minimized-advice-v1',operation:evidence.tool,candidates:rows.map(r=>({token:r.token,...r.facts})),allowedChecks:optionsFor(evidence)};
  return {rows,packet};
}
function fallback(prepared){const {rows,packet}=prepared;const selected=rows.map(r=>r.token);let checks;
  if(!rows.length)checks=packet.operation==='compare_local'?['compare_verified_reference','verify_ecu_identity']:['no_sufficient_evidence'];
  else if(packet.operation==='diagnose')checks=['verify_vehicle_scope','confirm_dtc_conditions','consult_documented_sources'];
  else if(packet.operation==='identify_ecu')checks=['verify_ecu_identity','collect_missing_identity','consult_documented_sources'];
  else checks=['verify_vehicle_scope','verify_ecu_identity','consult_documented_sources'];
  return {selected,checks};}
function validateSelection(result,prepared){exact(result,['selected','checks']);const tokens=prepared.rows.map(r=>r.token);if(!Array.isArray(result.selected)||result.selected.length!==tokens.length||new Set(result.selected).size!==tokens.length||result.selected.some(t=>!tokens.includes(t))||!Array.isArray(result.checks)||!result.checks.length||result.checks.length>4||new Set(result.checks).size!==result.checks.length||result.checks.some(c=>!prepared.packet.allowedChecks.includes(c)))fail('invalid_model_selection');
  // Cannot bury a stronger documented match below an analogy or convert
  // insufficient evidence into a repair. Evidence strength is deterministic.
  const rank={documented_scope:0,scope_unconfirmed:1,analogy:2};const byToken=new Map(prepared.rows.map(r=>[r.token,r]));
  const selected=result.selected.slice().sort((a,b)=>(rank[byToken.get(a).facts.status]??0)-(rank[byToken.get(b).facts.status]??0));
  if(!tokens.length&&!result.checks.includes('no_sufficient_evidence'))fail('invalid_model_selection');
  return {selected,checks:result.checks};
}
async function advise({orchestrator,tool,args,localBuffers,provider,allowExternal=false,assertActive=()=>{}}){
  if(typeof assertActive!=='function')fail('invalid_advice_host');
  await assertActive();
  const evidence=orchestrator.run(tool,args,localBuffers),prepared=prepare(evidence);const documentary=fallback(prepared);let result=documentary,mode='local',reason=null,routing;
  // Local comparison results never cross a model boundary. No provider call on
  // an empty candidate set. Host opt-in is separate from sharing contributions.
  await assertActive();
  if(provider&&tool!=='compare_local'&&prepared.rows.length){
    if(typeof provider.selectWithReport==='function'){
      try{
        const response=await provider.selectWithReport(structuredClone(prepared.packet),{allowExternal:allowExternal===true,assertActive});
        const r=response.routing;
        // Only fixed metadata can enter the answer, never backend error strings.
        exact(r,['mode','status','attempts','cloudCallsUsed','cloudCallLimit']);
        const statuses=['local_model','cloud_model','documentary_fallback','crosscheck_incomplete','crosscheck_agreement','crosscheck_disagreement','no_eligible_evidence'];
        if(!['auto','crosscheck'].includes(r.mode)||!statuses.includes(r.status)||!Array.isArray(r.attempts)||r.attempts.length>2||!Number.isInteger(r.cloudCallsUsed)||!Number.isInteger(r.cloudCallLimit)||r.cloudCallsUsed<0||r.cloudCallsUsed>16||r.cloudCallLimit<0||r.cloudCallLimit>16||r.cloudCallsUsed>r.cloudCallLimit)fail('invalid_routing_report');
        for(const a of r.attempts){exact(a,['provider','outcome']);if(!['ollama','gemini','openai'].includes(a.provider)||!['accepted','not_enabled','budget_exhausted','unavailable_or_invalid'].includes(a.outcome))fail('invalid_routing_report');}
        const successful=['local_model','cloud_model','crosscheck_agreement'].includes(r.status);
        if(successful!==!!response.selection)fail('invalid_routing_report');
        if(response.selection){result=validateSelection(response.selection,prepared);mode='model_assisted';}
        else reason=r.status;
        routing=structuredClone(r);
      }catch{reason='provider_unavailable_or_invalid';}
    }else if(provider.external===true&&allowExternal!==true)reason='external_not_enabled';
    else{try{result=validateSelection(await provider.select(structuredClone(prepared.packet)),prepared);mode='model_assisted';}catch{reason='provider_unavailable_or_invalid';}}
  }
  await assertActive();
  const byToken=new Map(prepared.rows.map(r=>[r.token,r.item]));
  let selectedEvidence=result.selected.map(t=>byToken.get(t));
  // Limit model admission, not documentary retrieval. Preserve all original
  // diagnostic hits and their scope ordering even beyond the model packet.
  if(tool==='diagnose'){
    const rank={documented_scope:0,scope_unconfirmed:1,analogy:2};
    const admitted=new Set(prepared.rows.map(r=>r.item.recordId));
    selectedEvidence=[...selectedEvidence,...evidence.data.hits.filter(h=>!admitted.has(h.recordId))]
      .sort((a,b)=>rank[a.status]-rank[b.status]);
  }
  return {schema:'camarodiag-advice-v1',mode,reason,...(routing?{routing}:{}),corpusRevision:evidence.corpusRevision,operation:tool,selectedEvidence,suggestedChecks:result.checks,documentaryChecks:documentary.checks.slice(),localEvidence:evidence,requiresIndependentVerification:true,executionAuthorized:false,publicationAuthorized:false};
}
module.exports={CHECKS,advise};
