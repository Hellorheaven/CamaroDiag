"use strict";
// Review triage, not a probability of correctness or an attestation.
// No local user file or inferred engineering meaning is accepted here.
const fail=()=>{throw Error('invalid_documentary_qualification');};
function qualifyReviewDossier(dossier){
 if(dossier?.schema!=='camarodiag-documentary-dossier-v1'||dossier.independentReviewRequired!==true||
    dossier.executionAuthorized!==false||dossier.publicationAuthorized!==false||
    dossier.documentaryDefinitionsVerified!==false||!Array.isArray(dossier.draft?.held)||
    !Array.isArray(dossier.draft?.evidence))fail();
 const rows=new Map(),numeric=new Map(),semantic=new Map();
 for(const r of dossier.numericPreflight?.rows??[]){
  if(typeof r.tableId!=='string'||numeric.has(r.tableId)||typeof r.passed!=='boolean')fail();
  numeric.set(r.tableId,r.passed);
 }
 const advice=dossier.semanticAdvisory;
 if(advice?.status==='unverified_model_advice'){
  if(advice.publicationAuthorized!==false||advice.executionAuthorized!==false||
     advice.independentReviewRequired!==true||advice.documentaryDefinitionsVerified!==false||!Array.isArray(advice.rows))fail();
  for(const r of advice.rows){
   if(typeof r.tableId!=='string'||semantic.has(r.tableId)||
      !['possible_support','possible_conflict','insufficient_evidence'].includes(r.status))fail();
   semantic.set(r.tableId,r.status);
  }
 }
 for(const r of dossier.draft.held){
  if(typeof r.tableId!=='string'||rows.has(r.tableId))fail();
  rows.set(r.tableId,{tableId:r.tableId,status:'competing_documentary_definition',witnessCount:0,
   sourceCount:0,numericStatus:'not_tested',semanticStatus:'not_assessed'});
 }
 for(const e of dossier.draft.evidence){
  if(typeof e.tableId!=='string'||rows.has(e.tableId)||!Array.isArray(e.witnesses)||
     !e.witnesses.length||e.witnesses.length>32||
     new Set(e.witnesses.map(w=>w.viaBindingId)).size!==e.witnesses.length||
     e.witnesses.some(w=>typeof w.viaBindingId!=='string'||!Array.isArray(w.sourceIds)||!w.sourceIds.length))fail();
  const witnessCount=e.witnesses.length,sourceCount=new Set(e.witnesses.flatMap(w=>w.sourceIds)).size;
  const numericStatus=numeric.has(e.tableId)?numeric.get(e.tableId)?'passed':'failed':'not_tested';
  const semanticStatus=semantic.get(e.tableId)??'not_assessed';
  let status='awaiting_numeric_review';
  if(numericStatus==='failed')status='numeric_conflict';
  else if(numericStatus==='passed'){
   if(semanticStatus==='possible_conflict')status='semantic_conflict';
   else if(dossier.draft.truncated)status='incomplete_search';
   else status=witnessCount>1?'multiple_reference_paths':'single_reference_path';
  }
  rows.set(e.tableId,{tableId:e.tableId,status,witnessCount,sourceCount,numericStatus,semanticStatus});
 }
 if([...numeric.keys()].some(id=>!rows.has(id))||[...semantic.keys()].some(id=>numeric.get(id)!==true))fail();
 const list=[...rows.values()].sort((a,b)=>a.tableId.localeCompare(b.tableId));
 const counts={competing_documentary_definition:0,numeric_conflict:0,semantic_conflict:0,incomplete_search:0,
  awaiting_numeric_review:0,single_reference_path:0,multiple_reference_paths:0};
 for(const row of list)counts[row.status]++;
 return {schema:'camarodiag-documentary-qualification-v1',rows:list,counts,
  searchComplete:!dossier.draft.truncated,independentSourcesVerified:false,
  independentReviewRequired:true,documentaryDefinitionsVerified:false,executionAuthorized:false,publicationAuthorized:false};
}
module.exports={qualifyReviewDossier};
