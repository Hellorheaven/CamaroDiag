"use strict";
// Server-only reference construction. Raw captures remain private/local.
const {createHash}=require('node:crypto');
const SCHEMA='camarodiag-ecu-reference-v1';
const TYPES=new Set(['firmware','calibration','calibration_definition','diagnostic_definition','memory_layout']);
const FORMATS=new Set(['bin','intel_hex','srecord','a2l','odx','cdf','xdf','other']);
const ORIGINS=new Set(['manufacturer','open_licensed','community_observation','unknown']);
const ID=/^[A-Za-z0-9][A-Za-z0-9 ._+/-]{0,95}$/;
const VIN=/\b[A-HJ-NPR-Z0-9]{17}\b/i;
const SHA=/^[a-f0-9]{64}$/;
function fail(code){throw Object.assign(Error(code),{code});}
function exact(value,keys){if(!value||typeof value!=='object'||Array.isArray(value)||Object.getPrototypeOf(value)!==Object.prototype||Object.keys(value).sort().join(',')!==keys.slice().sort().join(','))fail('invalid_reference_shape');}
function technical(value,nullable=false){if(value===null&&nullable)return null;if(typeof value!=='string'||!ID.test(value)||VIN.test(value))fail('invalid_technical_identifier');return value;}
function canonical(x){if(x===null||typeof x==='string'||typeof x==='boolean'||typeof x==='number'&&Number.isFinite(x))return JSON.stringify(x);if(Array.isArray(x))return '['+x.map(canonical).join(',')+']';if(x&&typeof x==='object'&&Object.getPrototypeOf(x)===Object.prototype)return '{'+Object.keys(x).sort().map(k=>JSON.stringify(k)+':'+canonical(x[k])).join(',')+'}';fail('invalid_reference_shape');}
const digest=x=>createHash('sha256').update(canonical(x)).digest('hex');
function sortedIds(values,max){if(!Array.isArray(values)||values.length>max)fail('invalid_reference_shape');return [...new Set(values.map(v=>technical(v)))].sort();}
// Do not accept client assurances, raw file fingerprints, filenames, URLs,
// serial numbers, VINs, keys, EEPROM contents or diagnostic session metadata.
function makeCandidate(input){
  exact(input,['kind','format','controller','software','variantIds','sourceIds','origin']);
  if(!TYPES.has(input.kind)||!FORMATS.has(input.format)||!ORIGINS.has(input.origin))fail('invalid_reference_type');
  exact(input.controller,['manufacturer','family','module','hardwarePartNumber']);
  exact(input.software,['softwareId','osId','calibrations']);
  const c=input.controller,s=input.software;
  if(!Array.isArray(s.calibrations)||s.calibrations.length>64)fail('invalid_calibrations');
  const calibrations=s.calibrations.map(row=>{exact(row,['calId','cvn']);if(row.cvn!==null&&(typeof row.cvn!=='string'||! /^[0-9A-Fa-f]{8}$/.test(row.cvn)))fail('invalid_cvn');return {calId:technical(row.calId),cvn:row.cvn?.toUpperCase()??null};}).sort((a,b)=>canonical(a).localeCompare(canonical(b),'en'));
  if(new Set(calibrations.map(x=>x.calId)).size!==calibrations.length)fail('duplicate_calibration_id');
  const candidate={schema:SCHEMA,kind:input.kind,format:input.format,controller:{manufacturer:technical(c.manufacturer),family:technical(c.family),module:technical(c.module),hardwarePartNumber:technical(c.hardwarePartNumber,true)},software:{softwareId:technical(s.softwareId,true),osId:technical(s.osId,true),calibrations},variantIds:sortedIds(input.variantIds,128),sourceIds:sortedIds(input.sourceIds,128),origin:input.origin,executionAuthorized:false};
  if(!candidate.software.softwareId&&!candidate.software.osId&&!calibrations.length)fail('missing_software_identity');
  if(!candidate.sourceIds.length)fail('missing_source');return candidate;
}
// This review MUST originate from an independent server evaluator. It checks
// that identifiers are shared technical references, not unique unit identifiers,
// that source IDs resolve, and that no rare combination identifies a person.
function buildReference(input,assessment){const candidate=makeCandidate(input);const hash=digest(candidate);
  if(!assessment||assessment.trustedEvaluator!==true||assessment.candidateDigest!==hash||assessment.privacyCleared!==true||assessment.reidentificationCleared!==true||assessment.technicalIdentityCleared!==true||assessment.sourcesCleared!==true||assessment.rightsCleared!==true)fail('reference_review_required');
  return {id:'ecu-ref.'+hash,...candidate};
}
function identity(ref){return {kind:ref.kind,controller:ref.controller,software:ref.software};}
// A partial identity is not proof of an exact firmware match. CAL ID/CVN are
// paired; a shared HW/OS or same file size alone is never a compatibility claim.
function complete(ref){return !!(ref.controller.hardwarePartNumber&&ref.software.softwareId&&ref.software.osId&&ref.software.calibrations.length&&ref.software.calibrations.every(x=>x.cvn!==null));}
function lookup(candidate,refs){if(!Array.isArray(refs))fail('invalid_catalogue');const c=makeCandidate(candidate);const relevant=refs.filter(r=>r?.schema===SCHEMA&&r.executionAuthorized===false&&r.kind===c.kind&&r.controller?.manufacturer===c.controller.manufacturer&&r.controller?.family===c.controller.family&&r.controller?.module===c.controller.module);const matches=relevant.filter(r=>complete(c)&&complete(r)&&digest(identity(c))===digest(identity(r)));return {status:matches.length?'known_identity':complete(c)?'unknown_identity':'incomplete_identity',referenceIds:matches.map(r=>r.id).sort(),relatedIds:relevant.map(r=>r.id).sort(),binaryIdentical:false,flashAuthorized:false};}
// Local-only routing decision. Never send a complete dump, EEPROM, NVRAM,
// unclassified regions, or their fingerprints to the shared repository.
function capturePolicy({kind,completeness,format}){if(!TYPES.has(kind)||!['complete','partial','unknown'].includes(completeness)||!FORMATS.has(format))fail('invalid_capture');return {localBackupAllowed:true,uploadRawAllowed:false,metadataReviewRequired:true,artifactReviewRequired:true,flashAuthorized:false};}
// Separate gate for an independently reviewed, redistributable artifact. Not an
// upload API: actual artifact storage, access and atomic linking are future work.
function artifactEligibility(descriptor,assessment){exact(descriptor,['kind','format','sha256','sizeBytes','origin','regionClass']);if(!TYPES.has(descriptor.kind)||!FORMATS.has(descriptor.format)||!SHA.test(descriptor.sha256)||!Number.isSafeInteger(descriptor.sizeBytes)||descriptor.sizeBytes<1||descriptor.sizeBytes>2*1024*1024*1024||!['manufacturer','open_licensed'].includes(descriptor.origin)||!['generic_program','generic_calibration','technical_definition'].includes(descriptor.regionClass))fail('artifact_not_eligible');if(!assessment||assessment.trustedEvaluator!==true||assessment.artifactDigest!==digest(descriptor)||assessment.bytesInspected!==true||assessment.noPersonalData!==true||assessment.noSecrets!==true||assessment.reidentificationCleared!==true||assessment.redistributionAuthorized!==true||assessment.provenanceCleared!==true)fail('artifact_review_required');return {eligible:true,executionAuthorized:false,storageImplemented:false};}
module.exports={SCHEMA,digest,makeCandidate,buildReference,lookup,capturePolicy,artifactEligibility};
