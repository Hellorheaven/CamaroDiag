"use strict";
// Immutable generalized definitions. No intake text, proposal hash, identity,
// timestamp, telemetry or instructions may be copied into these records.
// Structural validation is not an anonymity or technical attestation.
const {digest}=require('./ecu-reference.cjs');
const {isDeepStrictEqual}=require('node:util');
const {makeCandidate,digestCandidate}=require('./publication-privacy.cjs');
const SCHEMA='camarodiag-community-definition-v1';
const ID=/^[a-z0-9][a-z0-9.-]{0,159}$/;
const VARIANT=/^variant\.[a-f0-9]{64}$/;
const DTC=/^[PBCU][0-3][0-9A-F]{3}$/;
const PRIVATE=/\b[A-HJ-NPR-Z0-9]{17}\b|@|https?:\/\/|(?:[0-9A-F]{2}[:-]){5}[0-9A-F]{2}|\b(?:[0-9]{6,}|[0-9a-f]{24,})\b|[\p{C}\p{Zl}\p{Zp}]/iu;
const OPERATION=/\b(?:flash|flasher|reprogrammer|reprogram|bypass|contourner|effacer|erase|write|ecrire|activer|activate|desactiver|deactivate|disable|neutraliser)\b/i;
const FLAGS=['trustedEvaluator','noPersonalData','reidentificationRiskCleared','technicalScopeCleared','rightsCleared','noExecutableInstructions','independentReview'];
const fail=code=>{throw Object.assign(Error(code),{code});};
function exact(x,keys){if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).sort().join(',')!==keys.slice().sort().join(','))fail('invalid_community_definition');}
function list(x,pattern,min){if(!Array.isArray(x)||x.length<min||x.length>8||x.some(v=>typeof v!=='string'||!pattern.test(v)||/\b[A-HJ-NPR-Z0-9]{17}\b/i.test(v))||!isDeepStrictEqual(x,[...new Set(x)].sort()))fail('invalid_community_definition');return [...x];}
function label(s){
 // Declarative summaries only. Independent review must still evaluate names,
 // rare combinations, contextual leakage and prohibited technical content.
 if(typeof s!=='string'||s.length<3||s.length>240||s!==s.trim()||s!==s.normalize('NFC')||PRIVATE.test(s)||
    OPERATION.test(s.normalize('NFD').replace(/\p{M}/gu,''))||/\b0x[0-9a-f]+\b/i.test(s))fail('invalid_community_definition');
 return s;
}
function makeDefinition(input){
 exact(input,['kind','variantId','dtcs','referenceIds','text']);
 if(!['finding','resolution'].includes(input.kind)||typeof input.variantId!=='string'||!VARIANT.test(input.variantId))fail('invalid_community_definition');
 exact(input.text,['fr','en']);
 const row={schema:SCHEMA,kind:input.kind,variantId:input.variantId,dtcs:list(input.dtcs,DTC,1),
  referenceIds:list(input.referenceIds,ID,1),text:{fr:label(input.text.fr),en:label(input.text.en)},executionAuthorized:false};
 return {id:row.kind+'.'+digest(row),...row};
}
function validateDefinition(row){
 exact(row,['id','schema','kind','variantId','dtcs','referenceIds','text','executionAuthorized']);
 const expected=makeDefinition({kind:row.kind,variantId:row.variantId,dtcs:row.dtcs,referenceIds:row.referenceIds,text:row.text});
 if(!isDeepStrictEqual(row,expected))fail('invalid_community_definition');
 return expected;
}
function validateDefinitionsForCandidate(candidate,definitions){
 if(!Array.isArray(definitions)||definitions.length!==2)fail('invalid_community_definition');
 const rows=definitions.map(validateDefinition);
 if(rows[0].kind!=='finding'||rows[1].kind!=='resolution'||rows[0].id!==candidate.findingId||rows[1].id!==candidate.resolutionId||
    rows.some(r=>r.variantId!==candidate.variantId||!isDeepStrictEqual(r.dtcs,candidate.dtcs)||!isDeepStrictEqual(r.referenceIds,candidate.referenceIds)))fail('invalid_community_definition');
 return rows;
}
function definitionBundleDigest(candidate,definitions){
 return digest({candidateDigest:digestCandidate(candidate),definitions:validateDefinitionsForCandidate(candidate,definitions)});
}
function validateDefinitionPatch(candidate,definitions,assessment){
 const rows=validateDefinitionsForCandidate(candidate,definitions);
 exact(assessment,['bundleDigest',...FLAGS]);
 if(assessment.bundleDigest!==definitionBundleDigest(candidate,rows)||FLAGS.some(k=>assessment[k]!==true))fail('definition_review_required');
 return rows;
}
function variantIds(corpus){
 const result=new Set();
 // Do not synthesize a legacy scope at consumption time: its signed
 // standardized variant must exist in the actual distributed corpus.
 for(const e of corpus.entries??[])for(const v of e.diagnostic_v2?.applicability?.variants??[]){
  if(v.scope_status==='documented_scope'&&v.make&&v.model&&Number.isInteger(v.model_year?.from)&&Number.isInteger(v.model_year?.to))result.add('variant.'+digest(v));
 }
 return result;
}
function validateCommunityDefinitions(corpus){
 const defs=Object.hasOwn(corpus,'community_definitions')?corpus.community_definitions:[];
 if(!Array.isArray(defs)||defs.length>20000)fail('invalid_community_definition');
 const byId=new Map(),variants=defs.length?variantIds(corpus):new Set(),sources=new Set((corpus.sources??[]).map(s=>s.id));
 for(const raw of defs){
  const row=validateDefinition(raw);
  if(byId.has(row.id)||!variants.has(row.variantId)||row.referenceIds.some(id=>!sources.has(id)))fail('invalid_community_definition');
  byId.set(row.id,row);
 }
 const used=new Set();
 for(const row of corpus.community_entries??[]){
  const f=byId.get(row.findingId),r=byId.get(row.resolutionId);
  if(!f&&!r){
   // Reserve content-addressed definition IDs for rows that actually carry
   // both definitions. Old opaque catalogue IDs remain unresolved.
   if(/^finding\.[a-f0-9]{64}$/.test(row.findingId)||/^resolution\.[a-f0-9]{64}$/.test(row.resolutionId))fail('invalid_community_definition');
   continue;
  }
  if(!f||!r)fail('invalid_community_definition');
  const candidate=makeCandidate({kind:row.kind,variantId:row.variantId,dtcs:row.dtcs,findingId:row.findingId,resolutionId:row.resolutionId,referenceIds:row.referenceIds},
   {variantIds:variants,findingIds:new Set([f.id]),resolutionIds:new Set([r.id]),referenceIds:sources});
  validateDefinitionsForCandidate(candidate,[f,r]);used.add(f.id);used.add(r.id);
 }
 if(used.size!==byId.size)fail('invalid_community_definition');
 return byId;
}
module.exports={makeDefinition,validateDefinition,validateDefinitionsForCandidate,definitionBundleDigest,validateDefinitionPatch,validateCommunityDefinitions,variantIds};
