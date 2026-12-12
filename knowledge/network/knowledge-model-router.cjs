"use strict";
// Explicit, bounded provider routing for documentary ranking. No provider is
// discovered on the network; only trusted host-configured adapters are admitted.
const NAMES=new Set(['ollama','gemini','openai']);
const fail=()=>{throw Error('invalid_model_routing');};
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
function normalize(selection,packet){
 if(!exact(selection,['selected','checks'])||!Array.isArray(selection.selected)||!Array.isArray(selection.checks))fail();
 const tokens=packet.candidates.map(c=>c.token);
 if(selection.selected.length!==tokens.length||new Set(selection.selected).size!==tokens.length||selection.selected.some(x=>!tokens.includes(x))||selection.checks.length<1||selection.checks.length>4||new Set(selection.checks).size!==selection.checks.length||selection.checks.some(x=>!packet.allowedChecks.includes(x)))fail();
 const rank={documented_scope:0,scope_unconfirmed:1,analogy:2};
 const strengths=new Map(packet.candidates.map(c=>[c.token,rank[c.status]??0]));
 return {selected:selection.selected.slice().sort((a,b)=>strengths.get(a)-strengths.get(b)),checks:selection.checks.slice()};
}
function createRankingRouter({mode='auto',local=null,cloud=null,maxCloudCalls=3}={}){
 if(!['auto','crosscheck'].includes(mode)||!Number.isInteger(maxCloudCalls)||maxCloudCalls<0||maxCloudCalls>16)fail();
 function validate(entry,external){
  if(entry===null)return;
  if(!exact(entry,['name','provider'])||!NAMES.has(entry.name)||entry.provider?.external!==external||typeof entry.provider.select!=='function'||(entry.name==='ollama')===external)fail();
 }
 validate(local,false);validate(cloud,true);
 if(mode==='crosscheck'&&(!local||!cloud||maxCloudCalls===0))fail();
 // Capture adapters rather than mutable host objects. A quota is scoped to the
 // lifetime of this router (one CLI operation/session), not a billing guarantee.
 const localEntry=local&&Object.freeze({...local}),cloudEntry=cloud&&Object.freeze({...cloud});
 let used=0,busy=false;
 async function selectWithReport(packet,{allowExternal=false,assertActive=()=>{}}={}){
  if(busy||typeof assertActive!=='function')fail();
  busy=true;
  const attempts=[];
  const report=(selection,status)=>({selection,routing:{mode,status,attempts:attempts.slice(),cloudCallsUsed:used,cloudCallLimit:maxCloudCalls}});
  try{
   await assertActive();
   if(!packet||!Array.isArray(packet.candidates)||!packet.candidates.length||packet.operation==='compare_local')return report(null,'no_eligible_evidence');
   const original=structuredClone(packet);
   async function run(entry){
    if(!entry)return null;
    await assertActive();
    if(entry.provider.external){
     if(allowExternal!==true){attempts.push({provider:entry.name,outcome:'not_enabled'});return null;}
     if(used>=maxCloudCalls){attempts.push({provider:entry.name,outcome:'budget_exhausted'});return null;}
     used++;
    }
    let answer;
    try{answer=normalize(await entry.provider.select(structuredClone(original)),original);}
    catch{answer=null;}
    // A changed account/session must stop the routing sequence, not be treated
    // as a model outage which could trigger another (possibly paid) request.
    await assertActive();
    attempts.push({provider:entry.name,outcome:answer?'accepted':'unavailable_or_invalid'});
    return answer;
   }
   const first=await run(localEntry);
   if(mode==='auto'){
    if(first)return report(first,'local_model');
    const second=await run(cloudEntry);
    return report(second,second?'cloud_model':'documentary_fallback');
   }
   // Crosschecking is not proof of truth. Both independent adapters must
   // return the same evidence ordering and the same check set; no third vote.
   if(!first)return report(null,'crosscheck_incomplete');
   const second=await run(cloudEntry);
   if(!second)return report(null,'crosscheck_incomplete');
   const agrees=JSON.stringify(first.selected)===JSON.stringify(second.selected)&&JSON.stringify(first.checks.slice().sort())===JSON.stringify(second.checks.slice().sort());
   return report(agrees?first:null,agrees?'crosscheck_agreement':'crosscheck_disagreement');
  }finally{busy=false;}
 }
 return Object.freeze({external:!!cloudEntry,selectWithReport,async select(packet){
  // Generic callers cannot accidentally enable external access.
  const result=await selectWithReport(packet);
  if(!result.selection)fail();return result.selection;
 }});
}
module.exports={createRankingRouter};
