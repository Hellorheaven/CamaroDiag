"use strict";
// Desktop host adapter, not an automatic uploader. Origin is trusted host
// configuration; chat/model output cannot change it or call these methods.
const {validateProposal}=require('./contribution-flow.cjs');
const {NOTICE_VERSION}=require('./participation-policy.cjs');
const {SCHEMA:TABLE_SCHEMA,KIND:TABLE_KIND,validateTableReviewRequest}=require('./table-review-request.cjs');
const UUID=/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const MAX=256*1024;
const safeErrors=new Set(['not_authorized','participation_disabled','participation_not_admitted','invalid_or_private_text','rate_limit','idempotency_conflict','stale_private_record','stale_review','independent_review_required','not_found','table_review_unavailable','missing_table_reference','invalid_table_review','service_unavailable']);
async function body(r){
 if(!r.body||!/^application\/json\b/i.test(r.headers.get('content-type')??''))fail('invalid_service_response');
 const size=r.headers.get('content-length');if(size!==null&&Number(size)>MAX)fail('invalid_service_response');
 const reader=r.body.getReader(),chunks=[];let total=0;
 try{for(;;){const {done,value}=await reader.read();if(done)break;total+=value.length;if(total>MAX){await reader.cancel();fail('invalid_service_response');}chunks.push(Buffer.from(value));}}
 finally{reader.releaseLock();}
 try{return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks,total)));}catch{fail('invalid_service_response');}
}
function createContributionClient({origin,getCredential,assertCurrent,fetchImpl=fetch,timeoutMs=30000}){
 let url;try{url=new URL(origin);}catch{fail('invalid_community_origin');}
 if(url.protocol!=='https:'||url.username||url.password||url.search||url.hash||url.pathname!=='/'||
    !url.hostname||url.port&&url.port!=='443'||typeof getCredential!=='function'||typeof assertCurrent!=='function'||
    !Number.isInteger(timeoutMs)||timeoutMs<1000||timeoutMs>120000)fail('invalid_community_origin');
 async function request(route,data){
  await assertCurrent();const credential=await getCredential();await assertCurrent();
  if(typeof credential!=='string'||credential.length>8192||!/^[A-Za-z0-9._~+\/=-]+$/.test(credential))fail('not_authorized');
  const json=JSON.stringify(data);if(Buffer.byteLength(json)>16*1024)fail('invalid_payload');
  let r;try{r=await fetchImpl(url.origin+'/v1/community/'+route,{method:'POST',
   headers:{Authorization:'Bearer '+credential,'Content-Type':'application/json','Cache-Control':'no-store'},
   body:json,redirect:'error',signal:AbortSignal.timeout(timeoutMs)});}catch{fail('service_unavailable');}
  const parsed=await body(r);await assertCurrent();
  if(!r.ok)fail(safeErrors.has(parsed?.error)?parsed.error:'service_unavailable');
  if(!parsed||Object.keys(parsed).join(',')!=='result'||!parsed.result||typeof parsed.result!=='object')fail('invalid_service_response');
  return parsed.result;
 }
 function reviewKey(id,revision){if(!UUID.test(id)||!Number.isSafeInteger(revision)||revision<1)fail('invalid_review_response');return {proposalId:id,revision};}
 return Object.freeze({
  participation:()=>request('participation',{}),
  setParticipation:choice=>{if(!['enable','disable'].includes(choice))fail('invalid_participation');return request('participation/change',{choice,noticeVersion:NOTICE_VERSION});},
  // The host creates and retains the exact requestId for explicit retry after
  // an ambiguous response. No retry, persistence or upload occurs automatically.
  submit:proposal=>request('submit',validateProposal(proposal)),
  requestTableReview:(requestId,referenceBindingId,candidateBindingId)=>request('submit',validateTableReviewRequest({
   schema:TABLE_SCHEMA,kind:TABLE_KIND,userConfirmed:true,requestId,referenceBindingId,candidateBindingId
  })),
  reviews:(offset=0,limit=50)=>{if(!Number.isInteger(offset)||offset<0||offset>10000||!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_page');return request('reviews',{offset,limit});},
  detail:id=>{if(!UUID.test(id))fail('invalid_review_response');return request('review/detail',{proposalId:id});},
  confirm:(id,revision)=>request('confirm',reviewKey(id,revision)),
  withdraw:(id,revision)=>request('withdraw',reviewKey(id,revision))
 });
}
module.exports={createContributionClient};
