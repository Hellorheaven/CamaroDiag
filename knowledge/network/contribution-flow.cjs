"use strict";
const {createHash}=require("node:crypto");
const {LEVEL,decideContribution}=require("./validation-policy.cjs");
const {participationAllowed}=require("./participation-policy.cjs");
const {SCHEMA:TABLE_SCHEMA,validateTableReviewRequest}=require('./table-review-request.cjs');
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const DTC=/^[PBCU][0-3][0-9A-F]{3}$/;
const ID=/^[a-z0-9][a-z0-9.-]{0,159}$/;
const KINDS=new Set(["diagnostic_observation","documentary_correction","usability_improvement","repair_confirmed","technical_improvement"]);
const SUSPECT=/\b[A-HJ-NPR-Z0-9]{17}\b|\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b|https?:\/\/|(?:[0-9A-F]{2}[:-]){5}[0-9A-F]{2}|\b(?:bearer|password|token|secret)\s*[:=]/i;
function fail(code){const e=new Error(code);e.code=code;throw e;}
function exactObject(v,keys){
  if(!v||typeof v!=="object"||Array.isArray(v)||Object.keys(v).sort().join(",")!==keys.slice().sort().join(","))
    fail("invalid_payload");
}
function text(v,max,optional=false){
  if(typeof v!=="string"||v.length>max||(!optional&&!v.trim())||/[\u0000-\u001f\u007f]/.test(v)||SUSPECT.test(v))fail("invalid_or_private_text");
  return v.trim();
}
function strings(v,pattern,max){
  if(!Array.isArray(v)||v.length>max||v.some(x=>typeof x!=="string"||!pattern.test(x)))fail("invalid_list");
  return [...new Set(v)].sort();
}
function validateProposal(p){
  if(p?.schema===TABLE_SCHEMA)return validateTableReviewRequest(p);
  exactObject(p,["schema","requestId","kind","userConfirmed","vehicle","dtcs","referenceIds","observation","resolution"]);
  if(p.schema!=="camarodiag-contribution-v2"||typeof p.requestId!=="string"||!UUID.test(p.requestId)||
      !KINDS.has(p.kind)||p.userConfirmed!==true)fail("invalid_confirmation");
  exactObject(p.vehicle,["make","model","year","engine","market","module"]);
  const v=p.vehicle;
  if(!Number.isSafeInteger(v.year)||v.year<1886||v.year>2100)fail("invalid_year");
  return {schema:p.schema,requestId:p.requestId,kind:p.kind,userConfirmed:true,
    vehicle:{make:text(v.make,60),model:text(v.model,80),year:v.year,engine:text(v.engine,80),market:text(v.market,60),module:text(v.module,60,true)},
    dtcs:strings(p.dtcs,DTC,8),referenceIds:strings(p.referenceIds,ID,8),
    observation:text(p.observation,600),resolution:text(p.resolution,1000)};
}
function actorAllowed(actor){
  return actor&&typeof actor.subject==="string"&&!!actor.subject&&actor.verified===true&&actor.enabled===true&&actor.entitled===true;
}
/**
 * Server-side adapter contract: authenticated actor from the real session,
 * never a client-provided actor. Store is private, not GitHub or Firestore.
 * acceptOnce MUST be transactional: unique (subject,requestId), compare digest,
 * rate limit, persist pending validation and queue independent evaluation.
 * Admission MUST atomically compare the current enabled participation revision.
 * A timeout may be retried using the same requestId without duplicate records.
 */
async function submitProposal(input,actor,store,now,{assertTableTarget}={}){
  if(!actorAllowed(actor))fail("not_authorized");
  const participation=await store.readParticipation(actor.subject);
  if(!participationAllowed(participation,actor.subject))fail("participation_disabled");
  const payload=validateProposal(input);
  const digest=createHash("sha256").update(JSON.stringify(payload)).digest("hex");
  let tableBaseline=null;
  if(payload.schema===TABLE_SCHEMA){
    // A lost acknowledgement must not require the original catalogue
    // target to remain available. This read is account/consent gated and
    // cannot create a record, modify the baseline, or resume a withdrawal.
    const lookup=typeof store.findAcceptedRequest==='function'?()=>store.findAcceptedRequest({
      subject:actor.subject,requestId:payload.requestId,digest,expectedParticipationRevision:participation.revision}):async()=>null;
    const existing=await lookup();if(existing)return existing;
    try{
      if(typeof assertTableTarget!=='function')fail('table_review_unavailable');
      tableBaseline=(await assertTableTarget(payload))??null;
    }catch(e){
      // A concurrent identical request may have been admitted while the
      // external catalogue check failed. Recheck only the same UUID/digest.
      const concurrent=await lookup();if(concurrent)return concurrent;
      throw e;
    }
  }
  return store.acceptOnce({subject:actor.subject,requestId:payload.requestId,digest,payload,
    createdAt:now,status:"pending_validation",dailyLimit:20,expectedParticipationRevision:participation.revision,
    ...(payload.schema===TABLE_SCHEMA?{tableBaseline}:{})});
}
/**
 * Only a server worker may invoke this with its independently obtained
 * assessment; model/client claims must never be treated as trusted flags.
 * Store MUST perform CAS against the exact payload digest/revision. Accepted
 * records atomically queue a private publication job, not a public upload.
 * Store MUST atomically recheck participation is enabled at the original revision
 * for publication admission; the publisher repeats this check before release.
 * Publisher independently checks status, confidentiality, scope and signature.
 */
async function finalizeEvaluation(record,assessment,store){
  if(record?.status!=="pending_validation"||!Number.isSafeInteger(record.revision)||record.revision<1||
      typeof record.id!=="string"||!UUID.test(record.id)||!record.payload)fail("invalid_record");
  const payload=validateProposal(record.payload);
  const digest=createHash("sha256").update(JSON.stringify(payload)).digest("hex");
  if(record.digest!==digest)fail("payload_changed");
  if(typeof record.subject!=="string"||!Number.isSafeInteger(record.participationRevision)||record.participationRevision<1)fail("invalid_record");
  const participation=await store.readParticipation(record.subject);
  const authorized=participationAllowed(participation,record.subject)&&participation.revision===record.participationRevision;
  const decision=decideContribution(payload,assessment,authorized);
  return store.transitionEvaluation({id:record.id,expectedRevision:record.revision,
    expectedDigest:record.digest,expectedParticipationRevision:record.participationRevision,decision,queuePublication:decision.decision===LEVEL.ACCEPT});
}
module.exports={validateProposal,submitProposal,finalizeEvaluation};
