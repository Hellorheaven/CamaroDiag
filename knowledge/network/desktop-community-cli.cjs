"use strict";
// Explicit desktop operator commands, separate from the chat/model tool set.
// Credential acquisition is delegated to the authenticated desktop host.
const {createContributionClient}=require('./contribution-client.cjs');
const {NOTICE_VERSION}=require('./participation-policy.cjs');
const {projectPermission,projectReview,projectReviewPage,projectReviewDetail}=require('./desktop-community-state.cjs');
const {validateTableReviewRequest,SCHEMA,KIND}=require('./table-review-request.cjs');
const UUID=/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const integer=(s,min,max)=>{if(typeof s!=='string'||! /^(0|[1-9][0-9]*)$/.test(s)||!Number.isSafeInteger(Number(s))||Number(s)<min||Number(s)>max)fail('invalid_request');return Number(s);};
const id=s=>{if(typeof s!=='string'||!UUID.test(s))fail('invalid_request');return s;};
const ACCEPT='--accept-'+NOTICE_VERSION;
const HELP=`Community commands (explicit operator action; not a chat tool):
  community-status
  community-enable ${ACCEPT}
  community-disable --confirm
  community-reviews [offset] [limit]
  community-detail <proposal-uuid>
  community-request-table <request-uuid> <binding-a> <binding-b> --confirm
  community-withdraw <proposal-uuid> <revision> --confirm
  community-confirm <proposal-uuid> <revision> --confirm

Participation notice: opting in permits independently reviewed, generalized
technical contributions to be added to the shared knowledge catalogue.
Account-linked requests stay private. Do not submit personal data, vehicle
captures or third-party files. You can disable participation or withdraw
pending requests; already published generalized knowledge may remain.
A table-review request sends only two generic catalogue binding IDs and a
request UUID; it never submits a local file or authorizes ECU operations.
Use the same UUID after an ambiguous response. Do not automatically retry
with a new UUID. Confirmation is only for an eligible technical review,
not independent documentary validation.

Configure CAMARODIAG_COMMUNITY_ORIGIN and CAMARODIAG_COMMUNITY_TOKEN in
the authenticated host environment. Never supply the bearer on a command
line, in a request JSON file or in a chat. No account login is implemented
by this CLI. No local cache or credentials are persisted.`;
const COMMANDS=new Set(['community-status','community-enable','community-disable','community-reviews','community-detail','community-request-table','community-withdraw','community-confirm']);
function parseCommunityCommand(command,args){
 if(!COMMANDS.has(command)||!Array.isArray(args))fail('invalid_request');
 switch(command){
  case 'community-status':if(!args.length)return {method:'participation',args:[]};break;
  case 'community-enable':if(args.length===1&&args[0]===ACCEPT)return {method:'setParticipation',args:['enable']};break;
  case 'community-disable':if(args.length===1&&args[0]==='--confirm')return {method:'setParticipation',args:['disable']};break;
  case 'community-reviews':if(args.length<=2)return {method:'reviews',args:[args.length?integer(args[0],0,10000):0,args.length===2?integer(args[1],1,100):50]};break;
  case 'community-detail':if(args.length===1)return {method:'detail',args:[id(args[0])]};break;
  case 'community-request-table':
   if(args.length===4&&args[3]==='--confirm'){
    const p=validateTableReviewRequest({schema:SCHEMA,kind:KIND,userConfirmed:true,requestId:id(args[0]),referenceBindingId:args[1],candidateBindingId:args[2]});
    return {method:'requestTableReview',args:[p.requestId,p.referenceBindingId,p.candidateBindingId]};
   }break;
  case 'community-withdraw':
  case 'community-confirm':
   if(args.length===3&&args[2]==='--confirm')return {method:command==='community-withdraw'?'withdraw':'confirm',args:[id(args[0]),integer(args[1],1,Number.MAX_SAFE_INTEGER)]};break;
 }
 fail('explicit_choice_required');
}
function openDesktopCommunityClient({env=process.env,fetchImpl=fetch}={}){
 const origin=env.CAMARODIAG_COMMUNITY_ORIGIN,token=env.CAMARODIAG_COMMUNITY_TOKEN;
 if(typeof token!=='string'||!token)fail('not_authorized');
 const assertCurrent=async()=>{if(env.CAMARODIAG_COMMUNITY_ORIGIN!==origin||env.CAMARODIAG_COMMUNITY_TOKEN!==token)fail('context_changed');};
 const client=createContributionClient({origin,getCredential:async()=>token,assertCurrent,fetchImpl});
 return Object.freeze({client,assertCurrent});
}
async function runCommunityCommand(command,args,options){
 const op=parseCommunityCommand(command,args),{client,assertCurrent}=openDesktopCommunityClient(options);
 if(op.method==='confirm'){
  const detail=projectReviewDetail(await client.detail(op.args[0]),op.args[0]);
  if(!detail.canConfirm||detail.revision!==op.args[1])fail('independent_review_required');
 }
 const raw=await client[op.method](...op.args);
 await assertCurrent();
 const result=['participation','setParticipation'].includes(op.method)?projectPermission(raw):op.method==='reviews'?projectReviewPage(raw,...op.args):
  op.method==='detail'?projectReviewDetail(raw,op.args[0]):projectReview(raw);
 return {schema:'camarodiag-desktop-community-result-v1',operation:command,result};
}
module.exports={HELP,COMMANDS,parseCommunityCommand,runCommunityCommand,openDesktopCommunityClient};
