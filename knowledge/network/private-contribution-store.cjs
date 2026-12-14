"use strict";
// Single-host, server-only encrypted quarantine. Never locate it inside a
// checkout or shared Knowledge directory. No payload, subject or timestamp
// leaves this store except through the independently reviewed bridge.
const fs=require('node:fs/promises'),path=require('node:path'),crypto=require('node:crypto');
const {validateProposal}=require('./contribution-flow.cjs');
const {SCHEMA:TABLE_SCHEMA,tableReviewTarget}=require('./table-review-request.cjs');
const {validateBaseline}=require('./table-review-coverage.cjs');
const {NOTICE_VERSION,PURPOSE,participationAllowed}=require('./participation-policy.cjs');
const {buildSharedKnowledge}=require('./publication-privacy.cjs');
const {validateDefinitionPatch}=require('./community-definitions.cjs');
const UUID=/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const MAX=16*1024*1024,DAY=86400000,MAX_ROWS=10000;
const AAD=Buffer.from('camarodiag-private-contribution-store-v1');
const fail=code=>{throw Object.assign(Error(code),{code});};
const clone=structuredClone;
const digest=p=>crypto.createHash('sha256').update(JSON.stringify(p)).digest('hex');
const subjectOk=s=>typeof s==='string'&&s.length>0&&s.length<=512&&!/[\x00-\x1f\x7f]/.test(s);
const timeOk=t=>Number.isSafeInteger(t)&&t>0;
const statusOf=r=>({id:r.id,revision:r.revision,status:r.status,decision:r.decision??null});
const empty=()=>({schema:1,participation:[],proposals:[],outbox:[]});
function encrypt(state,key){
 const plain=Buffer.from(JSON.stringify(state));try{
  if(plain.length>MAX)fail('private_store_full');
  const nonce=crypto.randomBytes(12),c=crypto.createCipheriv('aes-256-gcm',key,nonce);c.setAAD(AAD);
  return Buffer.concat([Buffer.from([1]),nonce,c.update(plain),c.final(),c.getAuthTag()]);
 }finally{plain.fill(0);}
}
function decrypt(bytes,key){
 if(bytes.length<30||bytes.length>MAX+29||bytes[0]!==1)fail('invalid_private_store');
 let plain;try{
  const c=crypto.createDecipheriv('aes-256-gcm',key,bytes.subarray(1,13));c.setAAD(AAD);c.setAuthTag(bytes.subarray(-16));
  plain=Buffer.concat([c.update(bytes.subarray(13,-16)),c.final()]);
  const s=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(plain));
  if(s?.schema!==1||!['participation','proposals','outbox'].every(k=>Array.isArray(s[k])&&s[k].length<=MAX_ROWS))fail('invalid_private_store');
  return s;
 }catch{fail('invalid_private_store');}finally{plain?.fill(0);}
}
async function readBounded(file){
 const h=await fs.open(file,'r');try{const st=await h.stat();if(!st.isFile()||st.size<30||st.size>MAX+29)fail('invalid_private_store');
  const b=Buffer.alloc(st.size);let n=0;while(n<b.length){const r=await h.read(b,n,b.length-n,n);if(!r.bytesRead)fail('invalid_private_store');n+=r.bytesRead;}
  if((await h.read(Buffer.alloc(1),0,1,n)).bytesRead)fail('invalid_private_store');return b;
 }finally{await h.close();}
}
function validateChange(change){
 if(change?.kind!=='community'||!['assessment,catalog,input,kind','assessment,catalog,definitionAssessment,definitions,input,kind'].includes(Object.keys(change).sort().join(',')))fail('invalid_publication_mapping');
 const keys=['variantIds','findingIds','resolutionIds','referenceIds'];
 if(Object.keys(change.catalog??{}).sort().join(',')!==keys.slice().sort().join(',')||keys.some(k=>!Array.isArray(change.catalog[k])||change.catalog[k].length>8))fail('invalid_publication_mapping');
 const {input,assessment,catalog}=change;
 const row=buildSharedKnowledge(input,Object.fromEntries(keys.map(k=>[k,new Set(catalog[k])])),assessment);
 // The entire stored change is rebuilt, not copied from an arbitrary caller.
 const expected={variantIds:[row.variantId],findingIds:[row.findingId],resolutionIds:[row.resolutionId],referenceIds:row.referenceIds};
 for(const k of keys)if(JSON.stringify(expected[k])!==JSON.stringify(catalog[k]))fail('invalid_publication_mapping');
 const flags=['trustedEvaluator','noPersonalData','reidentificationRiskCleared','catalogueDescriptionsCleared','technicalScopeCleared','rightsCleared','noExecutableInstructions'];
 if(Object.keys(assessment).sort().join(',')!==['candidateDigest',...flags].sort().join(','))fail('invalid_publication_mapping');
 const mapped={kind:row.kind,variantId:row.variantId,dtcs:row.dtcs,findingId:row.findingId,resolutionId:row.resolutionId,referenceIds:row.referenceIds};
 const result={kind:'community',input:mapped,catalog:expected,assessment:clone(assessment)};
 if(Object.hasOwn(change,'definitions')){
  const {id,...candidate}=row;
  result.definitions=validateDefinitionPatch(candidate,change.definitions,change.definitionAssessment);
  result.definitionAssessment=clone(change.definitionAssessment);
 }
 return result;
}
/** The host MUST supply a private absolute directory, distinct 32-byte key,
 * current entitlement verifier and real Git CAS cancellation callback.
 * One process owns the lock for its lifetime. A crash leaves the lock in
 * place; an operator must establish that no other process is alive before
 * recovery. Do not automatically delete a stale lock or restore a backup. */
