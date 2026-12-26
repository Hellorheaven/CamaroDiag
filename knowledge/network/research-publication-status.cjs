"use strict";
// Read-only status reconciliation. A local receipt means admitted, not
// published. Remote exact authenticated receipt determines publication.
const HEX=/^[a-f0-9]{64}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
async function publicationStatus(store,recordId,lookup){
 const local=await store.submissions(recordId,{includeChangeDigest:true});
 if(!Array.isArray(local?.items)||local.items.length>101||local.recordId!==recordId||local.sourceFullyReviewed!==false)fail('invalid_intake_submission');
 const eligible=local.items.filter(r=>r.changeDigest!==null);
 if(eligible.some(r=>typeof r.changeDigest!=='string'||!HEX.test(r.changeDigest)))fail('invalid_intake_submission');
 const found=eligible.length?await lookup(eligible.map(r=>({id:r.jobId,hash:r.changeDigest}))):[];
 if(!Array.isArray(found)||found.length!==eligible.length)fail('invalid_queue_lookup');
 const requested=new Set(eligible.map(x=>x.jobId)),results=new Map();
 for(const r of found){
  if(!requested.has(r?.id)||results.has(r.id)||!['pending','review','published','cancelled','not_found','different_review'].includes(r.status)||
     r.status==='published'&&(!Number.isSafeInteger(r.sequence)||r.sequence<1))fail('invalid_queue_lookup');
  results.set(r.id,r);
 }
 const items=local.items.map(r=>{
  const remote=results.get(r.jobId),remoteStatus=remote?.status??'legacy_digest_unavailable';
  const status=remoteStatus==='not_found'&&r.status==='submitted_for_publication'?'remote_receipt_missing':remoteStatus;
  return {jobId:r.jobId,reviewDigest:r.reviewDigest,localStatus:r.status,remoteStatus:status,
   ...(remoteStatus==='published'?{publishedSequence:remote.sequence}:{})};
 });
 const counts={};for(const r of items)counts[r.remoteStatus]=(counts[r.remoteStatus]??0)+1;
 return {schema:'camarodiag-private-publication-status-v1',recordId,items,counts,sourceFullyReviewed:false,executionAuthorized:false};
}
module.exports={publicationStatus};
