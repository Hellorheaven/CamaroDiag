"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),http=require('node:http');
const {createContributionHttpHandler}=require('./contribution-http.cjs');
const {createContributionClient}=require('./contribution-client.cjs');
const {NOTICE_VERSION}=require('./participation-policy.cjs');
const {randomUUID}=require('node:crypto');
async function fixture(t){
 const calls=[];
 const make=method=>async(credential,body)=>{
  calls.push({method,credential,body});
  if(credential!=='fixture.token')throw Object.assign(Error('private authentication details'),{code:'not_authorized'});
  if(body?.reject)throw Error('private data must not be reflected');
  return {method};
 };
 const service=Object.fromEntries(['participation','changeParticipation','submit','reviewPage','reviewDetail','confirm','withdraw'].map(m=>[m,make(m)]));
 const server=http.createServer(createContributionHttpHandler({service}));
 await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(0,'127.0.0.1',resolve);});
 t.after(()=>new Promise(resolve=>server.close(resolve)));
 const base='http://127.0.0.1:'+server.address().port;
 const request=(route,body={},header='Bearer fixture.token',method='POST',contentType='application/json')=>fetch(base+route,{
  method,headers:{Authorization:header,'Content-Type':contentType},...(method==='POST'?{body:JSON.stringify(body)}:{})
 });
 return {calls,request};
}
test('only exact POST routes dispatch, with authenticated credential and no reflected data',async t=>{
 const h=await fixture(t);
 const route='/v1/community/participation';
 let r=await h.request(route);assert.equal(r.status,200);assert.equal(r.headers.get('cache-control'),'no-store');
 assert.deepEqual(await r.json(),{result:{method:'participation'}});
 assert.equal((await h.request(route+'?subject=private')).status,404);
 assert.equal((await h.request(route,{},'Bearer fixture.token','GET')).status,404);
 assert.equal((await h.request(route,{actor:'fixture'})).status,400);
 r=await h.request(route,{},'Bearer wrong.token');assert.equal(r.status,401);assert.deepEqual(await r.json(),{error:'not_authorized'});
 r=await h.request('/v1/community/submit',{reject:true});assert.equal(r.status,503);assert.deepEqual(await r.json(),{error:'service_unavailable'});
 assert(!h.calls.some(x=>x.body?.actor));
});
test('body size and media type are bounded before service dispatch',async t=>{
 const h=await fixture(t),route='/v1/community/submit';
 let r=await h.request(route,{text:'x'.repeat(17000)});assert.equal(r.status,413);
 r=await h.request(route,{},'Bearer fixture.token','POST','text/plain');assert.equal(r.status,415);
 r=await h.request(route,{},'invalid');assert.equal(r.status,401);
 assert.equal(h.calls.length,0);
});
test('desktop client uses reviewed TLS origin, fixed routes, no redirects and stable request ID',async()=>{
 const calls=[];let current=true;
 const client=createContributionClient({origin:'https://example.invalid',getCredential:async()=> 'fixture.token',
  assertCurrent:async()=>{if(!current)throw Error('context_changed');},fetchImpl:async(url,request)=>{
   calls.push({url,request});return new Response(JSON.stringify({result:{status:'pending_validation'}}),{status:200,headers:{'Content-Type':'application/json'}});
  }});
 const p={schema:'camarodiag-contribution-v2',requestId:randomUUID(),kind:'repair_confirmed',userConfirmed:true,
  vehicle:{make:'Fixture',model:'X',year:2013,engine:'LFX',market:'Europe',module:'ECM'},dtcs:['P0300'],
  referenceIds:['fixture.ref'],observation:'Synthetic observation',resolution:'Synthetic resolution'};
 await client.setParticipation('enable');await client.submit(p);await client.submit(p);
 assert.equal(calls[0].url,'https://example.invalid/v1/community/participation/change');
 assert.deepEqual(JSON.parse(calls[0].request.body),{choice:'enable',noticeVersion:NOTICE_VERSION});
 assert(calls.every(c=>c.request.redirect==='error'&&c.request.headers.Authorization==='Bearer fixture.token'));
 assert.equal(calls[1].request.body,calls[2].request.body);
 assert.throws(()=>client.submit({...p,vehicle:{...p.vehicle,vin:'fixture'}}),/invalid_payload/);
 current=false;await assert.rejects(client.participation(),/context_changed/);assert.equal(calls.length,3);
 for(const origin of ['http://example.invalid','https://user@example.invalid','https://example.invalid/path','https://example.invalid?x=1'])
  assert.throws(()=>createContributionClient({origin,getCredential:async()=>'',assertCurrent:()=>{}}),/invalid_community_origin/);
});
