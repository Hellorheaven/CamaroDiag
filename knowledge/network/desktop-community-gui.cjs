"use strict";
// Separate, explicitly opened local community interface. Only the trusted
// native host possesses service credentials. The browser has an ephemeral
// loopback session token and may select only precomputed catalogue targets.
const http=require('node:http'),crypto=require('node:crypto'),fs=require('node:fs/promises'),path=require('node:path');
const {NOTICE_VERSION}=require('./participation-policy.cjs');
const MAX_BODY=4096,MAX_RESULT=256*1024;
const ID=/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const BINDING=/^asset-ref\.[a-f0-9]{64}$/;
const {projectPermission:permission,projectReview:review,projectReviewPage,projectReviewDetail}=require('./desktop-community-state.cjs');
const fail=code=>{throw Object.assign(Error(code),{code});};
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
const integer=(n,min,max=Number.MAX_SAFE_INTEGER)=>Number.isSafeInteger(n)&&n>=min&&n<=max;
const label=s=>typeof s==='string'&&s.length>=1&&s.length<=96&&!/[\p{C}]|@|https?:\/\/|\b[A-HJ-NPR-Z0-9]{17}\b/iu.test(s);
function targetsForSession(report){
 if(report?.schema!=='camarodiag-documentary-target-list-v1'||!Array.isArray(report.targets)||report.targets.length>12||
    typeof report.truncated!=='boolean'||report.compatibilityConfirmed!==false||report.publicationAuthorized!==false)fail('invalid_catalogue_targets');
 return report.targets.map((t,index)=>{
  if(!BINDING.test(t.referenceBindingId)||!BINDING.test(t.candidateBindingId)||t.referenceBindingId===t.candidateBindingId||
     !integer(t.existingTableCount,0,128)||!integer(t.sharedSourceCount,1,10000)||
     !integer(t.intermediateObjectCount??0,0,10000)||t.compatibilityConfirmed!==false||
     ![t.controllerFamilies,t.modules,t.osIds].every(x=>Array.isArray(x)&&x.length>=1&&x.length<=128&&x.every(label)))fail('invalid_catalogue_targets');
  return {index,referenceBindingId:t.referenceBindingId,candidateBindingId:t.candidateBindingId,existingTableCount:t.existingTableCount,
   sharedSourceCount:t.sharedSourceCount,intermediateObjectCount:t.intermediateObjectCount??0,controllerFamilies:t.controllerFamilies.slice(),modules:t.modules.slice(),osIds:t.osIds.slice(),
   requestId:crypto.randomUUID()};
 });
}
const headers={'Cache-Control':'no-store, max-age=0','Pragma':'no-cache','X-Content-Type-Options':'nosniff',
 'X-Frame-Options':'DENY','Referrer-Policy':'no-referrer','Cross-Origin-Resource-Policy':'same-origin','Cross-Origin-Opener-Policy':'same-origin',
 'Content-Security-Policy':"default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
 'Permissions-Policy':'camera=(), microphone=(), geolocation=(), usb=()'};
