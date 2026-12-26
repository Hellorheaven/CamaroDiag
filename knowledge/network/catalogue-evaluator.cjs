"use strict";
// Server worker only. Deterministic automatic route for EXACT independently
// reviewed technical templates. No free-text inference, no model confidence,
// no user/UID, private request ID, or raw observations sent to a publication
// reviewer. Unknown templates remain pending for independent assessment.
const {createHash}=require('node:crypto');
const {validateProposal}=require('./contribution-flow.cjs');
const {makeCandidate,digestCandidate}=require('./publication-privacy.cjs');
const sha=x=>createHash('sha256').update(JSON.stringify(x)).digest('hex');
const fail=code=>{throw Object.assign(Error(code),{code});};
const CHECKS=['scopeEstablished','evidenceCorroborated','consistentWithReferences','privacyCleared','rightsCleared','noExecutableInstructions'];
const PUB=['trustedEvaluator','noPersonalData','reidentificationRiskCleared','catalogueDescriptionsCleared','technicalScopeCleared','rightsCleared','noExecutableInstructions'];
function technicalTemplate(p){return {kind:p.kind,vehicle:p.vehicle,dtcs:p.dtcs,referenceIds:p.referenceIds,observation:p.observation,resolution:p.resolution};}
function createCatalogueEvaluator({catalog,rules,checkPublication,checkDuplicate,checkObservation}){
 if(!catalog||!Array.isArray(rules)||rules.length>10000||typeof checkPublication!=='function'||typeof checkDuplicate!=='function'||typeof checkObservation!=='function')fail('invalid_evaluator_config');
 // The host loads only independently authenticated, current private rules.
 // It must never accept this configuration from an intake request or model.
 const trustedCatalog=Object.fromEntries(['variantIds','findingIds','resolutionIds','referenceIds'].map(k=>{
  if(!(catalog[k] instanceof Set))fail('invalid_evaluator_config');return [k,new Set(catalog[k])];
 }));
 const byDigest=new Map();
 for(const rule of rules){
  const {template,mapping,attestation}=structuredClone(rule);
  if(!template||Object.getPrototypeOf(template)!==Object.prototype||Object.keys(template).sort().join(',')!=='dtcs,kind,observation,referenceIds,resolution,vehicle')fail('invalid_evaluator_rule');
  const p=validateProposal({...template,schema:'camarodiag-contribution-v2',requestId:'00000000-0000-4000-8000-000000000000',userConfirmed:true});
  const canonical=technicalTemplate(p),digest=sha(canonical),candidate=makeCandidate(mapping,trustedCatalog),candidateDigest=digestCandidate(candidate);
  if(byDigest.has(digest)||candidate.kind!==canonical.kind||JSON.stringify(candidate.dtcs)!==JSON.stringify(canonical.dtcs)||
     candidate.referenceIds.length<1||JSON.stringify(candidate.referenceIds)!==JSON.stringify(canonical.referenceIds)||
     attestation?.trustedEvaluator!==true||attestation.risk!=='low'||attestation.templateDigest!==digest||
     attestation.candidateDigest!==candidateDigest||CHECKS.some(k=>attestation[k]!==true))fail('invalid_evaluator_rule');
  byDigest.set(digest,{candidate,mapping,candidateDigest});
 }
 return Object.freeze({async evaluate({payload,payloadDigest,signal}){
  const check=()=>signal?.throwIfAborted();check();
  const p=validateProposal(payload);if(sha(p)!==payloadDigest)fail('payload_changed');
  const rule=byDigest.get(sha(technicalTemplate(p)));
  if(!rule)return {payloadDigest,assessment:null,templateMatched:false};
  // Recheck the exact generalized candidate against current publication state,
  // including cross-release linkage and privacy of catalogue descriptions.
  // An unavailable reviewer or duplicate check is not positive evidence.
  const assessment={trustedEvaluator:true,risk:'low',uncertain:true,conflict:false};
  try{
   const pub=await checkPublication(structuredClone(rule.candidate));check();
   if(!pub||pub.candidateDigest!==rule.candidateDigest||PUB.some(k=>pub[k]!==true))
    return {payloadDigest,assessment:{...assessment,privacyCleared:false,publicationMappingUnverified:true}};
   const duplicate=await checkDuplicate(structuredClone(rule.candidate));check();
   if(duplicate!==false)return {payloadDigest,assessment:{...assessment,privacyCleared:true,rightsCleared:true,noExecutableInstructions:true,notDuplicateOrAbusive:false}};
   // A reviewed template validates the technical mapping, not the fact that
   // the reported event actually happened. An independent evidence check is
   // required for each private proposal; no repeated user confirmation can
   // substitute for it. Never send this payload to an external model.
   const observed=await checkObservation({technical:technicalTemplate(p),payloadDigest});check();
   if(!observed||observed.payloadDigest!==payloadDigest||observed.independentEvidenceVerified!==true||observed.scopeEstablished!==true){
    return {payloadDigest,assessment:{...assessment,privacyCleared:true,rightsCleared:true,noExecutableInstructions:true,notDuplicateOrAbusive:true,risk:'unknown'}};
   }
   const publicationAssessment={candidateDigest:rule.candidateDigest};for(const k of PUB)publicationAssessment[k]=true;
   return {payloadDigest,assessment:{...assessment,uncertain:false,...Object.fromEntries(CHECKS.map(k=>[k,true])),notDuplicateOrAbusive:true},
    mapping:structuredClone(rule.mapping),publicationAssessment};
  }catch{check();return {payloadDigest,assessment:null,templateMatched:true};}
 }});
}
module.exports={createCatalogueEvaluator,technicalTemplate};
