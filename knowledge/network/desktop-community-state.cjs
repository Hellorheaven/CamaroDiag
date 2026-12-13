"use strict";
// Shared projection for explicit native desktop operator interfaces.
// No arbitrary server fields, account records, raw errors or credentials.
const {NOTICE_VERSION}=require('./participation-policy.cjs');
const {validateProposal}=require('./contribution-flow.cjs');
const {SCHEMA:TABLE_SCHEMA,KIND:TABLE_KIND}=require('./table-review-request.cjs');
const UUID=/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const statuses=new Set(['pending_validation','approval_required','auto_accepted','publication_review','published','documentary_resolved','withdrawal_pending','withdrawn','rejected']);
const routes=new Set(['technical','documentary_table_review','independent_assessment','privacy_remediation','rights_review']);
const fail=()=>{throw Object.assign(Error('invalid_service_response'),{code:'invalid_service_response'});};
const integer=(n,min,max=Number.MAX_SAFE_INTEGER)=>Number.isSafeInteger(n)&&n>=min&&n<=max;
function projectPermission(p){
 if(typeof p?.enabled!=='boolean'||p.noticeVersion!==NOTICE_VERSION||!integer(p.revision,0)||!integer(p.cancellationPending,0,10000)||
    p.enabled&&p.revision===0)fail();
 return {enabled:p.enabled,noticeVersion:NOTICE_VERSION,revision:p.revision,cancellationPending:p.cancellationPending};
}
function projectReview(r){
 if(typeof r?.id!=='string'||!UUID.test(r.id)||!integer(r.revision,1)||!statuses.has(r.status))fail();
 const d=r.decision,route=d?.reviewRoute??null;
 if(route!==null&&!routes.has(route))fail();
 if(d!=null&&d.executionAuthorized!==false)fail();
 const canConfirm=r.status==='approval_required'&&route==='technical'&&d?.userApprovalCanResolve===true;
 if(r.status==='approval_required'&&(d?.decision!=='approval_required'||!route||typeof d.userApprovalCanResolve!=='boolean'||
    d.userApprovalCanResolve!==(route==='technical')))fail();
 const row={id:r.id,revision:r.revision,status:r.status,route,canConfirm};
 if(r.status==='documentary_resolved'){
  if(d?.decision!=='documentary_resolved'||d.evidenceStatus!=='documentary_coverage'||route!==null||
     d.userApprovalCanResolve!==false||!integer(d.sequence,1)||!integer(d.addedTableCount,1,128))fail();
  row.sequence=d.sequence;row.addedTableCount=d.addedTableCount;
 }
 return row;
}
function projectReviewPage(page,offset,limit){
 if(!integer(offset,0,10000)||!integer(limit,1,100)||!Array.isArray(page?.items)||page.items.length>limit||
    !(page.nextOffset===null||page.items.length===limit&&page.nextOffset===offset+page.items.length&&integer(page.nextOffset,1,10000)))fail();
 const items=page.items.map(projectReview);
 if(new Set(items.map(x=>x.id)).size!==items.length)fail();
 return {items,nextOffset:page.nextOffset};
}
function projectReviewDetail(raw,expectedId){
 const row=projectReview(raw);
 if(row.id!==expectedId||!raw.technical||Object.getPrototypeOf(raw.technical)!==Object.prototype)fail();
 const {technical}=raw;
 let validated;
 try{
  // Reuse the server's exact technical contract, with a temporary UUID
  // solely for validation. No client assertion or payload is submitted.
  validated=validateProposal({...technical,schema:technical.kind===TABLE_KIND?TABLE_SCHEMA:'camarodiag-contribution-v2',
   requestId:row.id,userConfirmed:true});
 }catch{fail();}
 const {schema,requestId,userConfirmed,...clean}=validated;
 // Do not display extra fields injected alongside the allowed payload.
 if(Object.keys(technical).sort().join(',')!==Object.keys(clean).sort().join(','))fail();
 if(clean.kind===TABLE_KIND&&row.canConfirm)fail();
 return {...row,technical:clean};
}
module.exports={projectPermission,projectReview,projectReviewPage,projectReviewDetail};
