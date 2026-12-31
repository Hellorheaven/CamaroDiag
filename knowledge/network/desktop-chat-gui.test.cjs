"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),http=require('node:http');
const {startChatGui}=require('./desktop-chat-gui.cjs');
const {createKnowledgeChat}=require('./knowledge-chat.cjs');
const {createRankingRouter}=require('./knowledge-model-router.cjs');
const {createOrchestrator}=require('./knowledge-orchestrator.cjs');
const {standardize}=require('./diagnostic-standard.cjs');
const vehicle={make:'Fixture',model:'X',year:2013,engine:'LFX'};
const source={id:'fixture.source',url:'https://example.invalid/ref'};
function makeChat(localModel,options={}){
 const corpus={schema:'camarodiag-knowledge-seed-v1',revision:7,sources:[source],entries:[{id:'fixture.p0300',...vehicle,topic:'dtc:P0300',text:'Synthetic documentary lead',source_ids:[source.id],execution_authorized:false}]};
 corpus.entries=standardize(corpus);
 return createKnowledgeChat({orchestrator:createOrchestrator(corpus),vehicle,language:'fr',localModel,...options});
}
async function harness(t,options={}){
 const chat=options.chat??makeChat(null);
 const session=await startChatGui({chat,language:'fr',sequence:7,scopeLabel:'Fixture · X · 2013 · LFX',...options});
 const u=new URL(session.url),token=u.hash.slice(1),origin=u.origin;
 t.after(async()=>{session.close();await session.done;});
 const post=(route,body={},overrides={})=>fetch(origin+'/api/'+route,{method:'POST',
  headers:{Origin:origin,Authorization:'Bearer '+token,'Content-Type':'application/json',...overrides},
  body:JSON.stringify(body)});
 return {session,token,origin,post,chat};
}
test('static interface is local-only, no session secret or data without authorized POST',async t=>{
 const h=await harness(t);
 assert.equal(new URL(h.session.url).hostname,'127.0.0.1');
 const r=await fetch(h.origin);
 assert.equal(r.status,200);assert.equal(r.headers.get('x-frame-options'),'DENY');
 assert(r.headers.get('content-security-policy').includes("default-src 'none'"));
 const html=await r.text();assert(!html.includes(h.token));assert(!html.includes('Fixture ·'));
 const js=await(await fetch(h.origin+'/app.js')).text();
 assert(js.includes("history.replaceState"));assert(js.includes("createTextNode"));
 assert(!js.includes('innerHTML'));assert(!js.includes('localStorage'));assert(!js.includes('sessionStorage'));
 assert.equal((await h.post('status',{}, {Authorization:'Bearer invalid'})).status,403);
 assert.equal((await h.post('status',{}, {Origin:'https://example.invalid'})).status,403);
 assert.equal((await h.post('status',{}, {'Sec-Fetch-Site':'cross-site'})).status,403);
 assert.equal((await fetch(h.origin+'/api/status')).status,404);
 assert.equal((await h.post('status?token='+h.token)).status,404);
 const wrongHost=await new Promise((resolve,reject)=>{
  const req=http.request(h.origin,{headers:{Host:'example.invalid'}},res=>{res.resume();resolve(res.statusCode);});
  req.on('error',reject);req.end();
 });
 assert.equal(wrongHost,403);
});
test('graphical chat keeps documentary evidence, resets and closes explicitly',async t=>{
 const h=await harness(t);
 const status=await(await h.post('status')).json();
 assert.equal(status.sequence,7);assert.equal(status.modelConfigured,false);
 const answer=await(await h.post('ask',{question:'Que signifie P0300 ?'})).json();
 assert.equal(answer.turn,1);assert.equal(answer.executionAuthorized,false);
 assert.equal(answer.publicationAuthorized,false);assert(answer.text.includes('Synthetic documentary lead'));
 assert(answer.text.includes('fixture.source'));
 const sources=await(await h.post('ask',{question:'Sources'})).json();assert(sources.text.includes('fixture.source'));
 assert.equal((await h.post('ask',{question:'private@example.invalid'})).status,400);
 assert.equal((await h.post('ask',{question:'x'.repeat(513)})).status,400);
 assert.equal((await h.post('ask',{question:'P0300',path:'/private/file'})).status,400);
 assert.equal((await h.post('status',{extra:'x'.repeat(5000)})).status,400);
 assert.equal((await h.post('reset')).status,200);
 const blank=await(await h.post('ask',{question:'Sources'})).json();assert.equal(blank.turn,1);assert(!blank.text.includes('fixture.source'));
 assert.equal((await h.post('close')).status,200);await h.session.done;
 await assert.rejects(h.chat.ask('P0300'),/chat_closed/);
});
test('changed signed cache invalidates the entire local browser session',async t=>{
 let current=true;
 const h=await harness(t,{assertCurrent:async()=>{if(!current)throw Object.assign(Error('private path'),{code:'context_changed'});}});
 assert.equal((await h.post('status')).status,200);current=false;
 const r=await h.post('ask',{question:'P0300'});assert.equal(r.status,409);
 assert.deepEqual(await r.json(),{error:'context_changed'});await h.session.done;
});
test('concurrent request and model failure never erase the local result',async t=>{
 let enter,release;
 const entered=new Promise(r=>{enter=r;});
 const model={draft:async()=>{enter();await new Promise(r=>{release=r;});throw Error('private model failure');}};
 const h=await harness(t,{chat:makeChat(model),modelConfigured:true});
 const first=h.post('ask',{question:'P0300'});await entered;
 assert.equal((await h.post('ask',{question:'P0301'})).status,409);
 release();
 const answer=await(await first).json();
 assert(answer.text.includes('Synthetic documentary lead'));assert(!answer.text.includes('private model failure'));
 assert(answer.text.includes('Modèle local indisponible'));
});

test('graphical ranking reports actual provider and quota without exposing credentials or model payload',async t=>{
 let calls=0;
 const provider=createRankingRouter({maxCloudCalls:1,cloud:{name:'gemini',provider:{external:true,select:async p=>{calls++;return {selected:p.candidates.map(c=>c.token),checks:['consult_documented_sources']};}}}});
 const chat=makeChat(null,{rankingProvider:provider,allowExternalRanking:true});
 const h=await harness(t,{chat,rankingMode:'auto',rankingCloud:true});
 const status=await(await h.post('status')).json();
 assert.equal(status.rankingMode,'auto');assert.equal(status.rankingCloud,true);
 assert.equal((await h.post('ask',{question:'P0300',provider:'openai'})).status,400);
 const a=await(await h.post('ask',{question:'P0300'})).json();
 assert(a.text.includes('Gemini Cloud'));assert(a.text.includes('Appels cloud : 1 / 1'));assert(a.text.includes('Synthetic documentary lead'));
 assert.equal(a.executionAuthorized,false);assert.equal(a.publicationAuthorized,false);
 assert.equal((await h.post('reset')).status,200);
 const b=await(await h.post('ask',{question:'P0300'})).json();
 assert(b.text.includes('plafond atteint'));assert(b.text.includes('Repli documentaire'));assert.equal(calls,1);
});
