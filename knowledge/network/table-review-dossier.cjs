"use strict";
// Prepare a documentary review dossier from a verified generic catalogue.
// No user files, evaluator claims, private identities or signing authority.
const {deriveTableReviewDraft}=require('./table-review-draft.cjs');
const {inspectPairNumerics,makePair}=require('./ecu-table-comparison.cjs');
const {digest}=require('./ecu-reference.cjs');
const {qualifyReviewDossier}=require('./table-review-qualification.cjs');
const qualified=dossier=>({...dossier,qualification:qualifyReviewDossier(dossier)});
const fail=code=>{throw Object.assign(Error(code),{code});};
async function prepareReviewDossier({corpus,sequence,request,reader,signal}){
 if(!Number.isSafeInteger(sequence)||sequence<1)fail('invalid_documentary_sequence');
 signal?.throwIfAborted();
 const draft=deriveTableReviewDraft(corpus,request);
 const base={schema:'camarodiag-documentary-dossier-v1',sequence,target:draft.target,
  independentReviewRequired:true,documentaryDefinitionsVerified:false,executionAuthorized:false,publicationAuthorized:false};
 if(!draft.input)return qualified({...base,status:draft.status,draft,numericPreflight:null,proposal:null,sources:[]});
 if(typeof reader?.withAsset!=='function')fail('invalid_documentary_reader');
 const input=draft.input,selected=draft.evidence.map(e=>e.tableId);
 const report=await reader.withAsset(input.referenceBindingId,undefined,({plain:reference})=>
  reader.withAsset(input.candidateBindingId,undefined,({plain:candidate})=>
   inspectPairNumerics(corpus,input,reference,candidate,{tableIds:selected,guard:()=>signal?.throwIfAborted()}),signal),signal);
 signal?.throwIfAborted();
 const index=new Map((corpus.sources??[]).map(s=>[s.id,s]));
 const describeSource=id=>{
  const source=index.get(id);if(!source)fail('missing_source');
  return {sourceId:id,catalogueDigest:digest(source),documentDigestRequired:true};
 };
 const pass=new Set(report.rows.filter(t=>t.passed).map(t=>t.tableId));
 const old=new Set(draft.target.existingTableIds);
 const tables=input.tables.filter(t=>old.has(t.id)||pass.has(t.id));
 let proposal=null;
 if(pass.size){
  const retainedEvidence=draft.evidence.filter(e=>pass.has(e.tableId));
  // Preserve earlier sources; discard provenance that supported only failed additions.
  const prior=(corpus.ecu_table_pairs??[]).find(p=>p.id===draft.target.expectedPairId);
  const sourceIds=[...new Set([...(prior?.sourceIds??[]),...retainedEvidence.flatMap(e=>e.witnesses.flatMap(w=>w.sourceIds))])].sort();
  const next={...input,tables,sourceIds};
  const pair=makePair(next,corpus);
  proposal={kind:prior?'ecu_table_pair_extension':'ecu_table_pair',expectedPairId:prior?.id??null,
   pairId:pair.id,input:next,evidence:retainedEvidence,sources:sourceIds.map(describeSource)};
 }
 return qualified({...base,status:proposal?'documentary_review_required':'numeric_review_required',draft,numericPreflight:report,
  proposal,sources:(proposal?.input.sourceIds??input.sourceIds).map(describeSource),
  excludedSourceIds:proposal?input.sourceIds.filter(id=>!proposal.input.sourceIds.includes(id)):[]});
}
module.exports={prepareReviewDossier};
