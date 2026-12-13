"use strict";
const test=require('node:test'),a=require('node:assert/strict'),c=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const {statement,signedBytes,verifyReview,jobIdFor,createIntakePromoter}=require('./research-intake-promotion.cjs');
const record={recordId:'a'.repeat(64),objectId:'b'.repeat(64),sizeBytes:12};
function fixture(){
 const {privateKey,publicKey}=c.generateKeyPairSync('ed25519'),trustedReviewers=new Map([['fixture',publicKey]]);
 const sources=[{expectedDigest:null,record:{id:'fixture.source',url:'https://example.invalid/ref'}}];
 const entries=[{expectedDigest:null,record:{id:'fixture.entry',make:'Fixture',model:'Model',year:2013,engine:'diesel',topic:'general:pressure',text:'Synthetic documentation.',source_ids:['fixture.source'],execution_authorized:false}}];
 const payload={kind:'documentary',entries,sources,assessment:{trustedEvaluator:true,privacyCleared:true,rightsCleared:true,scopeCleared:true,noExecutableInstructions:true,patchDigest:digest({entries,sources})}};
 const corpus={schema:'camarodiag-knowledge-seed-v1',revision:1,sources:[],entries:[]};
 function bundle(p=payload,seq=1){const s=statement(record,seq,p,'fixture');return {statement:s,payload:p,signature:c.sign(null,signedBytes(s),privateKey).toString('base64')};}
 let prior=null,seq=1,queueStatus='pending',calls=[];
 const queueKey=c.randomBytes(32);
 const store={withBytes:async(id,fn)=>fn(Buffer.from('fixture data'),record,prior),markSubmitted:async(id,r)=>{prior=r;}};
 const promoter=createIntakePromoter({store,loadSnapshot:async()=>({sequence:seq,corpus}),queue:{enqueueReviewed:async(id,change)=>{calls.push({id,change});return {status:queueStatus};}},queueKey,trustedReviewers});
 return {trustedReviewers,bundle,payload,promoter,calls,queueKey,setSequence:n=>seq=n,setQueueStatus:s=>queueStatus=s,getPrior:()=>prior};
}
test('independent review binds exact local object, approved output, key and catalogue sequence',()=>{
 const f=fixture(),b=f.bundle();
 a.deepEqual(verifyReview(record,1,b,f.trustedReviewers).payload,f.payload);
 a.throws(()=>verifyReview({...record,recordId:'c'.repeat(64)},1,b,f.trustedReviewers),/intake_review_mismatch/);
 a.throws(()=>verifyReview(record,2,b,f.trustedReviewers),/invalid_intake_review/);
 a.throws(()=>verifyReview(record,1,b,new Map()),/unknown_intake_reviewer/);
 const modified=structuredClone(b);modified.payload.entries[0].record.text='Changed';
 a.throws(()=>verifyReview(record,1,modified,f.trustedReviewers),/intake_review_mismatch/);
 a.throws(()=>verifyReview(record,1,{...b,signature:Buffer.alloc(64).toString('base64')},f.trustedReviewers),/invalid_intake_signature/);
});
test('only approved generalized payload is queued; exact replay does not send source identifiers',async()=>{
 const f=fixture(),b=f.bundle();
 const r=await f.promoter.promote(record.recordId,b);
 a.equal(r.status,'pending');a.equal(f.calls.length,1);a.deepEqual(f.calls[0].change,f.payload);
 a.equal(r.jobId,jobIdFor(f.payload,f.queueKey));
 a(!JSON.stringify(f.calls).includes(record.objectId));a(!JSON.stringify(f.calls).includes(record.recordId));
 f.setSequence(2);a.equal((await f.promoter.promote(record.recordId,b)).status,'already_submitted');
 a.equal(f.calls.length,1);
});
test('unadmitted job, invalid review and modified approved bytes never mark a receipt',async()=>{
 const f=fixture();f.setQueueStatus('cancelled');
 await a.rejects(f.promoter.promote(record.recordId,f.bundle()),/intake_not_admitted/);a.equal(f.getPrior(),null);
 const invalid=structuredClone(f.payload);invalid.assessment.rightsCleared=false;
 await a.rejects(f.promoter.promote(record.recordId,f.bundle(invalid)),/review_required/);a.equal(f.getPrior(),null);
 a.throws(()=>statement(record,1,{kind:'asset',descriptor:{sha256:'c'.repeat(64),sizeBytes:12},assessment:{},referenceIds:[]},'fixture'),/intake_review_mismatch/);
});
