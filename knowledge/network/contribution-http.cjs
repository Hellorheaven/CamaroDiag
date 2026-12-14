"use strict";
// HTTP adapter for an explicitly provisioned private service. Mount behind
// trusted HTTPS termination, with request limits and access-log redaction.
// No arbitrary method dispatch, CORS, credential in query, or raw error text.
const MAX_BODY=16*1024,MAX_RESPONSE=256*1024;
const fail=code=>{throw Object.assign(Error(code),{code});};
const plain=x=>x&&Object.getPrototypeOf(x)===Object.prototype;
const exact=(x,keys)=>plain(x)&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
const routes=Object.freeze({
 '/v1/community/participation':{method:'participation',empty:true},
 '/v1/community/participation/change':{method:'changeParticipation'},
 '/v1/community/submit':{method:'submit'},
 '/v1/community/reviews':{method:'reviewPage'},
 '/v1/community/review/detail':{method:'reviewDetail'},
 '/v1/community/confirm':{method:'confirm'},
 '/v1/community/withdraw':{method:'withdraw'}
});
const statusByError=Object.freeze({
 not_authorized:401,participation_disabled:403,participation_not_admitted:409,publication_not_admitted:403,
 invalid_payload:400,invalid_confirmation:400,invalid_or_private_text:400,invalid_list:400,invalid_year:400,
 invalid_participation:400,explicit_choice_required:400,invalid_review_response:400,invalid_page:400,
 invalid_request:400,invalid_content_type:415,body_too_large:413,rate_limit:429,
 idempotency_conflict:409,stale_private_record:409,stale_review:409,independent_review_required:409,
 table_review_unavailable:503,missing_table_reference:409,invalid_table_review:400,
 not_found:404,private_store_full:503,private_store_write_uncertain:503,private_store_closed:503
});
function reply(res,status,data){
 const b=Buffer.from(JSON.stringify(data));if(b.length>MAX_RESPONSE)return reply(res,503,{error:'service_unavailable'});
 res.writeHead(status,{'Content-Type':'application/json; charset=utf-8','Content-Length':String(b.length),
  'Cache-Control':'no-store','Pragma':'no-cache','X-Content-Type-Options':'nosniff','Connection':'close'});
 res.end(b);
}
async function readBody(req){
 if(!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(req.headers['content-type']??''))fail('invalid_content_type');
 const declared=req.headers['content-length'];
 if(typeof declared!=='string'||!/^[0-9]{1,6}$/.test(declared)||Number(declared)<2||req.headers['transfer-encoding'])fail('invalid_request');
 const n=Number(declared);if(n>MAX_BODY)fail('body_too_large');
 const b=Buffer.alloc(n);let offset=0;
 try{
  for await(const chunk of req){if(!Buffer.isBuffer(chunk)||chunk.length>n-offset)fail('body_too_large');chunk.copy(b,offset);offset+=chunk.length;}
  if(offset!==n)fail('invalid_request');
  let body;try{body=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(b));}catch{fail('invalid_request');}
  if(!plain(body))fail('invalid_request');return body;
 }finally{b.fill(0);}
}
function createContributionHttpHandler({service,releaseService,maxConcurrent=16}){
 if(!service||Object.values(routes).some(r=>typeof service[r.method]!=='function')||!Number.isInteger(maxConcurrent)||maxConcurrent<1||maxConcurrent>128)fail('invalid_http_config');
 const admittedRoutes={...routes};
 if(releaseService!==undefined){
  if(typeof releaseService.head!=='function'||typeof releaseService.key!=='function')fail('invalid_http_config');
  admittedRoutes['/v1/knowledge/head']={method:'head',empty:true,release:true};
  admittedRoutes['/v1/knowledge/key']={method:'key',release:true};
 }
 let active=0;
 return async function handle(req,res){
  if(req.method!=='POST'||!Object.hasOwn(admittedRoutes,req.url)){req.resume();return reply(res,404,{error:'not_found'});}
  if(active>=maxConcurrent){req.resume();return reply(res,503,{error:'service_unavailable'});}
  active++;
  try{
   // The bearer is opaque here. The service's trusted authentication adapter
   // must verify signature, audience, issuer, expiry, revocation and account.
   const header=req.headers.authorization;
   const match=typeof header==='string'&&header.length<=8192?/^Bearer ([A-Za-z0-9._~+\/=-]+)$/.exec(header):null;
   if(!match)fail('not_authorized');
   const body=await readBody(req),route=admittedRoutes[req.url];
   if(route.empty&&!exact(body,[]))fail('invalid_request');
   const result=await (route.release?releaseService:service)[route.method](match[1],body);
   reply(res,200,{result});
  }catch(e){
   // Never reflect request values, stack traces, IDs, secrets or Git responses.
   const code=e?.code??e?.message;
   const safe=Object.hasOwn(statusByError,code)?code:'service_unavailable';
   if(!res.headersSent&&!res.destroyed){req.resume();reply(res,statusByError[safe]??503,{error:safe});}
  }finally{active--;}
 };
}
module.exports={createContributionHttpHandler};