async function openPrivateContributionStore({directory,key,create=false,assertEntitled,cancelQueue}){
 if(typeof directory!=='string'||!path.isAbsolute(directory)||!Buffer.isBuffer(key)||key.length!==32||
    typeof assertEntitled!=='function'||typeof cancelQueue!=='function')fail('invalid_private_store_config');
 // Deliberately require an existing operator-provisioned private directory.
 const stat=await fs.lstat(directory);if(!stat.isDirectory()||stat.isSymbolicLink()||(process.platform!=='win32'&&(stat.mode&0o077)!==0))fail('private_directory_required');
 directory=await fs.realpath(directory);
 // Prevent accidental placement of account-linked records in a Git worktree,
 // even when a caller passes a symlinked parent or a private checkout.
 for(let dir=directory;;dir=path.dirname(dir)){
  const git=await fs.lstat(path.join(dir,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;});
  if(git)fail('private_directory_must_be_outside_git');
  if(path.dirname(dir)===dir)break;
 }
 const file=path.join(directory,'contributions.enc'),lock=path.join(directory,'contributions.lock');
 const secret=Buffer.from(key);let handle,state,closed=false,poisoned=false,tail=Promise.resolve();
 async function persist(next,{signal}={}){
  signal?.throwIfAborted();
  const encrypted=encrypt(next,secret),temp=path.join(directory,'.stage-'+crypto.randomUUID());
  let h,cancelledBeforeCommit=false;try{
   h=await fs.open(temp,'wx',0o600);await h.writeFile(encrypted);await h.sync();await h.close();h=null;
   // Cancellation is safe only before rename. Once the durable commit has
   // begun, finish reconciliation even if the caller has stopped waiting.
   try{signal?.throwIfAborted();}catch(e){cancelledBeforeCommit=true;throw e;}
   await fs.rename(temp,file);
   // Directory fsync is required on POSIX. Windows durability/ACLs need
   // independent deployment qualification before production use.
   if(process.platform!=='win32'){const dir=await fs.open(directory,'r');try{await dir.sync();}finally{await dir.close();}}
  }catch(e){if(cancelledBeforeCommit)throw e;poisoned=true;fail('private_store_write_uncertain');}
  finally{await h?.close().catch(()=>{});await fs.unlink(temp).catch(()=>{});encrypted.fill(0);}
  state=next;
 }
 try{
  handle=await fs.open(lock,'wx',0o600);await handle.sync();
  const existing=await fs.lstat(file).catch(e=>{if(e.code==='ENOENT')return null;throw e;});
  if(existing){if(create||!existing.isFile()||existing.isSymbolicLink()||(process.platform!=='win32'&&(existing.mode&0o077)!==0))fail('private_store_exists_or_invalid');state=decrypt(await readBounded(file),secret);}
  else{if(!create)fail('private_store_missing');await persist(empty());}
 }catch(e){secret.fill(0);if(handle){await handle.close().catch(()=>{});if(!poisoned)await fs.unlink(lock).catch(()=>{});}throw e;}
 function serial(fn){
  if(closed)return Promise.reject(Object.assign(Error('private_store_closed'),{code:'private_store_closed'}));
  const run=tail.then(async()=>{if(poisoned)fail('private_store_write_uncertain');return fn();});
  tail=run.catch(()=>{});return run;
 }
 const current=(s,subject)=>s.participation.find(p=>p.subject===subject)??null;
 const proposal=(s,id)=>s.proposals.find(p=>p.id===id)??null;
 const ticket=(s,id)=>s.outbox.find(p=>p.id===id)??null;
 const allowed=(s,r)=>{const p=current(s,r.subject);return participationAllowed(p,r.subject)&&p.revision===r.participationRevision;};
 async function entitlement(subject){return (await assertEntitled(subject))===true;}
 function cas(s,id,revision,hash,status){const r=proposal(s,id);if(!r||r.revision!==revision||r.digest!==hash||r.status!==status)fail('stale_private_record');return r;}
 function updateRevision(r){if(r.revision>=Number.MAX_SAFE_INTEGER)fail('revision_overflow');r.revision++;}
 function pendingCancellation(s,subject){
  return s.outbox.filter(t=>t.status==='cancel_required'&&proposal(s,t.proposalId)?.subject===subject);
 }
 function markWithdrawn(s,r){
  const t=s.outbox.find(t=>t.proposalId===r.id);
  if(t&&!['published','cancelled'].includes(t.status)){t.status='cancel_required';r.status='withdrawal_pending';}
  else if(!['published','documentary_resolved'].includes(r.status)){r.status='withdrawn';r.payload=null;delete r.tableBaseline;}
  updateRevision(r);
 }
 async function cancelTicket(id,fn){
  const t=ticket(state,id);if(!t||t.status!=='cancel_required')fail('cancellation_not_admitted');
  const result=await fn(t.queueId);if(!['published','cancelled'].includes(result?.status))fail('cancellation_unconfirmed');
  const next=clone(state),fresh=ticket(next,id),r=proposal(next,fresh.proposalId);
  fresh.status=result.status;fresh.change=null;r.status=result.status==='published'?'published':'withdrawn';r.payload=null;updateRevision(r);
  await persist(next);return {status:result.status};
 }
 async function flushCancellations(subject){
  let published=0,cancelled=0;
  for(const t of pendingCancellation(state,subject)){const r=await cancelTicket(t.id,cancelQueue);if(r.status==='published')published++;else cancelled++;}
  return {published,cancelled};
 }
 return Object.freeze({
  readParticipation(subject){return serial(()=>clone(current(state,subject)));},
  participationStatus(subject){return serial(()=>({record:clone(current(state,subject)),cancellationPending:pendingCancellation(state,subject).length}));},
  changeParticipation(input){return serial(async()=>{
   if(!subjectOk(input.subject)||input.noticeVersion!==NOTICE_VERSION||input.purpose!==PURPOSE||typeof input.enabled!=='boolean'||!timeOk(input.changedAt))fail('invalid_participation');
   if(input.enabled&&(!await entitlement(input.subject)||pendingCancellation(state,input.subject).length))fail('participation_not_admitted');
   const existing=current(state,input.subject);
   // Idempotent retry of an identical choice, including lost cancellation acknowledgement.
   if(existing?.enabled===input.enabled&&existing.noticeVersion===NOTICE_VERSION&&existing.purpose===PURPOSE){
    const cancellation=await flushCancellations(input.subject);return {...existing,cancellation};
   }
   const next=clone(state),old=current(next,input.subject);
   const p={subject:input.subject,noticeVersion:NOTICE_VERSION,purpose:PURPOSE,enabled:input.enabled,
    revision:(old?.revision??0)+1,acceptedAt:input.enabled?input.changedAt:old?.acceptedAt??null};
   if(!Number.isSafeInteger(p.revision))fail('revision_overflow');
   if(old)next.participation[next.participation.indexOf(old)]=p;else{if(next.participation.length>=MAX_ROWS)fail('private_store_full');next.participation.push(p);}
   // Any new revision invalidates all older pending work. Persist revocation
   // before network cancellation; a lost acknowledgement is retried by UUID.
   for(const r of next.proposals.filter(r=>r.subject===input.subject&&!['published','documentary_resolved','withdrawn','rejected','withdrawal_pending'].includes(r.status)))markWithdrawn(next,r);
   await persist(next);
   const cancelled=await flushCancellations(input.subject);
   return {...p,cancellation:cancelled};
  });},
  findAcceptedRequest(input){return serial(async()=>{
   if(!subjectOk(input?.subject)||!UUID.test(input.requestId??'')||typeof input.digest!=='string'||
      !/^[a-f0-9]{64}$/.test(input.digest)||!Number.isSafeInteger(input.expectedParticipationRevision)||
      !await entitlement(input.subject))fail('not_authorized');
   const p=current(state,input.subject);
   if(!participationAllowed(p,input.subject)||p.revision!==input.expectedParticipationRevision)fail('participation_disabled');
   const old=state.proposals.find(r=>r.subject===input.subject&&r.requestId===input.requestId);
   if(!old)return null;
   if(old.digest!==input.digest)fail('idempotency_conflict');
   return clone(statusOf(old));
  });},
  acceptOnce(input){return serial(async()=>{
   if(!subjectOk(input.subject)||!timeOk(input.createdAt)||input.dailyLimit!==20||input.status!=='pending_validation'||!await entitlement(input.subject))fail('not_authorized');
   const p=current(state,input.subject);if(!participationAllowed(p,input.subject)||p.revision!==input.expectedParticipationRevision)fail('participation_disabled');
   const payload=validateProposal(input.payload);if(input.requestId!==payload.requestId||input.digest!==digest(payload))fail('payload_changed');
   const old=state.proposals.find(r=>r.subject===input.subject&&r.requestId===input.requestId);
   if(old){if(old.digest!==input.digest)fail('idempotency_conflict');return statusOf(old);}
   const day=Math.floor(input.createdAt/DAY);
   if(state.proposals.filter(r=>r.subject===input.subject&&Math.floor(r.createdAt/DAY)===day).length>=20)fail('rate_limit');
   if(state.proposals.length>=MAX_ROWS)fail('private_store_full');
   const next=clone(state),r={id:crypto.randomUUID(),subject:input.subject,requestId:input.requestId,digest:input.digest,payload,
     createdAt:input.createdAt,participationRevision:p.revision,revision:1,status:'pending_validation',decision:null,confirmations:0};
   if(payload.schema===TABLE_SCHEMA&&input.tableBaseline!=null)r.tableBaseline=validateBaseline(input.tableBaseline,tableReviewTarget(payload));
   next.proposals.push(r);await persist(next);return statusOf(r);
  });},
  readReview(subject,id){return serial(()=>{const r=proposal(state,id);return r?.subject===subject&&r.payload?clone(r):null;});},
  listReviews(subject){return serial(()=>state.proposals.filter(r=>r.subject===subject).map(statusOf));},
  // Trusted private reviewer only. No account IDs, request UUID or raw
  // payload leave this service; this is not a client route.
  independentReviews(limit=20){return serial(()=>{
   if(!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_limit');
   return state.proposals.filter(r=>r.status==='approval_required'&&r.payload?.schema!==TABLE_SCHEMA&&r.decision?.reviewRoute!=='technical'&&allowed(state,r))
    .slice(0,limit).map(r=>({id:r.id,revision:r.revision,digest:r.digest,route:r.decision.reviewRoute}));
  });},
  // Trusted host only. Return distinct public catalogue targets, not
  // account-linked record IDs, request UUIDs, counts or timestamps.
  tableReviewTargets(limit=20,{after=null}={}){return serial(async()=>{
   if(!Number.isInteger(limit)||limit<1||limit>100||after!==null&&(typeof after!=='string'||!/^asset-ref\.[a-f0-9]{64}\u0000asset-ref\.[a-f0-9]{64}$/.test(after)))fail('invalid_limit');
   const groups=new Map(),entitlements=new Map();
   for(const r of state.proposals){
    if(r.payload?.schema!==TABLE_SCHEMA||r.status!=='approval_required'||
       r.decision?.reviewRoute!=='documentary_table_review'||!allowed(state,r))continue;
    const target=tableReviewTarget(r.payload),key=target.referenceBindingId+'\0'+target.candidateBindingId;
    if(after!==null&&key<=after)continue;
    let group=groups.get(key);
    if(!group){group={target,subjects:new Set()};groups.set(key,group);}
    group.subjects.add(r.subject);
   }
   const targets=[];
   for(const key of [...groups.keys()].sort()){
    const group=groups.get(key);
    for(const subject of group.subjects){
     if(!entitlements.has(subject))entitlements.set(subject,await entitlement(subject));
     if(entitlements.get(subject)){targets.push(group.target);break;}
    }
    if(targets.length>=limit)break;
   }
   return targets;
  });},
  hasTableReviewBaselines(){return serial(()=>state.proposals.some(r=>r.status==='approval_required'&&r.payload?.schema===TABLE_SCHEMA&&r.tableBaseline&&allowed(state,r)));},
  // Trusted worker only. No queue admission or publication is performed.
  // The resolver reads a verified catalogue snapshot, not remote services.
  reconcileTableReviews(resolve,limit=20,{signal}={}){return serial(async()=>{
   const check=()=>signal?.throwIfAborted();check();
   if(typeof resolve!=='function'||!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_limit');
   const next=clone(state),entitlements=new Map();let resolved=0;
   for(const r of next.proposals){
    check();
    if(resolved>=limit)break;
    if(r.status!=='approval_required'||r.payload?.schema!==TABLE_SCHEMA||!r.tableBaseline||
       r.decision?.reviewRoute!=='documentary_table_review'||!allowed(next,r))continue;
    const target=tableReviewTarget(r.payload);
    const baseline=validateBaseline(r.tableBaseline,target),result=resolve(baseline,target);
    if(result==null)continue;
    if(!Number.isSafeInteger(result.sequence)||result.sequence<=baseline.sequence||
       !Number.isInteger(result.addedTableCount)||result.addedTableCount<1||result.addedTableCount>128-baseline.tableIds.length)fail('invalid_coverage_receipt');
    if(!entitlements.has(r.subject))entitlements.set(r.subject,await entitlement(r.subject));
    check();if(!entitlements.get(r.subject))continue;
    r.status='documentary_resolved';r.payload=null;delete r.tableBaseline;
    r.decision={decision:'documentary_resolved',reason:'documentary_coverage_updated',reviewRoute:null,userApprovalCanResolve:false,
      evidenceStatus:'documentary_coverage',executionAuthorized:false,sequence:result.sequence,addedTableCount:result.addedTableCount};
    updateRevision(r);resolved++;
   }
   check();if(resolved)await persist(next,{signal});
   return {resolved};
  });},
  requeueIndependent({id,revision,digest:hash}){return serial(async()=>{
   const next=clone(state),r=cas(next,id,revision,hash,'approval_required');
   if(!['independent_assessment','privacy_remediation','rights_review'].includes(r.decision?.reviewRoute)||
      !allowed(next,r)||!await entitlement(r.subject))fail('independent_review_required');
   r.status='pending_validation';r.decision=null;updateRevision(r);
   await persist(next);return statusOf(r);
  });},
  pendingEvaluations(limit=20){return serial(()=>{if(!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_limit');return clone(state.proposals.filter(r=>r.status==='pending_validation').slice(0,limit));});},
  transitionEvaluation(input,{signal}={}){return serial(async()=>{
   const check=()=>signal?.throwIfAborted();check();
   const next=clone(state),r=cas(next,input.id,input.expectedRevision,input.expectedDigest,'pending_validation');
   if(r.participationRevision!==input.expectedParticipationRevision)fail('stale_private_record');
   if(!allowed(next,r)||!await entitlement(r.subject))fail('publication_not_admitted');
   check();const d=input.decision;if(!d||!['auto_accepted','approval_required','rejected'].includes(d.decision)||d.executionAuthorized!==false||d.evidenceStatus!=='community_observation'||input.queuePublication!==(d.decision==='auto_accepted'))fail('invalid_decision');
   if(r.payload?.schema===TABLE_SCHEMA&&(d.decision!=='approval_required'||d.reviewRoute!=='documentary_table_review'||d.userApprovalCanResolve!==false||input.queuePublication))fail('invalid_decision');
   if(input.queuePublication){
    const change=validateChange(input.publicationChange);
    if(next.outbox.length>=MAX_ROWS||next.outbox.some(t=>t.proposalId===r.id))fail('invalid_outbox');
    next.outbox.push({id:crypto.randomUUID(),queueId:crypto.randomUUID(),proposalId:r.id,status:'ready',change});
   }else if(input.publicationChange!==null&&input.publicationChange!==undefined)fail('invalid_outbox');
   r.status=d.decision;r.decision=clone(d);if(r.status==='rejected')r.payload=null;updateRevision(r);
   check();await persist(next,{signal});return statusOf(r);
  });},
  applyTechnicalResponse(input){return serial(async()=>{
   const next=clone(state),r=cas(next,input.id,input.expectedRevision,input.expectedDigest,'approval_required');
   if(r.subject!==input.subject||r.participationRevision!==input.expectedParticipationRevision||input.queuePublication!==false)fail('stale_private_record');
   if(input.choice==='confirm'){
    if(!allowed(next,r)||!await entitlement(r.subject)||r.decision?.reviewRoute!=='technical'||r.decision.userApprovalCanResolve!==true||r.confirmations>=3)fail('independent_review_required');
    r.confirmations++;r.status='pending_validation';r.decision=null;updateRevision(r);
   }else if(input.choice==='withdraw')markWithdrawn(next,r);else fail('invalid_review_response');
   await persist(next);return statusOf(r);
  });},
  listOutbox(limit=50,statuses=['ready','pending','review','cancel_required']){return serial(()=>{
   if(!Number.isInteger(limit)||limit<1||limit>100||!Array.isArray(statuses)||!statuses.length||statuses.some(s=>!['ready','pending','review','cancel_required'].includes(s)))fail('invalid_limit');
   return state.outbox.filter(t=>statuses.includes(t.status)).slice(0,limit).map(t=>({id:t.id,status:t.status}));
  });},
  withPublicationAdmission(id,fn){return serial(async()=>{
   const t=ticket(state,id),r=t&&proposal(state,t.proposalId);
   if(!t||!r||!['ready','pending'].includes(t.status)||r.status!=='auto_accepted'||!allowed(state,r)||!await entitlement(r.subject))fail('publication_not_admitted');
   const result=await fn({queueId:t.queueId,change:clone(t.change)});
   if(!['pending','review','published','cancelled'].includes(result?.status))fail('invalid_queue_receipt');
   const next=clone(state),fresh=ticket(next,id),record=proposal(next,fresh.proposalId);
   fresh.status=result.status;if(['published','cancelled'].includes(result.status)){fresh.change=null;record.status=result.status==='published'?'published':'withdrawn';record.payload=null;updateRevision(record);}
   else if(result.status==='review'){record.status='publication_review';updateRevision(record);}
   await persist(next);return {status:result.status,...(Number.isSafeInteger(result.sequence)?{sequence:result.sequence}:{})};
  });},
  // The trusted worker must use this for the actual Git CAS, not only enqueue.
  withProcessingAdmission(id,fn){return serial(async()=>{
   const t=ticket(state,id),r=t&&proposal(state,t.proposalId);
   if(!t||!r||t.status!=='pending'||r.status!=='auto_accepted'||!allowed(state,r)||!await entitlement(r.subject))fail('publication_not_admitted');
   const guard=async()=>{if(!allowed(state,r)||!await entitlement(r.subject))fail('publication_not_admitted');};
   const result=await fn(t.queueId,guard);
   if(!['published','review','cancelled','not_found'].includes(result?.status))fail('invalid_queue_receipt');
   const next=clone(state),fresh=ticket(next,id),record=proposal(next,fresh.proposalId);
   fresh.status=result.status==='not_found'?'ready':result.status;
   if(['published','cancelled'].includes(result.status)){fresh.change=null;record.status=result.status==='published'?'published':'withdrawn';record.payload=null;updateRevision(record);}
   else if(result.status==='review'){record.status='publication_review';updateRevision(record);}
   await persist(next);return {status:result.status,...(Number.isSafeInteger(result.sequence)?{sequence:result.sequence}:{})};
  });},
  withCancellationAdmission(id,fn){return serial(()=>cancelTicket(id,fn));},
  withdraw(subject,id,revision){return serial(async()=>{
   const next=clone(state),r=proposal(next,id);
   if(!r||r.subject!==subject)fail('stale_private_record');
   if(['published','documentary_resolved','withdrawn'].includes(r.status))return statusOf(r);
   if(r.revision!==revision&&r.status!=='withdrawal_pending')fail('stale_private_record');
   if(!['withdrawn','withdrawal_pending'].includes(r.status)){markWithdrawn(next,r);await persist(next);}
   await flushCancellations(subject);return statusOf(proposal(state,id));
  });},
  async close(){if(closed)return;closed=true;await tail;secret.fill(0);state=null;await handle.close();if(!poisoned)await fs.unlink(lock);}
 });
}
module.exports={openPrivateContributionStore};
