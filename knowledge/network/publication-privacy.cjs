"use strict";
// Publication boundary: construct a new technical record, never copy an intake
// record. Only codes from a separately maintained, trusted technical catalogue.
// This is not a full anonymization engine or an operational publisher.
const {createHash}=require("node:crypto");
const {isDeepStrictEqual}=require("node:util");
const ID=/^[a-z0-9][a-z0-9.-]{0,159}$/;
const DTC=/^[PBCU][0-3][0-9A-F]{3}$/;
const VIN=/\b[A-HJ-NPR-Z0-9]{17}\b/i;
const KINDS=new Set(["diagnostic_observation","documentary_correction","usability_improvement","repair_confirmed","technical_improvement"]);
function reject(){throw new Error("publication_privacy_not_cleared");}
function member(value,allowed){
  if(typeof value!=="string"||!ID.test(value)||VIN.test(value)||!(allowed instanceof Set)||!allowed.has(value))reject();
  return value;
}
function makeCandidate(input,catalog){
  if(!input||typeof input!=="object"||Array.isArray(input)||
    Object.keys(input).sort().join(",")!=="dtcs,findingId,kind,referenceIds,resolutionId,variantId")reject();
  if(!KINDS.has(input.kind)||!catalog)reject();
  if(!Array.isArray(input.dtcs)||input.dtcs.length>8||input.dtcs.some(x=>typeof x!=="string"||!DTC.test(x)))reject();
  if(!Array.isArray(input.referenceIds)||!input.referenceIds.length||input.referenceIds.length>8)reject();
  return {
    schema:"camarodiag-shared-technical-v1",
    kind:input.kind,
    variantId:member(input.variantId,catalog.variantIds),
    dtcs:[...new Set(input.dtcs)].sort(),
    findingId:member(input.findingId,catalog.findingIds),
    resolutionId:member(input.resolutionId,catalog.resolutionIds),
    referenceIds:[...new Set(input.referenceIds.map(x=>member(x,catalog.referenceIds)))].sort(),
    evidenceStatus:"community_observation",
    executionAuthorized:false
  };
}
function digestCandidate(candidate){
  return createHash("sha256").update(JSON.stringify(candidate)).digest("hex");
}
/**
 * Only trusted publication worker calls this, after checking participation and
 * the accepted proposal revision in the private queue. Independent evaluator
 * must assess the EXACT output, including catalogue descriptions, rare
 * combinations, linkage with other releases and reidentification risk.
 * The evaluator and catalogue must NOT be supplied by an untrusted client.
 * Free text, hashes of VIN/UID, request IDs, timestamps, account fields,
 * telemetry and attachments have no place in this public schema.
 * If a new technical concept is absent from the trusted catalogue, hold the
 * proposal until the concept is independently generalized and reviewed.
 */
function buildSharedKnowledge(input,catalog,assessment){
  const candidate=makeCandidate(input,catalog);
  const digest=digestCandidate(candidate);
  if(!assessment||assessment.trustedEvaluator!==true||
    assessment.candidateDigest!==digest||
    assessment.noPersonalData!==true||
    assessment.reidentificationRiskCleared!==true||
    assessment.catalogueDescriptionsCleared!==true||
    assessment.technicalScopeCleared!==true||
    assessment.rightsCleared!==true||
    assessment.noExecutableInstructions!==true)reject();
  // ID derives only from the generalized technical record, not from intake.
  return {id:"community."+digest,...candidate};
}
// Validate the entire already-published row before any consumer or new
// publication can use it. Self-membership here validates structure only;
// it is NOT an independent catalogue or anonymity attestation.
function validateSharedKnowledge(row,sources){
  if(!row||Object.getPrototypeOf(row)!==Object.prototype||Object.keys(row).sort().join(",")!=="dtcs,evidenceStatus,executionAuthorized,findingId,id,kind,referenceIds,resolutionId,schema,variantId")reject();
  if(!Array.isArray(row.referenceIds)||!row.referenceIds.length||!(sources instanceof Set)||row.referenceIds.some(x=>!sources.has(x)))reject();
  const input={kind:row.kind,variantId:row.variantId,dtcs:row.dtcs,findingId:row.findingId,resolutionId:row.resolutionId,referenceIds:row.referenceIds};
  const candidate=makeCandidate(input,{variantIds:new Set([row.variantId]),findingIds:new Set([row.findingId]),resolutionIds:new Set([row.resolutionId]),referenceIds:sources});
  if(!isDeepStrictEqual(row,{id:"community."+digestCandidate(candidate),...candidate}))reject();
  return row;
}
module.exports={makeCandidate,digestCandidate,buildSharedKnowledge,validateSharedKnowledge};
