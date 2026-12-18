"use strict";
const c=require('node:crypto');
const {digest,applyReviewedChange}=require('./publication-engine.cjs');
const {makeRecords}=require('./ecu-asset-library.cjs');
const {buildSharedKnowledge}=require('./publication-privacy.cjs');
const {validateDefinitionPatch}=require('./community-definitions.cjs');
const {verifyLayoutChange}=require('./ecu-comparison-layout.cjs');
const {verifyTablePairChange,verifyTablePairExtension}=require('./ecu-table-comparison.cjs');
const {verifyReferenceChange}=require('./ecu-reference-integration.cjs');
const {verifyAttestation,reviewJobId,normalizeTrustedReviewers}=require('./table-review-attestation.cjs');
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const REVIEW=new Set(['community_reference_reconciliation_required','invalid_asset','invalid_asset_storage','invalid_asset_reference','missing_asset_reference','artifact_review_required','asset_storage_conflict','invalid_normalization','record_conflict','missing_source','review_required','invalid_patch','invalid_new_id','publication_privacy_not_cleared','missing_ecu_variant','reference_review_required','invalid_ecu_patch','invalid_ecu_source','invalid_ecu_catalogue','invalid_community_definition','definition_review_required','invalid_reference_layout','missing_layout_reference','layout_review_required','invalid_table_pair','missing_table_reference','table_pair_review_required','invalid_documentary_attestation','documentary_review_required','unknown_documentary_reviewer','invalid_documentary_reviewer','documentary_attestation_mismatch','invalid_documentary_signature','invalid_table_review']);
const MAX=1024*1024;
function fail(code){throw Object.assign(Error(code),{code});}
const FOLDERS=['firmware','cartography','definitions','community'];
const path=(state,id,folder=null)=>`${state}/${folder?folder+'/':''}${id}.enc`;
function folderFor(change){if(change.kind==='community')return 'community';if(['ecu_comparison_layout','ecu_table_pair','ecu_table_pair_extension'].includes(change.kind))return 'definitions';const k=change.kind==='ecu_artifact'?change.descriptor.kind:change.kind==='ecu_reference'?change.input.kind:null;return k==='firmware'?'firmware':k==='calibration'?'cartography':k?'definitions':null;}
function locations(s,id){const found=[];for(const state of ['receipts','pending','review'])for(const folder of state==='receipts'?[null]:[null,...FOLDERS]){const p=path(state,id,folder);if(s.rows.has(p))found.push({state,folder,path:p});}if(found.length>1)fail('duplicate_queue_id');return found[0]??null;}
const {keyBytes,envelopeCodec}=require('./queue-envelope-codec.cjs');
const CATALOG=['variantIds','findingIds','resolutionIds','referenceIds'];
function restore(change){if(change.kind==='documentary'||change.kind==='ecu_reference'||change.kind==='ecu_artifact'||change.kind==='ecu_comparison_layout'||change.kind==='ecu_table_pair'||change.kind==='ecu_table_pair_extension')return change;if(change.kind!=='community')fail('invalid_patch');const catalog={};for(const name of CATALOG){if(!Array.isArray(change.catalog?.[name])||change.catalog[name].length>10000)fail('invalid_catalogue');catalog[name]=new Set(change.catalog[name]);}return {...change,catalog};}
// TRUST BOUNDARY: this module is server-only. Never pass a request body or a
// client/model-supplied assessment here. Only independently reviewed technical
// records, never raw proposals, account IDs, VINs, consent receipts or telemetry.
function verifyChange(change){if(!change||typeof change!=='object')fail('invalid_patch');
  if(change.kind==='documentary'){if(Object.keys(change).sort().join(',')!=='assessment,entries,kind,sources'||!Array.isArray(change.entries)||!Array.isArray(change.sources)||!change.entries.length||change.entries.length>500||change.sources.length>500)fail('invalid_patch');const a=change.assessment;if(!a||Object.keys(a).sort().join(',')!=='noExecutableInstructions,patchDigest,privacyCleared,rightsCleared,scopeCleared,trustedEvaluator'||a.trustedEvaluator!==true||a.privacyCleared!==true||a.rightsCleared!==true||a.scopeCleared!==true||a.noExecutableInstructions!==true||a.patchDigest!==digest({entries:change.entries,sources:change.sources}))fail('review_required');}
  else if(change.kind==='ecu_artifact'){makeRecords(change);}
  else if(change.kind==='ecu_reference'){verifyReferenceChange(change);}
  else if(change.kind==='ecu_comparison_layout'){verifyLayoutChange(change);}
  else if(change.kind==='ecu_table_pair'){verifyTablePairChange(change);}
  else if(change.kind==='ecu_table_pair_extension'){verifyTablePairExtension(change);}
  else if(change.kind==='community'){const keys=Object.keys(change).sort().join(',');if(!['assessment,catalog,input,kind','assessment,catalog,definitionAssessment,definitions,input,kind'].includes(keys)||Object.keys(change.catalog??{}).sort().join(',')!==CATALOG.slice().sort().join(','))fail('invalid_patch');const restored=restore(change);const {id,...candidate}=buildSharedKnowledge(restored.input,restored.catalog,restored.assessment);if(Object.hasOwn(change,'definitions'))validateDefinitionPatch(candidate,change.definitions,change.definitionAssessment);}
  else fail('invalid_patch');return change;
}
function createGitHubPublicationQueue({repository,envelopes,maxAttempts=8,trustedReviewers=new Map(),documentaryAdmissionCodec}){
  if(!Number.isInteger(maxAttempts)||maxAttempts<1||maxAttempts>20)fail('invalid_attempts');
  const reviewers=normalizeTrustedReviewers(trustedReviewers);
  function checkJob(job,id,loc){
    if(!job||![1,2].includes(job.schema)||job.hash!==digest(job.change)||(loc.folder&&folderFor(job.change)!==loc.folder))fail('invalid_queue_envelope');
    if(job.schema===2){
      if(!['ecu_table_pair','ecu_table_pair_extension'].includes(job.change.kind)||reviewJobId(job.hash)!==id||
        Object.keys(job).sort().join(',')!=='attestation,attestationHash,change,hash,schema'||
        !job.attestation||Object.keys(job.attestation).sort().join(',')!=='signature,statement'||job.attestationHash!==digest(job.attestation))fail('invalid_queue_envelope');
    }
    return job;
  }
  const proof=job=>job?.schema===2?{attestationHash:job.attestationHash,attestation:job.attestation}:{};
  const requestFor=change=>({referenceBindingId:change.input.referenceBindingId,candidateBindingId:change.input.candidateBindingId});
  function verifyProof(current,job,allowLaterSequence){
    return verifyAttestation({corpus:current.corpus,sequence:current.manifest.sequence,request:requestFor(job.change),
      bundle:{...job.attestation,change:job.change},trustedReviewers:reviewers,allowLaterSequence});
  }
  async function retry(fn){for(let i=0;i<maxAttempts;i++){const s=await repository.readSnapshot();try{const r=await fn(s);if(r!==null)return r;}catch(e){if(e.code!=='ambiguous_publish')throw e;}}fail('queue_retry_required');}
  async function read(s,id,loc){const value=envelopes.open(id,loc.state==='receipts'?'receipt':'job',await repository.readFile(s,loc.path));return loc.state==='receipts'?value:checkJob(value,id,loc);}
  // Trusted host read-only recovery of an exact previously prepared job.
  // Never return the change, raw review data or another job's status.
  function checkLookup(id,hash){
   if(typeof id!=='string'||!UUID.test(id)||typeof hash!=='string'||! /^[a-f0-9]{64}$/.test(hash))fail('invalid_queue_id');
  }
  async function lookupAt(s,id,hash,{includeSequence=false}={}){
   const loc=locations(s,id);if(!loc)return {status:'not_found'};
   const old=await read(s,id,loc);
   if(old.schema===2||old.attestationHash)fail('documentary_attestation_required');
   if(old.hash!==hash&&!(loc.state==='receipts'&&old.status==='cancelled'&&old.hash===null))fail('idempotency_conflict');
   const result={status:loc.state==='receipts'?old.status:loc.state};
   if(includeSequence&&result.status==='published'){
    if(!Number.isSafeInteger(old.sequence)||old.sequence<1)fail('invalid_queue_receipt');
    result.sequence=old.sequence;
   }
   if(!['pending','review','published','cancelled'].includes(result.status))fail('invalid_queue_receipt');
   return result;
  }
  async function lookupReviewed(id,hash){
   checkLookup(id,hash);return lookupAt(await repository.readSnapshot(),id,hash);
  }
  // One consistent repository snapshot for all local reviewed batches.
  async function lookupReviewedBatch(items){
   if(!Array.isArray(items)||items.length<1||items.length>101)fail('invalid_queue_lookup');
   const ids=new Set();
   for(const item of items){
    if(!item||Object.getPrototypeOf(item)!==Object.prototype||Object.keys(item).sort().join(',')!=='hash,id'||ids.has(item.id))fail('invalid_queue_lookup');
    checkLookup(item.id,item.hash);ids.add(item.id);
   }
   const snapshot=await repository.readSnapshot(),results=[];
   for(const item of items){
    try{results.push({id:item.id,...await lookupAt(snapshot,item.id,item.hash,{includeSequence:true})});}
    catch(e){if(e.code==='idempotency_conflict'||e.code==='documentary_attestation_required')results.push({id:item.id,status:'different_review'});else throw e;}
   }
   return results;
  }
  async function enqueueReviewed(id,change){if(!UUID.test(id))fail('invalid_queue_id');verifyChange(change);const hash=digest(change),job={schema:1,hash,change};return retry(async s=>{
    const loc=locations(s,id);if(loc){const old=await read(s,id,loc);if(old.schema===2||old.attestationHash)fail('documentary_attestation_required');if(old.hash!==hash&&!(loc.state==='receipts'&&old.status==='cancelled'&&old.hash===null))fail('idempotency_conflict');return {status:loc.state==='receipts'?old.status:loc.state};}
    const commit=await repository.commitCAS(s,{[path('pending',id,folderFor(change))]:envelopes.seal(id,'job',job)});return commit?{status:'pending'}:null;});}
  // Attested admissions are verified against the package in the very same
  // CAS snapshot used for insertion. A later source change is checked again
  // by the publisher. A re-reviewed held job may receive a new valid proof.
  async function enqueueAttestedTableReview(id,bundle){
    if(!UUID.test(id)||!reviewers.size||typeof documentaryAdmissionCodec?.open!=='function')fail('documentary_attestation_required');
    const copy=structuredClone(bundle);
    if(!copy?.change||Object.getPrototypeOf(copy)!==Object.prototype||Object.keys(copy).sort().join(',')!=='change,signature,statement'||!['ecu_table_pair','ecu_table_pair_extension'].includes(copy.change.kind))fail('invalid_documentary_attestation');
    verifyChange(copy.change);
    const hash=digest(copy.change);
    if(reviewJobId(hash)!==id)fail('invalid_queue_id');
    const attestation={statement:copy.statement,signature:copy.signature};
    const job={schema:2,hash,change:copy.change,attestation,attestationHash:digest(attestation)};
    return retry(async s=>{
      const current=await documentaryAdmissionCodec.open(await repository.readPackage(s));
      verifyProof(current,job,false);
      const loc=locations(s,id),old=loc?await read(s,id,loc):null;
      if(old){
        if(old.hash!==hash&&!(loc.state==='receipts'&&old.status==='cancelled'&&old.hash===null))fail('idempotency_conflict');
        if(loc.state==='receipts'){
          if(old.status!=='cancelled'&&!old.attestationHash)fail('documentary_attestation_required');
          return {status:old.status};
        }
        if(old.schema!==2)fail('documentary_attestation_required');
        if(old.attestationHash===job.attestationHash||loc.state==='pending')return {status:loc.state};
        const commit=await repository.commitCAS(s,{[loc.path]:null,[path('pending',id,folderFor(job.change))]:envelopes.seal(id,'job',job)});
        return commit?{status:'pending'}:null;
      }
      const commit=await repository.commitCAS(s,{[path('pending',id,folderFor(job.change))]:envelopes.seal(id,'job',job)});
      return commit?{status:'pending'}:null;
    });
  }
  // Cancellation and publication linearize on the SAME Git ref; cancellation
  // must be called by the trusted admission service. No personal data in Git.
  async function cancel(id){if(!UUID.test(id))fail('invalid_queue_id');return retry(async s=>{const loc=locations(s,id);if(loc?.state==='receipts')return {status:(await read(s,id,loc)).status};const job=loc?await read(s,id,loc):null;const commit=await repository.commitCAS(s,{...(loc?{[loc.path]:null}:{}),[path('receipts',id)]:envelopes.seal(id,'receipt',{hash:job?.hash??null,status:'cancelled',...proof(job)})});return commit?{status:'cancelled'}:null;});}
  async function replaceReviewed(id,expectedHash,change){if(!UUID.test(id)||! /^[a-f0-9]{64}$/.test(expectedHash))fail('invalid_queue_id');verifyChange(change);const hash=digest(change);return retry(async s=>{const loc=locations(s,id);if(loc?.state==='receipts')return {status:(await read(s,id,loc)).status};if(loc?.state!=='review')fail('not_in_review');const old=await read(s,id,loc);if(old.change?.kind==='community'||change.kind==='community')fail('community_requires_private_review');if(old.schema===2)fail('documentary_attestation_required');if(old.hash!==expectedHash)fail('record_conflict');const commit=await repository.commitCAS(s,{[loc.path]:null,[path('pending',id,folderFor(change))]:envelopes.seal(id,'job',{schema:1,hash,change})});return commit?{status:'pending'}:null;});}
  async function processOne(id,codec,{assertCommunityAdmission}={}){if(!UUID.test(id))fail('invalid_queue_id');return retry(async s=>{
    const loc=locations(s,id);if(loc?.state==='receipts')return {status:(await read(s,id,loc)).status};
    if(loc?.state!=='pending')return {status:loc?.state==='review'?'review':'not_found'};
    const raw=await repository.readFile(s,loc.path);const job=checkJob(envelopes.open(id,'job',raw),id,loc);
    if(job.schema===2&&!reviewers.size)return {status:'deferred'};
    // Community jobs are never eligible for the generic Git-only drain.
    // Their private admission service holds the revocation lock until the CAS.
    const community=job.change?.kind==='community';
    if(community&&typeof assertCommunityAdmission!=='function')return {status:'deferred'};
    if(community)await assertCommunityAdmission(id);
    const current=await codec.open(await repository.readPackage(s));let result;
    try{verifyChange(job.change);if(job.schema===2)verifyProof(current,job,true);result=applyReviewedChange(current.corpus,restore(job.change));}
    catch(e){if(!REVIEW.has(e.code??e.message))throw e;if(community)await assertCommunityAdmission(id);const commit=await repository.commitCAS(s,{[loc.path]:null,[path('review',id,loc.folder)]:raw});return commit?{status:'review'}:null;}
    let files={},sequence=current.manifest.sequence;
    if(result.changed){files=await codec.seal(result.corpus,current.manifest);const check=await codec.open(files);if(digest(check.corpus)!==digest(result.corpus)||check.manifest.sequence!==sequence+1)fail('package_verification_failed');sequence=check.manifest.sequence;}
    // Receipt, removal, and all three package files are one atomic commit.
    if(community)await assertCommunityAdmission(id);
    const commit=await repository.commitCAS(s,{...files,[loc.path]:null,[path('receipts',id)]:envelopes.seal(id,'receipt',{hash:job.hash,status:'published',sequence,...proof(job)})});return commit?{status:'published',sequence}:null;
  });}
  async function drain(codec,{maxJobs=50}={}){if(!Number.isInteger(maxJobs)||maxJobs<1||maxJobs>500)fail('invalid_batch');const s=await repository.readSnapshot();const ids=[...new Set([...s.rows.keys()].filter(x=>x.startsWith('pending/')&&!x.startsWith('pending/community/')).map(x=>x.split('/').pop().slice(0,-4)).filter(x=>UUID.test(x)))].sort().slice(0,maxJobs);const counts={published:0,review:0,cancelled:0,not_found:0,deferred:0,failed:0};for(const id of ids){try{const r=await processOne(id,codec);counts[r.status]++;}catch{counts.failed++;}}return counts;}
  return {enqueueReviewed,lookupReviewed,lookupReviewedBatch,enqueueAttestedTableReview,cancel,replaceReviewed,processOne,drain};
}
module.exports={keyBytes,envelopeCodec,createGitHubPublicationQueue};
