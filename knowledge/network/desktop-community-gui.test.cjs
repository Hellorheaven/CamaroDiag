"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {startCommunityGui}=require('./desktop-community-gui.cjs');
const id='00000000-0000-4000-8000-000000000001',x='asset-ref.'+'a'.repeat(64),y='asset-ref.'+'b'.repeat(64);
const report={schema:'camarodiag-documentary-target-list-v1',truncated:false,compatibilityConfirmed:false,publicationAuthorized:false,
 targets:[{referenceBindingId:x,candidateBindingId:y,existingTableCount:1,sharedSourceCount:1,controllerFamilies:['Fixture'],modules:['ECM'],osIds:['OS'],compatibilityConfirmed:false}]};
async function harness(t){
 let enabled=false,revision=1,current=true;const calls=[];
 let row={id,revision:1,status:'pending_validation',decision:null,secret:'must-not-expose'};
 const technical={kind:'repair_confirmed',vehicle:{make:'Fixture',model:'Model',year:2013,engine:'Engine',market:'EU',module:'ECM'},dtcs:['P0300'],referenceIds:[],observation:'Synthetic observation',resolution:'Synthetic resolution'};
 const client={participation:async()=>({enabled,noticeVersion:'community-sharing-v1',revision,cancellationPending:0}),
 setParticipation:async choice=>{calls.push(['participation',choice]);enabled=choice==='enable';revision++;},
 requestTableReview:async(...args)=>{calls.push(['submit',...args]);return row;},
 reviews:async()=>({items:[row],nextOffset:null}),detail:async()=>({...row,technical}),confirm:async(...args)=>{calls.push(['confirm',...args]);row={...row,revision:row.revision+1,status:'pending_validation',decision:null};return row;},withdraw:async(...args)=>{calls.push(['withdraw',...args]);row={...row,revision:2,status:'withdrawn'};return row;}};
 const session=await startCommunityGui({client,assertCurrent:async()=>{if(!current)throw Object.assign(Error('private'),{code:'context_changed'});},report,language:'en',sequence:10});
 t.after(async()=>{session.close();await session.done;});
 const u=new URL(session.url),origin=u.origin,token=u.hash.slice(1);
 const post=(route,body={},headers={})=>fetch(origin+'/api/'+route,{method:'POST',headers:{Origin:origin,Authorization:'Bearer '+token,'Content-Type':'application/json',...headers},body:JSON.stringify(body)});
 return {session,origin,token,post,calls,change:()=>{current=false;},setRow:r=>{row=r;}};
}
test('local GUI protects authenticated routes and never sends service token or account data',async t=>{
 const h=await harness(t),html=await(await fetch(h.origin)).text();
 a(!html.includes(h.token));a(!html.includes(x));
 a.equal((await h.post('status',{}, {Origin:'https://example.invalid'})).status,403);
 a.equal((await h.post('status',{}, {Authorization:'Bearer invalid'})).status,403);
 a.equal((await fetch(h.origin+'/api/status')).status,404);
 const js=await(await fetch(h.origin+'/app.js')).text();a(js.includes('history.replaceState'));a(!js.includes('innerHTML'));a(!js.includes('localStorage'));
});
test('explicit participation, canonical request, stable retry and revision-gated withdrawal',async t=>{
 const h=await harness(t);
 a.equal((await h.post('submit',{index:0,confirmed:true})).status,400);
 a.equal((await h.post('participation',{choice:'enable',noticeVersion:'community-sharing-v1',confirmed:false})).status,400);
 a.equal((await h.post('participation',{choice:'enable',noticeVersion:'community-sharing-v1',confirmed:true})).status,200);
 const status=await(await h.post('status')).json(),uuid=status.targets[0].requestId;
 a.equal((await h.post('submit',{index:0,confirmed:true,bindingId:x})).status,400);
 a.equal((await h.post('submit',{index:1,confirmed:true})).status,400);
 const result=await(await h.post('submit',{index:0,confirmed:true})).json();
 a.equal(result.status,'pending_validation');a(!Object.hasOwn(result,'secret'));
 await h.post('submit',{index:0,confirmed:true});
 a.deepEqual(h.calls.filter(c=>c[0]==='submit'),[['submit',uuid,x,y]]);
 const page=await(await h.post('reviews',{offset:0})).json();a(!Object.hasOwn(page.items[0],'secret'));
 a.equal((await h.post('withdraw',{id,revision:2,confirmed:true})).status,400);
 a.equal((await(await h.post('withdraw',{id,revision:1,confirmed:true})).json()).status,'withdrawn');
 a.equal((await h.post('close')).status,200);await h.session.done;
});
test('changed host authentication closes session rather than exposing stale account status',async t=>{
 const h=await harness(t);h.change();
 const r=await h.post('status');a.equal(r.status,409);a.deepEqual(await r.json(),{error:'context_changed'});await h.session.done;
});

test('technical confirmation requires opened current detail; documentary review never becomes confirmable',async t=>{
 const h=await harness(t);
 h.setRow({id,revision:2,status:'approval_required',decision:{decision:'approval_required',reviewRoute:'technical',userApprovalCanResolve:true,executionAuthorized:false}});
 await h.post('reviews',{offset:0});
 a.equal((await h.post('confirm',{id,revision:2,confirmed:true})).status,400);
 const detail=await(await h.post('detail',{id,revision:2})).json();
 a.equal(detail.canConfirm,true);a.equal(detail.technical.observation,'Synthetic observation');
 a.equal((await h.post('confirm',{id,revision:2,confirmed:true})).status,200);
 a.equal(h.calls.filter(c=>c[0]==='confirm').length,1);
 h.setRow({id,revision:4,status:'approval_required',decision:{decision:'approval_required',reviewRoute:'documentary_table_review',userApprovalCanResolve:false,executionAuthorized:false}});
 await h.post('reviews',{offset:0});
 const independent=await(await h.post('detail',{id,revision:4})).json();a.equal(independent.canConfirm,false);
 a.equal((await h.post('confirm',{id,revision:4,confirmed:true})).status,400);
});
