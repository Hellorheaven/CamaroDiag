"use strict";
// Local session state for an explicitly selected diagnostic scope. No Firebase,
// persistence, publication, arbitrary tool invocation or remote conversation.
// Optional ranking provider sees only the minimized advice contract.
const {advise}=require('./knowledge-advice.cjs');
const MAX_TURNS=16;
const fail=code=>{throw Object.assign(Error(code),{code});};
function shape(x,allowed,required){
 if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).some(k=>!allowed.includes(k))||required.some(k=>!Object.hasOwn(x,k)))fail('invalid_dialogue_turn');
}
function createDiagnosticDialogue({orchestrator,provider,allowExternal=false,assertActive=()=>{}}){
 if(!orchestrator||typeof orchestrator.run!=='function'||typeof assertActive!=='function')fail('invalid_dialogue_host');
 let context=null,revision=null,turns=0,busy=false,closed=false,generation=0;
 function clear(){context=null;revision=null;turns=0;generation++;}
 return Object.freeze({
  reset(){clear();},
  close(){closed=true;clear();},
  async turn(input){
   if(closed)fail('dialogue_closed');
   if(busy)fail('dialogue_busy');
   await assertActive();
   shape(input,['action','vehicle','dtcs','symptoms'],['action']);
   let next;
   if(input.action==='start'){
    shape(input,['action','vehicle','dtcs','symptoms'],['action','vehicle','dtcs','symptoms']);
    next=structuredClone({vehicle:input.vehicle,dtcs:input.dtcs,symptoms:input.symptoms});
   }else if(input.action==='refine'){
    shape(input,['action','dtcs','symptoms'],['action']);
    if(!context||(!Object.hasOwn(input,'dtcs')&&!Object.hasOwn(input,'symptoms')))fail('no_active_context');
    // Replace observations, never merge DTCs from different captures implicitly.
    next=structuredClone({vehicle:context.vehicle,dtcs:input.dtcs??context.dtcs,symptoms:input.symptoms??context.symptoms});
    if(Object.hasOwn(input,'dtcs')&&input.dtcs===null||Object.hasOwn(input,'symptoms')&&input.symptoms===null)fail('invalid_dialogue_turn');
   }else fail('invalid_dialogue_turn');
   if(input.action==='refine'&&turns>=MAX_TURNS)fail('dialogue_limit');
   const token=generation;
   busy=true;
   try{
    // Run the existing typed evidence engine once; no model-selected action.
    const evidence=orchestrator.run('diagnose',next);
    if(input.action==='refine'&&evidence.corpusRevision!==revision)fail('corpus_changed');
    const current=async()=>{if(closed||generation!==token)fail('dialogue_invalidated');await assertActive();if(closed||generation!==token)fail('dialogue_invalidated');};
    await current();
    const result=await advise({orchestrator:{run:()=>evidence},tool:'diagnose',args:next,provider,allowExternal,assertActive:current});
    await current();
    context=next;revision=evidence.corpusRevision;turns=input.action==='start'?1:turns+1;
    return {schema:'camarodiag-dialogue-v1',turn:turns,corpusRevision:revision,
     mode:result.mode,reason:result.reason,...(result.routing?{routing:result.routing}:{}),evidence:result.selectedEvidence,
     communityLeads:evidence.data.communityLeads??[],coverage:evidence.data.coverage??null,
     suggestedChecks:[...new Set([...result.documentaryChecks,...result.suggestedChecks])],
     ...(result.mode==='model_assisted'?{modelSuggestedChecks:result.suggestedChecks}:{}),requiresIndependentVerification:true,
     executionAuthorized:false,publicationAuthorized:false};
   }finally{busy=false;}
  }
 });
}
module.exports={createDiagnosticDialogue,MAX_TURNS};
