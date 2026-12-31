"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {parseCommunityCommand,runCommunityCommand}=require('./desktop-community-cli.cjs');
const uuid='00000000-0000-4000-8000-000000000001',x='asset-ref.'+'a'.repeat(64),y='asset-ref.'+'b'.repeat(64);
test('mutating commands need explicit confirmation and canonical catalogue IDs',()=>{
 for(const [cmd,args] of [['community-enable',[]],['community-disable',[]],['community-request-table',[uuid,x,y]],['community-confirm',[uuid,'1']],['community-withdraw',[uuid,'0','--confirm']]])
  a.throws(()=>parseCommunityCommand(cmd,args));
 a.deepEqual(parseCommunityCommand('community-request-table',[uuid,y,x,'--confirm']),{method:'requestTableReview',args:[uuid,x,y]});
 a.deepEqual(parseCommunityCommand('community-enable',['--accept-community-sharing-v1']),{method:'setParticipation',args:['enable']});
 a.throws(()=>parseCommunityCommand('community-request-table',[uuid,x,x,'--confirm']));
});
test('read-only page bounds and exact request revision',()=>{
 a.deepEqual(parseCommunityCommand('community-reviews',[]).args,[0,50]);
 a.deepEqual(parseCommunityCommand('community-reviews',['50','25']).args,[50,25]);
 for(const args of [['-1'],['0','101'],['1e2'],['01']])a.throws(()=>parseCommunityCommand('community-reviews',args));
 a.deepEqual(parseCommunityCommand('community-withdraw',[uuid,'2','--confirm']).args,[uuid,2]);
});
test('desktop requests use existing authenticated service without local file data',async()=>{
 const calls=[],env={CAMARODIAG_COMMUNITY_ORIGIN:'https://example.invalid',CAMARODIAG_COMMUNITY_TOKEN:'fixture-token'};
 const fetchImpl=async(url,o)=>{calls.push({url,o});return new Response(JSON.stringify({result:{id:uuid,revision:1,status:'pending_validation',decision:null}}),{headers:{'content-type':'application/json'}});};
 const result=await runCommunityCommand('community-request-table',[uuid,y,x,'--confirm'],{env,fetchImpl});
 a.equal(result.result.status,'pending_validation');
 a.equal(calls[0].url,'https://example.invalid/v1/community/submit');
 a.equal(calls[0].o.headers.Authorization,'Bearer fixture-token');
 a.equal(calls[0].o.redirect,'error');
 a.deepEqual(JSON.parse(calls[0].o.body),{schema:'camarodiag-table-review-request-v1',requestId:uuid,kind:'table_review_request',userConfirmed:true,referenceBindingId:x,candidateBindingId:y});
 a(!JSON.stringify(result).includes('fixture-token'));
});
test('missing consent or changed context prevents use of service result',async()=>{
 const env={CAMARODIAG_COMMUNITY_ORIGIN:'https://example.invalid',CAMARODIAG_COMMUNITY_TOKEN:'fixture-token'};
 let calls=0;
 const fetchImpl=async()=>{calls++;env.CAMARODIAG_COMMUNITY_TOKEN='changed';return new Response(JSON.stringify({result:{enabled:false}}),{headers:{'content-type':'application/json'}});};
 await a.rejects(runCommunityCommand('community-disable',[],{env,fetchImpl}));a.equal(calls,0);
 await a.rejects(runCommunityCommand('community-status',[],{env,fetchImpl}),/context_changed/);a.equal(calls,1);
});
