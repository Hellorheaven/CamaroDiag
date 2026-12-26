"use strict";
// This request is documentary coverage only. No local file metadata,
// offsets, values, evidence score, vehicle identity or reviewer flags.
const SCHEMA='camarodiag-table-review-request-v1';
const KIND='table_review_request';
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const BINDING=/^asset-ref\.[a-f0-9]{64}$/;
function fail(code){throw Object.assign(Error(code),{code});}
function validateTableReviewRequest(p){
 if(!p||Object.getPrototypeOf(p)!==Object.prototype||Object.keys(p).sort().join(',')!==
   'candidateBindingId,kind,referenceBindingId,requestId,schema,userConfirmed')fail('invalid_payload');
 if(p.schema!==SCHEMA||p.kind!==KIND||p.userConfirmed!==true||typeof p.requestId!=='string'||!UUID.test(p.requestId))fail('invalid_confirmation');
 if(typeof p.referenceBindingId!=='string'||typeof p.candidateBindingId!=='string'||
   !BINDING.test(p.referenceBindingId)||!BINDING.test(p.candidateBindingId)||p.referenceBindingId===p.candidateBindingId)fail('invalid_payload');
 const [referenceBindingId,candidateBindingId]=[p.referenceBindingId,p.candidateBindingId].sort();
 return {schema:SCHEMA,requestId:p.requestId,kind:KIND,userConfirmed:true,referenceBindingId,candidateBindingId};
}
function tableReviewTarget(p){
 const normalized=validateTableReviewRequest(p);
 return {referenceBindingId:normalized.referenceBindingId,candidateBindingId:normalized.candidateBindingId};
}
module.exports={SCHEMA,KIND,validateTableReviewRequest,tableReviewTarget};
