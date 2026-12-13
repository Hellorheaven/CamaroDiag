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
 let prior=null,intent=null,seq=1,queueStatus='pending',calls=[],remoteJob=null,loseAck=false;
 const queueKey=c.randomBytes(32);
 const store={withBytes:async(id,fn)=>fn(Buffer.from('fixture data'),record,prior,intent),prepareSubmission:async(id,r)=>{intent=r;},markSubmitted:async(id,r)=>{prior=r;}};
 const promoter=createIntakePromoter({store,loadSnapshot:async()=>({sequence:seq,corpus}),queue:{enqueueReviewed:async(id,change)=>{calls.push({id,change});if(queueStatus==='pending')remoteJob={id,hash:digest(change)};if(loseAck)throw Error('lost acknowledgement');return {status:queueStatus};},lookupReviewed:async(id,hash)=>remoteJob?.id===id&&remoteJob.hash===hash?{status:'pending'}:{status:'not_found'}},queueKey,trustedReviewers});
 return {trustedReviewers,bundle,payload,promoter,calls,queueKey,setSequence:n=>seq=n,setQueueStatus:s=>queueStatus=s,getPrior:()=>prior,getIntent:()=>intent,loseAck:()=>{loseAck=true;}};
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
 await a.rejects(f.promoter.promote(record.recordId,f.bundle(invalid)),/intake_submission_conflict/);
 const fresh=fixture();
 await a.rejects(fresh.promoter.promote(record.recordId,fresh.bundle(invalid)),/review_required/);a.equal(fresh.getPrior(),null);a.equal(fresh.getIntent(),null);
 a.throws(()=>statement(record,1,{kind:'asset',descriptor:{sha256:'c'.repeat(64),sizeBytes:12},assessment:{},referenceIds:[]},'fixture'),/intake_review_mismatch/);
});

test('a lost queue acknowledgement is recovered across catalogue changes without re-upload',async()=>{
 const f=fixture(),bundle=f.bundle();f.loseAck();
 await a.rejects(f.promoter.promote(record.recordId,bundle),/lost acknowledgement/);
 a(f.getIntent());a.equal(f.getPrior(),null);a.equal(f.calls.length,1);
 f.setSequence(2);
 const recovered=await f.promoter.promote(record.recordId,bundle);
 a.equal(recovered.status,'pending');a.equal(f.calls.length,1);a(f.getPrior());
});
test('prepared but absent remote job needs a current review before retry',async()=>{
 const f=fixture(),bundle=f.bundle();f.setQueueStatus('cancelled');
 await a.rejects(f.promoter.promote(record.recordId,bundle),/intake_not_admitted/);
 f.setSequence(2);f.setQueueStatus('pending');
 await a.rejects(f.promoter.promote(record.recordId,bundle),/intake_review_refresh_required/);
 a.equal(f.calls.length,1);
 const result=await f.promoter.promote(record.recordId,f.bundle(f.payload,2));
 a.equal(result.status,'pending');a.equal(f.calls.length,2);
});

test('actual private store admits two independently reviewed patches from the same source',async t=>{
 const fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
 const {openPrivateIntake}=require('./private-research-intake.cjs');
 const root=await fs.mkdtemp(path.join(os.tmpdir(),'cd-multiple-reviews-'));t.after(()=>fs.rm(root,{recursive:true,force:true}));
 const store=await openPrivateIntake(root);
 const input=await store.importBytes(Buffer.from('fixture documentary source'),{kindHint:'documentation',origin:'manual_review',sourceRef:'Fixture'});
 const record=await store.inspect(input.recordId),{privateKey,publicKey}=c.generateKeyPairSync('ed25519'),queueKey=c.randomBytes(32);
 const f=fixture(),corpus={schema:'camarodiag-knowledge-seed-v1',revision:1,entries:[],sources:[]},calls=[];
 const promoter=createIntakePromoter({store,queueKey,trustedReviewers:new Map([['fixture',publicKey]]),
  loadSnapshot:async()=>({sequence:1,corpus}),queue:{lookupReviewed:async()=>({status:'not_found'}),enqueueReviewed:async(id,change)=>{calls.push({id,change});return {status:'pending'};}}});
 const bundle=payload=>{const s=statement(record,1,payload,'fixture');return {statement:s,payload,signature:c.sign(null,signedBytes(s),privateKey).toString('base64')};};
 const other=structuredClone(f.payload);other.entries[0].record.id='fixture.other';other.assessment.patchDigest=digest({entries:other.entries,sources:other.sources});
 const one=await promoter.promote(input.recordId,bundle(f.payload)),two=await promoter.promote(input.recordId,bundle(other));
 a.notEqual(one.jobId,two.jobId);a.equal(calls.length,2);
 a.equal((await promoter.promote(input.recordId,bundle(f.payload))).status,'already_submitted');a.equal(calls.length,2);
 a.equal((await store.submissions(input.recordId)).items.length,2);
});