function reply(res,status,type,body){
 if(res.destroyed||res.headersSent)return;
 const b=Buffer.isBuffer(body)?body:Buffer.from(body);
 res.writeHead(status,{...headers,'Content-Type':type,'Content-Length':String(b.length),'Connection':'close'});res.end(b);
}
function json(res,status,body){
 const b=Buffer.from(JSON.stringify(body));
 if(b.length>MAX_RESULT)return reply(res,503,'application/json; charset=utf-8','{"error":"result_too_large"}');
 reply(res,status,'application/json; charset=utf-8',b);
}
async function readBody(req){
 const n=req.headers['content-length'];
 if(req.headers['content-type']!=='application/json'||typeof n!=='string'||!/^[0-9]{1,4}$/.test(n)||Number(n)<2||Number(n)>MAX_BODY||req.headers['transfer-encoding'])fail('invalid_request');
 const b=Buffer.alloc(Number(n));let i=0;
 try{for await(const chunk of req){if(!Buffer.isBuffer(chunk)||chunk.length>b.length-i)fail('invalid_request');chunk.copy(b,i);i+=chunk.length;}
  if(i!==b.length)fail('invalid_request');return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(b));}
 finally{b.fill(0);}
}
async function startCommunityGui({client,assertCurrent,report,language,sequence,idleMs=15*60*1000}){
 if(!client||!['participation','setParticipation','requestTableReview','reviews','withdraw','detail','confirm'].every(k=>typeof client[k]==='function')||
    typeof assertCurrent!=='function'||!['fr','en'].includes(language)||!integer(sequence,1)||!integer(idleMs,1000,60*60*1000))fail('invalid_gui_config');
 const targets=targetsForSession(report),byIndex=new Map(targets.map(t=>[t.index,t])),reviewed=new Map(),submitted=new Map(),openedDetails=new Map();
 const assets=new Map();
 for(const [url,name,type] of [['/','desktop-community.html','text/html; charset=utf-8'],['/app.js','desktop-community.js','text/javascript; charset=utf-8'],['/app.css','desktop-chat.css','text/css; charset=utf-8']]){
  const data=await fs.readFile(path.join(__dirname,name));if(data.length>65536)fail('invalid_gui_assets');assets.set(url,{type,data});
 }
 const token=crypto.randomBytes(32).toString('base64url'),secret=Buffer.from(token);
 let host,origin,closed=false,busy=false,timer,settled,started=false;
 const done=new Promise(r=>{settled=r;});
 function close(){if(closed)return;closed=true;clearTimeout(timer);secret.fill(0);reviewed.clear();submitted.clear();openedDetails.clear();if(started){server.close(()=>settled());server.closeAllConnections();}else settled();}
 function touch(){clearTimeout(timer);timer=setTimeout(close,idleMs);timer.unref();}
 function authorized(req){
  const supplied=req.headers.authorization;
  if(typeof supplied!=='string'||!/^Bearer [A-Za-z0-9_-]{43}$/.test(supplied))return false;
  const b=Buffer.from(supplied.slice(7));try{return crypto.timingSafeEqual(b,secret);}finally{b.fill(0);}
 }
 const allowedRoutes=new Set(['/api/status','/api/participation','/api/submit','/api/reviews','/api/detail','/api/confirm','/api/withdraw','/api/close']);
 const safe=new Set(['not_authorized','participation_disabled','participation_not_admitted','rate_limit','idempotency_conflict','stale_private_record','stale_review','independent_review_required','missing_table_reference','table_review_unavailable','service_unavailable']);
 const server=http.createServer({maxHeaderSize:8192,requestTimeout:10000,headersTimeout:5000},async(req,res)=>{
  try{
   if(closed||req.socket.remoteAddress!=='127.0.0.1'||req.headers.host!==host){req.resume();return json(res,403,{error:'forbidden'});}
   if(req.method==='GET'&&assets.has(req.url)){
    if(req.headers['sec-fetch-site']==='cross-site'){req.resume();return json(res,403,{error:'forbidden'});}
    req.resume();const r=assets.get(req.url);return reply(res,200,r.type,r.data);
   }
   if(req.method!=='POST'||!allowedRoutes.has(req.url)){req.resume();return json(res,404,{error:'not_found'});}
   if(req.headers.origin!==origin||req.headers['sec-fetch-site']&&req.headers['sec-fetch-site']!=='same-origin'||!authorized(req)){
    req.resume();return json(res,403,{error:'forbidden'});}
   const data=await readBody(req);touch();
   if(req.url==='/api/close'){
    if(!exact(data,[]))fail('invalid_request');
    res.once('finish',()=>setImmediate(close));return json(res,200,{closed:true});
   }
   if(busy)return json(res,409,{error:'busy'});
   busy=true;
   try{
    await assertCurrent();if(closed)fail('context_changed');
    let result;
    switch(req.url){
     case '/api/status':
      if(!exact(data,[]))fail('invalid_request');
      result={language,sequence,noticeVersion:NOTICE_VERSION,permission:permission(await client.participation()),truncated:report.truncated,targets:targets.map(t=>({...t,submitted:submitted.has(t.index)}))};break;
     case '/api/participation':
      if(!exact(data,['choice','noticeVersion','confirmed'])||!['enable','disable'].includes(data.choice)||data.noticeVersion!==NOTICE_VERSION||data.confirmed!==true)fail('invalid_request');
      await client.setParticipation(data.choice);
      result=permission(await client.participation());break;
     case '/api/submit':{
      if(!exact(data,['index','confirmed'])||!integer(data.index,0,11)||data.confirmed!==true||!byIndex.has(data.index))fail('invalid_request');
      const t=byIndex.get(data.index),p=permission(await client.participation());
      if(!p.enabled||p.cancellationPending)fail('participation_disabled');
      if(submitted.has(t.index)){result=submitted.get(t.index);break;}
      result=review(await client.requestTableReview(t.requestId,t.referenceBindingId,t.candidateBindingId));
      submitted.set(t.index,result);reviewed.set(result.id,result);break;
     }
     case '/api/reviews':{
      if(!exact(data,['offset'])||!integer(data.offset,0,10000))fail('invalid_request');
      const page=projectReviewPage(await client.reviews(data.offset,25),data.offset,25);
      if(data.offset===0){reviewed.clear();openedDetails.clear();}
      for(const row of page.items)reviewed.set(row.id,row);
      result=page;break;
     }
     case '/api/detail':{
      if(!exact(data,['id','revision'])||!ID.test(data.id)||!integer(data.revision,1))fail('invalid_request');
      const known=reviewed.get(data.id);
      if(!known||known.revision!==data.revision)fail('stale_review');
      const detail=projectReviewDetail(await client.detail(data.id),data.id);
      if(detail.revision!==known.revision)fail('stale_review');
      openedDetails.set(detail.id,detail);result=detail;break;
     }
     case '/api/confirm':{
      if(!exact(data,['id','revision','confirmed'])||data.confirmed!==true||!ID.test(data.id)||!integer(data.revision,1))fail('invalid_request');
      const known=openedDetails.get(data.id);
      if(!known?.canConfirm||known.revision!==data.revision)fail('independent_review_required');
      const current=projectReviewDetail(await client.detail(data.id),data.id);
      if(!current.canConfirm||current.revision!==known.revision)fail('stale_review');
      result=review(await client.confirm(data.id,data.revision));reviewed.set(result.id,result);openedDetails.delete(data.id);break;
     }
     case '/api/withdraw':{
      if(!exact(data,['id','revision','confirmed'])||data.confirmed!==true||!ID.test(data.id)||!integer(data.revision,1))fail('invalid_request');
      const row=reviewed.get(data.id);
      if(!row||row.revision!==data.revision||['published','documentary_resolved','withdrawn','rejected'].includes(row.status))fail('stale_review');
      result=review(await client.withdraw(data.id,data.revision));reviewed.set(result.id,result);openedDetails.delete(data.id);break;
     }
    }
    await assertCurrent();if(closed)fail('context_changed');
    return json(res,200,result);
   }catch(e){
    if(e?.code==='context_changed'||closed){res.once('finish',()=>setImmediate(close));return json(res,409,{error:'context_changed'});}
    return json(res,400,{error:safe.has(e?.code)?e.code:'operation_unavailable'});
   }finally{busy=false;}
  }catch{req.resume();json(res,400,{error:'invalid_request'});}
 });
 server.maxConnections=8;server.keepAliveTimeout=1000;server.maxRequestsPerSocket=1;server.on('clientError',(_,socket)=>socket.destroy());
 try{await assertCurrent();await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(0,'127.0.0.1',()=>{server.removeListener('error',reject);resolve();});});
  started=true;host='127.0.0.1:'+server.address().port;origin='http://'+host;server.on('error',close);touch();
  return Object.freeze({url:origin+'/#'+token,close,done});
 }catch(e){close();throw e;}
}
module.exports={startCommunityGui};
