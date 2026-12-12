"use strict";
// Private service only. A draft (including one produced by a local model)
// never authorizes publication. A separate independent reviewer signs the
// exact normalized proposal digest and generalized technical bundle.
const crypto=require('node:crypto');
const {validateProposal}=require('./contribution-flow.cjs');
const {technicalTemplate}=require('./catalogue-evaluator.cjs');
const {makeCandidate,digestCandidate}=require('./publication-privacy.cjs');
const {makeDefinition,definitionBundleDigest}=require('./community-definitions.cjs');
const {canonical}=require('./publication-engine.cjs');
const SHA=/^[a-f0-9]{64}$/;
const ATTESTATION='camarodiag-private-novel-review-v1';
const MAX_AGE=86400000;
const fail=code=>{throw Object.assign(Error(code),{code});};
const CHECKS=['independentEvidenceVerified','scopeEstablished','consistentWithReferences','noPersonalData','reidentificationRiskCleared',
 'catalogueDescriptionsCleared','rightsCleared','noExecutableInstructions','independentReview','notDuplicateOrAbusive'];
function exact(x,keys){if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).sort().join(',')!==keys.slice().sort().join(','))fail('invalid_novel_review');}
function verifyReview(packet,{publicKey,payloadDigest,bundleDigest,revision,now}){
 exact(packet,['statement','signature']);const s=packet.statement;
 exact(s,['schema','payloadDigest','bundleDigest','corpusRevision','issuedAt','expiresAt','risk',...CHECKS]);
 if(!Number.isSafeInteger(now)||now<=0||s.schema!==ATTESTATION||s.payloadDigest!==payloadDigest||s.bundleDigest!==bundleDigest||s.corpusRevision!==revision||s.risk!=='low'||
   CHECKS.some(k=>s[k]!==true)||!Number.isSafeInteger(s.issuedAt)||!Number.isSafeInteger(s.expiresAt)||s.issuedAt>now||
   s.expiresAt<=now||s.expiresAt-s.issuedAt>MAX_AGE||s.issuedAt<=0||typeof packet.signature!=='string')fail('invalid_novel_review');
 const signature=Buffer.from(packet.signature,'base64');
 if(signature.length!==64||signature.toString('base64')!==packet.signature||
    !crypto.verify(null,Buffer.from(canonical(s)),publicKey,signature))fail('invalid_novel_review');
}
function draftBundle(p,draft,catalog){
 exact(draft,['variantId','finding','resolution']);
 if(!p.dtcs.length||!p.referenceIds.length||!catalog.variantIds.has(draft.variantId)||p.referenceIds.some(x=>!catalog.referenceIds.has(x)))fail('invalid_novel_review');
 const common={variantId:draft.variantId,dtcs:p.dtcs,referenceIds:p.referenceIds};
 const definitions=[makeDefinition({kind:'finding',...common,text:draft.finding}),makeDefinition({kind:'resolution',...common,text:draft.resolution})];
 const mapping={kind:p.kind,variantId:draft.variantId,dtcs:p.dtcs,findingId:definitions[0].id,resolutionId:definitions[1].id,referenceIds:p.referenceIds};
 const candidate=makeCandidate(mapping,{...catalog,findingIds:new Set([mapping.findingId]),resolutionIds:new Set([mapping.resolutionId])});
 return {mapping,definitions,candidate,bundleDigest:definitionBundleDigest(candidate,definitions)};
}
function createNovelCommunityEvaluator({baseEvaluator,catalog,proposeDraft,readReview,reviewPublicKey,readCorpusRevision,checkPublication,checkDuplicate,clock=Date.now}){
 if(typeof baseEvaluator?.evaluate!=='function'||![proposeDraft,readReview,readCorpusRevision,checkPublication,checkDuplicate,clock].every(x=>typeof x==='function'))fail('invalid_novel_config');
 const publicKey=reviewPublicKey?.type==='public'?reviewPublicKey:crypto.createPublicKey(reviewPublicKey);
 if(publicKey.asymmetricKeyType!=='ed25519')fail('invalid_novel_config');
 const trusted=Object.fromEntries(['variantIds','findingIds','resolutionIds','referenceIds'].map(k=>{
  if(!(catalog?.[k] instanceof Set))fail('invalid_novel_config');return [k,new Set(catalog[k])];
 }));
 const hold=(payloadDigest)=>({payloadDigest,assessment:null});
 return Object.freeze({async evaluate({payload,payloadDigest}){
  const p=validateProposal(payload),hash=crypto.createHash('sha256').update(JSON.stringify(p)).digest('hex');
  if(!SHA.test(payloadDigest)||hash!==payloadDigest)fail('payload_changed');
  const base=await baseEvaluator.evaluate({payload:structuredClone(p),payloadDigest});
  // A known template that failed any check cannot escape through a novel route.
  if(!base||base.payloadDigest!==payloadDigest)return hold(payloadDigest);
  if(base.assessment!==null||base.templateMatched!==false)return base;
  if(!p.dtcs.length||!p.referenceIds.length)return hold(payloadDigest);
  try{
   const revision=await readCorpusRevision();if(!Number.isSafeInteger(revision)||revision<1)return hold(payloadDigest);
   // Both callbacks are inside the private service trust boundary. Never send
   // these private technical narratives to an external model or public log.
   const technical=technicalTemplate(p);
   const draft=await proposeDraft(structuredClone(technical));
   if(!draft)return hold(payloadDigest);
   const bundle=draftBundle(p,draft,trusted);
   const packet=await readReview({technical:structuredClone(technical),payloadDigest,bundleDigest:bundle.bundleDigest,
     corpusRevision:revision,candidate:structuredClone(bundle.candidate),definitions:structuredClone(bundle.definitions)});
   const now=clock();if(!Number.isSafeInteger(now)||now<=0)return hold(payloadDigest);
   verifyReview(packet,{publicKey,payloadDigest,bundleDigest:bundle.bundleDigest,revision,now});
   // Fresh review of public output only (no private narrative/hash/identity).
   const publicBundle={candidate:bundle.candidate,definitions:bundle.definitions,bundleDigest:bundle.bundleDigest};
   const pub=await checkPublication(structuredClone(publicBundle));
   if(!pub||pub.bundleDigest!==bundle.bundleDigest||!['noPersonalData','reidentificationRiskCleared','catalogueDescriptionsCleared','technicalScopeCleared','rightsCleared','noExecutableInstructions'].every(k=>pub[k]===true))return hold(payloadDigest);
   if(await checkDuplicate(structuredClone(publicBundle))!==false||await readCorpusRevision()!==revision)return hold(payloadDigest);
   verifyReview(packet,{publicKey,payloadDigest,bundleDigest:bundle.bundleDigest,revision,now:clock()});
   const publicationAssessment={candidateDigest:digestCandidate(bundle.candidate),trustedEvaluator:true,noPersonalData:true,
     reidentificationRiskCleared:true,catalogueDescriptionsCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true};
   const definitionAssessment={bundleDigest:bundle.bundleDigest,trustedEvaluator:true,noPersonalData:true,
     reidentificationRiskCleared:true,technicalScopeCleared:true,rightsCleared:true,noExecutableInstructions:true,independentReview:true};
   return {payloadDigest,assessment:{trustedEvaluator:true,risk:'low',uncertain:false,conflict:false,scopeEstablished:true,
    evidenceCorroborated:true,consistentWithReferences:true,privacyCleared:true,rightsCleared:true,noExecutableInstructions:true,notDuplicateOrAbusive:true},
    mapping:bundle.mapping,definitions:bundle.definitions,publicationAssessment,definitionAssessment};
  }catch{return hold(payloadDigest);}
 }});
}
// A deterministic, bounded alternative to a local draft model. Independently
// reviewed aliases map to generalized bilingual descriptions. New combinations
// of known concepts need not be exact known repair templates; unknown language
// stays in private review rather than copying the user's text.
function createTerminologyDraftProvider({concepts,resolveVariant}){
 if(!Array.isArray(concepts)||concepts.length>10000||typeof resolveVariant!=='function')fail('invalid_novel_config');
 const aliases={finding:new Map(),resolution:new Map()};
 const normalize=s=>s.normalize('NFC').trim().toLowerCase().replace(/\s+/g,' ');
 for(const c of concepts){
  exact(c,['kind','aliases','text']);
  if(!['finding','resolution'].includes(c.kind)||!Array.isArray(c.aliases)||!c.aliases.length||c.aliases.length>32)fail('invalid_novel_config');
  // Validate labels through the same structural constructor, with dummy public
  // technical scope solely for validation; never output that dummy scope.
  const text=makeDefinition({kind:c.kind,variantId:'variant.'+'0'.repeat(64),dtcs:['P0000'],referenceIds:['fixture'],text:c.text}).text;
  for(const a of c.aliases){
   if(typeof a!=='string'||!a.trim()||a.length>1000||/[\p{C}]/u.test(a)||aliases[c.kind].has(normalize(a)))fail('invalid_novel_config');
   aliases[c.kind].set(normalize(a),text);
  }
 }
 return async technical=>{
  const finding=aliases.finding.get(normalize(technical.observation)),resolution=aliases.resolution.get(normalize(technical.resolution));
  if(!finding||!resolution)return null;
  const variantId=await resolveVariant(structuredClone(technical.vehicle),[...technical.referenceIds]);
  if(typeof variantId!=='string')return null;
  return {variantId,finding:structuredClone(finding),resolution:structuredClone(resolution)};
 };
}
module.exports={createNovelCommunityEvaluator,createTerminologyDraftProvider,ATTESTATION};
