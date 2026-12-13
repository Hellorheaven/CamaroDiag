"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {randomUUID,createHash}=require('node:crypto');
const {validateTableReviewRequest,tableReviewTarget}=require('./table-review-request.cjs');
const {validateProposal,submitProposal,finalizeEvaluation}=require('./contribution-flow.cjs');
const {NOTICE_VERSION,PURPOSE}=require('./participation-policy.cjs');
const {decideContribution}=require('./validation-policy.cjs');
const a='asset-ref.'+'a'.repeat(64),b='asset-ref.'+'b'.repeat(64);
const request=()=>({schema:'camarodiag-table-review-request-v1',requestId:randomUUID(),kind:'table_review_request',
 userConfirmed:true,referenceBindingId:b,candidateBindingId:a});
const actor={subject:'fixture',verified:true,enabled:true,entitled:true};
const permission={subject:actor.subject,noticeVersion:NOTICE_VERSION,purpose:PURPOSE,enabled:true,revision:1,acceptedAt:1};
test('catalogue request is canonical and never includes local file or evaluator data',()=>{
 const p=request(),normalized=validateTableReviewRequest(p);
 assert.equal(normalized.referenceBindingId,a);assert.equal(normalized.candidateBindingId,b);
 assert.deepEqual(validateProposal(p),normalized);
 assert.deepEqual(tableReviewTarget(p),{referenceBindingId:a,candidateBindingId:b});
 for(const extra of [{localDigest:'private'},{offset:4},{bytes:[1]},{assessment:{}},{vehicle:{}},{supportLevel:'repeated_full'}])
  assert.throws(()=>validateProposal({...p,...extra}),/invalid_payload/);
 assert.throws(()=>validateProposal({...p,userConfirmed:false}),/invalid_confirmation/);
 assert.throws(()=>validateProposal({...p,candidateBindingId:b}),/invalid_payload/);
 assert.throws(()=>validateProposal({...p,referenceBindingId:'object.'+'a'.repeat(64)}),/invalid_payload/);
});
test('admission checks participation and verified catalogue before private persistence',async()=>{
 const p=request(),accepted=[],checked=[];
 const store={readParticipation:async()=>permission,acceptOnce:async row=>{accepted.push(row);return {status:row.status};}};
 await assert.rejects(submitProposal(p,actor,store,1),/table_review_unavailable/);
 await assert.rejects(submitProposal(p,actor,store,1,{assertTableTarget:async()=>{throw Error('missing_table_reference');}}),/missing_table_reference/);
 await assert.rejects(submitProposal(p,{...actor,entitled:false},store,1,{assertTableTarget:async()=>{throw Error('unexpected');}}),/not_authorized/);
 assert.equal(accepted.length,0);
 const options={assertTableTarget:async payload=>{checked.push(tableReviewTarget(payload));}};
 await submitProposal(p,actor,store,1,options);
 await submitProposal({...p,referenceBindingId:a,candidateBindingId:b},actor,store,2,options);
 assert.deepEqual(checked,[{referenceBindingId:a,candidateBindingId:b},{referenceBindingId:a,candidateBindingId:b}]);
 assert.equal(accepted[0].digest,accepted[1].digest);
 assert.equal(accepted[0].dailyLimit,20);assert.equal(accepted[0].status,'pending_validation');
});
test('no client approval or model assessment can turn a documentary request into a publication',async()=>{
 const payload=validateProposal(request());
 const digest=createHash('sha256').update(JSON.stringify(payload)).digest('hex');
 const record={id:randomUUID(),status:'pending_validation',revision:1,subject:actor.subject,participationRevision:1,payload,digest};
 const assessment={trustedEvaluator:true,risk:'low',privacyCleared:true,rightsCleared:true,uncertain:false,conflict:false};
 const result=await finalizeEvaluation(record,assessment,{readParticipation:async()=>permission,transitionEvaluation:async x=>x});
 assert.equal(result.queuePublication,false);assert.equal(result.decision.reviewRoute,'documentary_table_review');
 assert.equal(result.decision.userApprovalCanResolve,false);assert.equal(result.decision.executionAuthorized,false);
 assert.equal(decideContribution(payload,assessment,false).decision,'rejected');
});

test('desktop submission sends only canonical pair IDs on the authenticated fixed route',async()=>{
 const {createContributionClient}=require('./contribution-client.cjs');
 const calls=[];let current=true;
 const client=createContributionClient({origin:'https://example.invalid',getCredential:async()=> 'fixture.token',
  assertCurrent:async()=>{if(!current)throw Error('context_changed');},fetchImpl:async(url,options)=>{
   calls.push({url,options});
   return new Response(JSON.stringify({result:{status:'pending_validation'}}),{status:200,headers:{'Content-Type':'application/json'}});
  }});
 const p=request();
 await client.requestTableReview(p.requestId,b,a);
 await client.requestTableReview(p.requestId,a,b);
 assert.equal(calls.length,2);
 assert.equal(calls[0].url,'https://example.invalid/v1/community/submit');
 assert.equal(calls[0].options.redirect,'error');
 assert.equal(calls[0].options.headers.Authorization,'Bearer fixture.token');
 assert.deepEqual(JSON.parse(calls[0].options.body),validateTableReviewRequest(p));
 assert.equal(calls[0].options.body,calls[1].options.body);
 assert.throws(()=>client.requestTableReview(p.requestId,a,a),/invalid_payload/);
 current=false;
 await assert.rejects(client.requestTableReview(p.requestId,a,b),/context_changed/);
 assert.equal(calls.length,2);
});

test('admission baseline is provided by the verified host, not part of the client digest',async()=>{
 const p=request(),rows=[];
 const store={readParticipation:async()=>permission,acceptOnce:async row=>{rows.push(row);return {status:row.status};}};
 const baseline={sequence:5,referenceBindingId:a,candidateBindingId:b,pairId:null,tableIds:[],sourceIds:[]};
 await submitProposal(p,actor,store,1,{assertTableTarget:async()=>baseline});
 await submitProposal(p,actor,store,2,{assertTableTarget:async()=>({...baseline,sequence:6})});
 assert.equal(rows[0].digest,rows[1].digest);
 assert.deepEqual(rows[0].tableBaseline,baseline);
 assert.equal(rows[1].tableBaseline.sequence,6);
 assert(!Object.hasOwn(rows[0].payload,'tableBaseline'));
 await assert.rejects(submitProposal({...p,tableBaseline:baseline},actor,store,3,{assertTableTarget:async()=>baseline}),/invalid_payload/);
 assert.equal(rows.length,2);
});

test('catalogue check failure can recover an identical concurrent admission but cannot create a new record',async()=>{
 const p=request();let lookups=0,accepted=0;
 const old={id:randomUUID(),revision:1,status:'pending_validation',decision:null};
 const expected=createHash('sha256').update(JSON.stringify(validateProposal(p))).digest('hex');
 const store={readParticipation:async()=>permission,
  findAcceptedRequest:async query=>{assert.equal(query.subject,actor.subject);assert.equal(query.requestId,p.requestId);
   assert.equal(query.digest,expected);assert.equal(query.expectedParticipationRevision,1);return ++lookups===2?old:null;},
  acceptOnce:async()=>{accepted++;throw Error('unexpected');}};
 const result=await submitProposal(p,actor,store,1,{assertTableTarget:async()=>{throw Error('missing_table_reference');}});
 assert.deepEqual(result,old);assert.equal(lookups,2);assert.equal(accepted,0);
});
