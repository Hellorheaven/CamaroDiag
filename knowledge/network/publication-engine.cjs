"use strict";
const {createHash}=require('node:crypto');
const {isDeepStrictEqual}=require('node:util');
const {buildSharedKnowledge,validateSharedKnowledge}=require('./publication-privacy.cjs');
const {validateDefinitionPatch,validateCommunityDefinitions}=require('./community-definitions.cjs');
const {validateReferences,mergeReference}=require('./ecu-reference-integration.cjs');
const {normalize}=require('./diagnostic-standard.cjs');
const {validateAssets,mergeAsset}=require('./ecu-asset-library.cjs');
const {validateLayouts,mergeLayout}=require('./ecu-comparison-layout.cjs');
const {validateTablePairs,mergeTablePair,mergeTablePairExtension}=require('./ecu-table-comparison.cjs');
const ID=/^[a-z0-9][a-z0-9.-]{0,159}$/;
// Published legacy IDs include uppercase and spaces. Preserve them verbatim.
const LEGACY_ID=/^[A-Za-z0-9][A-Za-z0-9 ._-]{0,159}$/;
function fail(code){throw Object.assign(new Error(code),{code});}
function canonical(x){
  if(x===null||typeof x==='string'||typeof x==='boolean'||(typeof x==='number'&&Number.isFinite(x)))return JSON.stringify(x);
  if(Array.isArray(x))return '['+x.map(canonical).join(',')+']';
  if(x&&typeof x==='object'&&Object.getPrototypeOf(x)===Object.prototype)return '{'+Object.keys(x).sort().map(k=>JSON.stringify(k)+':'+canonical(x[k])).join(',')+'}';
  fail('invalid_json');
}
const digest=x=>createHash('sha256').update(canonical(x)).digest('hex');
function index(rows){if(!Array.isArray(rows))fail('invalid_corpus');const m=new Map();for(const r of rows){if(!r||typeof r.id!=='string'||!LEGACY_ID.test(r.id)||m.has(r.id))fail('invalid_corpus');m.set(r.id,r);}return m;}
// The structured record is a deterministic projection, never an independent
// client-editable source of truth. Normalize reviewed patches before comparison
// so exact retries are idempotent even when the submitted patch is legacy-shaped.
function normalizedRecord(record,sources){
  const {diagnostic_v2,...original}=record;
  let normalized;try{normalized=normalize(original,sources);}catch{fail('invalid_normalization');}
  if(diagnostic_v2!==undefined&&!isDeepStrictEqual(diagnostic_v2,normalized))fail('invalid_normalization');
  return {...original,diagnostic_v2:normalized};
}
function validate(c){if(!c||c.schema!=='camarodiag-knowledge-seed-v1'||!Number.isSafeInteger(c.revision)||c.revision<1)fail('invalid_corpus');const sources=index(c.sources);for(const r of index(c.entries).values()){if(r.execution_authorized!==false)fail('invalid_corpus');const ids=r.source_ids??r.references?.map(x=>x.source_id);if(!Array.isArray(ids)||!ids.length||ids.some(x=>!sources.has(x)))fail('missing_source');if(Object.hasOwn(r,'diagnostic_v2'))normalizedRecord(r,sources);}const community=c.community_entries??[];if(!Array.isArray(community)||community.length>10000)fail('invalid_community');const sourceIds=new Set(sources.keys());for(const r of index(community).values()){try{validateSharedKnowledge(r,sourceIds);}catch{fail('invalid_community');}}validateCommunityDefinitions(c);validateReferences(c);validateAssets(c);validateLayouts(c);validateTablePairs(c);return c;}
// All changes are technical records only. Job/account metadata is never copied.
// A document correction must carry the digest of the exact prior row; a stale
// edit is held for review, not silently merged. Community records are immutable.
function applyReviewedChange(corpus,change){
  validate(corpus);let next=structuredClone(corpus);
  if(change.kind==='community'){
    const r=buildSharedKnowledge(change.input,change.catalog,change.assessment);
    if(r.referenceIds.some(x=>!corpus.sources.some(s=>s.id===x)))fail('missing_source');
    const rows=next.community_entries??[];const old=index(rows).get(r.id);
    if(old&&!isDeepStrictEqual(old,r))fail('record_conflict');
    // Compare against the current verified corpus on every CAS attempt. An
    // earlier evaluator snapshot cannot rule out a concurrent publication.
    const {id,...candidate}=r;
    const incomingDefinitions=Object.hasOwn(change,'definitions')||Object.hasOwn(change,'definitionAssessment')
      ?validateDefinitionPatch(candidate,change.definitions,change.definitionAssessment):[];
    if(!old){
      const existingDefinitions=index(next.community_definitions??[]);
      const incomingById=index(incomingDefinitions);
      const sameConcept=(a,b)=>{
        if(a===b)return true;
        const left=existingDefinitions.get(a),right=incomingById.get(b);
        return !!left&&!!right&&left.kind===right.kind&&isDeepStrictEqual(left.text,right.text);
      };
      for(const row of rows){
        if(row.kind!==r.kind||row.variantId!==r.variantId||!isDeepStrictEqual(row.dtcs,r.dtcs)||
           !sameConcept(row.findingId,r.findingId))continue;
        if(!sameConcept(row.resolutionId,r.resolutionId))continue;
        // Already integrated when no new reference is supplied. New references
        // require explicit reconciliation; never drop them or create a second
        // apparent independent observation solely from a reference difference.
        if(r.referenceIds.every(ref=>row.referenceIds.includes(ref)))return {changed:false,corpus};
        fail('community_reference_reconciliation_required');
      }
    }
    let changed=!old;
    if(Object.hasOwn(change,'definitions')||Object.hasOwn(change,'definitionAssessment')){
      const definitions=incomingDefinitions;
      const byId=index(next.community_definitions??[]);
      for(const row of definitions){
        const prior=byId.get(row.id);
        if(prior&&!isDeepStrictEqual(prior,row))fail('record_conflict');
        if(!prior){byId.set(row.id,row);changed=true;}
      }
      next.community_definitions=[...byId.values()].sort((a,b)=>a.id.localeCompare(b.id));
    }
    if(!changed)return {changed:false,corpus};
    if(!old)next.community_entries=[...rows,r].sort((a,b)=>a.id.localeCompare(b.id));
  }else if(change.kind==='ecu_reference'){
    const result=mergeReference(next,change);if(!result.changed)return {changed:false,corpus};next=result.corpus;
  }else if(change.kind==='ecu_artifact'){
    const result=mergeAsset(next,change);if(!result.changed)return {changed:false,corpus};next=result.corpus;
  }else if(change.kind==='ecu_comparison_layout'){
    const result=mergeLayout(next,change);if(!result.changed)return {changed:false,corpus};next=result.corpus;
  }else if(change.kind==='ecu_table_pair'){
    const result=mergeTablePair(next,change);if(!result.changed)return {changed:false,corpus};next=result.corpus;
  }else if(change.kind==='ecu_table_pair_extension'){
    const result=mergeTablePairExtension(next,change);if(!result.changed)return {changed:false,corpus};next=result.corpus;
  }else if(change.kind==='documentary'){
    const {entries,sources,assessment}=change;
    if(!Array.isArray(entries)||!Array.isArray(sources)||!entries.length||entries.length>500||sources.length>500)fail('invalid_patch');
    if(!assessment||assessment.trustedEvaluator!==true||assessment.privacyCleared!==true||assessment.rightsCleared!==true||assessment.scopeCleared!==true||assessment.noExecutableInstructions!==true||assessment.patchDigest!==digest({entries,sources}))fail('review_required');
    let changed=false;
    for(const [table,patch] of [['sources',sources],['entries',entries]]){
      const rows=index(next[table]);const seen=new Set();
      for(const op of patch){if(!op||Object.keys(op).sort().join(',')!=='expectedDigest,record'||!op.record||typeof op.record.id!=='string'||!LEGACY_ID.test(op.record.id)||seen.has(op.record.id))fail('invalid_patch');const r=table==='entries'?normalizedRecord(op.record,index(next.sources)):op.record;seen.add(r.id);const old=rows.get(r.id);
        if(!old&&!ID.test(r.id))fail('invalid_new_id');
        if(old&&digest(old)===digest(r))continue;
        if((old?digest(old):null)!==op.expectedDigest)fail('record_conflict');
        if(table==='entries'&&(r.execution_authorized!==false||r.id.startsWith('community.')))fail('invalid_patch');
        rows.set(r.id,structuredClone(r));changed=true;
      }
      next[table]=[...rows.values()];
    }
    if(!changed)return {changed:false,corpus};
  }else fail('invalid_patch');
  if(corpus.revision>=Number.MAX_SAFE_INTEGER)fail('revision_overflow');
  next.revision=corpus.revision+1;validate(next);return {changed:true,corpus:next};
}
// store.withPublication must hold a durable exclusive lock and recheck admission
// for the job. Git CAS independently protects against external/manual publishers.
// On lost HTTP acknowledgement, re-read head and reapply: exact rows are no-ops.
async function publishJob(jobId,{store,repository,codec,maxAttempts=5}){
  if(!Number.isInteger(maxAttempts)||maxAttempts<1||maxAttempts>10)fail('invalid_attempts');
  return store.withPublication(jobId,async job=>{
    for(let i=0;i<maxAttempts;i++){
      const head=await repository.readHead();const current=await codec.open(head.files);
      if(current.corpus.revision!==current.manifest.corpus_revision)fail('revision_mismatch');
      const result=applyReviewedChange(current.corpus,job.change);
      await store.assertPublicationAllowed(job);
      if(!result.changed)return {status:'already_integrated',sequence:current.manifest.sequence,head:head.sha};
      const files=await codec.seal(result.corpus,current.manifest);
      const verified=await codec.open(files);
      if(digest(verified.corpus)!==digest(result.corpus)||verified.manifest.sequence!==current.manifest.sequence+1)fail('package_verification_failed');
      await store.assertPublicationAllowed(job);
      try{const commit=await repository.publishCAS(head.sha,files);if(commit)return {status:'published',sequence:verified.manifest.sequence,head:commit};}
      catch(e){if(e.code!=='ambiguous_publish')throw e;}
    }
    fail('publication_retry_required');
  });
}
module.exports={canonical,digest,validate,applyReviewedChange,publishJob};
