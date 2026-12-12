"use strict";
// Server-side decision policy; not a deployed service. A client/LLM cannot
// supply the trusted assessment. Its adapter must derive it independently.
// Auto-accepted contributions are community evidence, never ECU authority.
const LEVEL=Object.freeze({
  ACCEPT:"auto_accepted", REVIEW:"approval_required", REJECT:"rejected"
});
const {SCHEMA:TABLE_SCHEMA,KIND:TABLE_KIND}=require('./table-review-request.cjs');
const SAFE_KINDS=new Set(["diagnostic_observation","documentary_correction","usability_improvement","repair_confirmed","technical_improvement"]);
const RISK=new Set(["ecu_write","calibration","actuation","security","immobilizer",
  "emissions","braking","airbag","steering","high_voltage","odometer","safety_critical","unknown"]);
const requiredChecks=[
  "scopeEstablished","evidenceCorroborated","consistentWithReferences",
  "privacyCleared","rightsCleared","noExecutableInstructions","notDuplicateOrAbusive"
];
function decideContribution(proposal,assessment,participationAuthorized=false) {
  const result=(decision,reason,reviewRoute=null)=>Object.freeze({decision,reason,reviewRoute,
    userApprovalCanResolve:decision===LEVEL.REVIEW&&reviewRoute==='technical',
    evidenceStatus:"community_observation",executionAuthorized:false});
  if(!proposal||participationAuthorized!==true||proposal.userConfirmed!==true)
    return result(LEVEL.REJECT,"consent_or_confirmation_missing");
  if(proposal.schema===TABLE_SCHEMA&&proposal.kind===TABLE_KIND)
    return result(LEVEL.REVIEW,'documentary_table_review_required','documentary_table_review');
  if(proposal.schema!=="camarodiag-contribution-v2"||
      !["diagnostic_observation","documentary_correction","usability_improvement","repair_confirmed","technical_improvement"].includes(proposal.kind))
    return result(LEVEL.REJECT,"invalid_contract");
  // No confidence number or client assertion can bypass independently checked facts.
  if(!assessment||assessment.trustedEvaluator!==true||
      typeof assessment.risk!=="string")
    return result(LEVEL.REVIEW,"assessment_missing","independent_assessment");
  if(assessment.privacyViolation===true||assessment.rightsViolation===true||
      assessment.abusive===true)
    return result(LEVEL.REJECT,"prohibited_content");
  // Approval cannot waive privacy, rights or publication integrity. These
  // checks must be independently completed before technical review is offered.
  if(assessment.privacyCleared!==true||assessment.publicationMappingUnverified===true)
    return result(LEVEL.REVIEW,"privacy_or_mapping_unresolved","privacy_remediation");
  if(assessment.rightsCleared!==true)
    return result(LEVEL.REVIEW,"rights_unresolved","rights_review");
  if(assessment.noExecutableInstructions!==true||assessment.notDuplicateOrAbusive!==true)
    return result(LEVEL.REVIEW,"publication_integrity_unresolved","independent_assessment");
  if(RISK.has(assessment.risk)||assessment.risk!=="low"||!SAFE_KINDS.has(proposal.kind))
    return result(LEVEL.REVIEW,"sensitive_or_unclassified","independent_assessment");
  // A contradictory body of evidence needs an independent reconciliation;
  // the submitter's repeated confirmation cannot settle a competing finding.
  if(assessment.conflict!==false)
    return result(LEVEL.REVIEW,"conflicting_or_unverified_evidence","independent_assessment");
  if(assessment.uncertain!==false)
    return result(LEVEL.REVIEW,"uncertain_or_conflicting","technical");
  const missing=requiredChecks.find(k=>assessment[k]!==true);
  if(missing)return result(LEVEL.REVIEW,"missing_"+missing,"technical");
  return result(LEVEL.ACCEPT,"corroborated_low_risk");
}
module.exports={LEVEL,decideContribution};
