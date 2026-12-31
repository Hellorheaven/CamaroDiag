"use strict";
// The reviewer authorizes an exact local input and exact generalized output.
// Neither raw research identifiers nor the review packet enter shared Git.
const crypto=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const {normalizeTrustedReviewers}=require('./table-review-attestation.cjs');
const {applyReviewedChange}=require('./publication-engine.cjs');
const {stageReviewedAsset}=require('./ecu-asset-library.cjs');
const SCHEMA='camarodiag-intake-review-v1',HEX=/^[a-f0-9]{64}$/,KEY=/^[a-z0-9][a-z0-9.-]{0,63}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
function statement(record,sequence,payload,keyId){
 if(!HEX.test(record?.recordId??'')||!HEX.test(record.objectId??'')||
    !Number.isSafeInteger(sequence)||sequence<1||typeof keyId!=='string'||!KEY.test(keyId)||
    !['documentary','asset'].includes(payload?.kind))fail('invalid_intake_review');
 if(payload.kind==='asset'){
  if(!exact(payload,['kind','descriptor','assessment','referenceIds'])||
     payload.descriptor?.sha256!==record.objectId||payload.descriptor.sizeBytes!==record.sizeBytes)fail('intake_review_mismatch');
 }else if(!exact(payload,['kind','entries','sources','assessment']))fail('invalid_intake_review');
 return {schema:SCHEMA,keyId,sequence,recordId:record.recordId,objectId:record.objectId,payloadDigest:digest(payload)};
}
function signedBytes(s){return Buffer.from(SCHEMA+':'+digest(s));}
function verifyReview(record,sequence,bundle,keys,{allowEarlier=false}={}){
 if(!exact(bundle,['statement','payload','signature'])||!exact(bundle.statement,['schema','keyId','sequence','recordId','objectId','payloadDigest'])||
    bundle.statement.schema!==SCHEMA||!Number.isSafeInteger(bundle.statement.sequence)||bundle.statement.sequence>sequence||
    (!allowEarlier&&bundle.statement.sequence!==sequence))fail('invalid_intake_review');
 const key=keys.get(bundle.statement.keyId);
 if(!key)fail('unknown_intake_reviewer');
 const expected=statement(record,bundle.statement.sequence,bundle.payload,bundle.statement.keyId);
 if(digest(expected)!==digest(bundle.statement))fail('intake_review_mismatch');
 if(typeof bundle.signature!=='string'||! /^[A-Za-z0-9+/]{86}==$/.test(bundle.signature))fail('invalid_intake_signature');
 const bytes=Buffer.from(bundle.signature,'base64');
 if(bytes.length!==64||bytes.toString('base64')!==bundle.signature||!crypto.verify(null,signedBytes(expected),key,bytes))fail('invalid_intake_signature');
 return {payload:structuredClone(bundle.payload),reviewDigest:digest(bundle.payload)};
}
function jobIdFor(payload,queueKey){
 if(!Buffer.isBuffer(queueKey)||queueKey.length!==32)fail('invalid_queue_key');
 const h=crypto.createHmac('sha256',queueKey).update('camarodiag-reviewed-intake-job-v1:'+digest(payload)).digest('hex');
 return h.slice(0,8)+'-'+h.slice(8,12)+'-4'+h.slice(13,16)+'-8'+h.slice(17,20)+'-'+h.slice(20,32);
}
function createIntakePromoter({store,loadSnapshot,queue,queueKey,objectCodec,storage,trustedReviewers,releasePublicKey}){
 const keys=normalizeTrustedReviewers(trustedReviewers,{releasePublicKey});
 if(!keys.size||typeof loadSnapshot!=='function'||typeof store?.withBytes!=='function'||
    typeof store.markSubmitted!=='function'||typeof store.prepareSubmission!=='function'||typeof queue?.enqueueReviewed!=='function'||typeof queue.lookupReviewed!=='function'||
    !Buffer.isBuffer(queueKey)||queueKey.length!==32)fail('invalid_intake_promoter');
 let busy=false;
 return Object.freeze({async promote(recordId,bundle){
  if(busy)fail('intake_promotion_busy');busy=true;
  try{
   const copy=structuredClone(bundle);
   if(!copy?.payload)fail('invalid_intake_review');
   const reviewDigestHint=digest(copy.payload);
   const result=await store.withBytes(recordId,async(bytes,record,prior,intent)=>{
    const snapshot=await loadSnapshot();
    // An already admitted exact review remains replayable; new reviews
    // require the current catalogue. No raw object ID or provenance goes out.
    const verified=verifyReview(record,snapshot.sequence,copy,keys,{allowEarlier:!!prior||!!intent});
    const {payload,reviewDigest}=verified,jobId=jobIdFor(payload,queueKey);
    if(prior){
     if(prior.jobId!==jobId||prior.reviewDigest!==reviewDigest)fail('intake_already_submitted');
     return {jobId,reviewDigest,status:'already_submitted'};
    }
    if(intent){
     if(intent.jobId!==jobId||intent.reviewDigest!==reviewDigest)fail('intake_submission_conflict');
     const found=await queue.lookupReviewed(jobId,intent.changeDigest);
     if(['pending','review','published'].includes(found?.status))return {jobId,reviewDigest,status:found.status};
     if(found?.status!=='not_found')fail('intake_not_admitted');
     if(copy.statement.sequence!==snapshot.sequence)fail('intake_review_refresh_required');
    }
    let change;
    if(payload.kind==='documentary'){
     change=payload;
     applyReviewedChange(snapshot.corpus,change); // validate before remote write
    }else{
     if(!objectCodec||!storage)fail('asset_storage_unavailable');
     const {kind,...review}=payload;
     change=await stageReviewedAsset({...review,bytes,corpus:snapshot.corpus,objectCodec,storage});
     applyReviewedChange(snapshot.corpus,change);
    }
    const changeDigest=digest(change);
    if(intent&&intent.changeDigest!==changeDigest)fail('intake_submission_conflict');
    return {jobId,reviewDigest,changeDigest,change};
   },{reviewDigest:reviewDigestHint});
   if(result.change){
    // Commit local intent before the first queue write. If the response is
    // lost, a subsequent call can authenticate the exact remote job even
    // if the signed catalogue has advanced in the meantime.
    await store.prepareSubmission(recordId,{jobId:result.jobId,reviewDigest:result.reviewDigest,changeDigest:result.changeDigest},{perReview:true});
    const queued=await queue.enqueueReviewed(result.jobId,result.change);
    if(!['pending','review','published'].includes(queued?.status))fail('intake_not_admitted');
    result.status=queued.status;
   }
   await store.markSubmitted(recordId,{jobId:result.jobId,reviewDigest:result.reviewDigest},{perReview:true});
   return {recordId,jobId:result.jobId,status:result.status};
  }finally{busy=false;}
 }});
}
module.exports={statement,signedBytes,verifyReview,jobIdFor,createIntakePromoter};
