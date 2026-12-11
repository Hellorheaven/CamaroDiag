"use strict";
const {digest}=require('./publication-engine.cjs');
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const REVIEW=new Set(['record_conflict','missing_source','review_required','invalid_patch','invalid_new_id']);
function fail(code){throw Object.assign(Error(code),{code});}
// Inject a dedicated pg Pool, a trusted admission checker and catalogue resolver.
// checkAdmission must lock the corresponding consent/admission row FOR UPDATE
// in THIS transaction, including the accepted payload digest and revision.
// Withdrawal uses the same row lock; never use an external HTTP check instead.
// Only the trusted evaluator/importer invokes enqueueReviewed, never a client.
function createPostgresPublicationQueue({pool,checkAdmission,resolveCatalogue}){
  if(!pool||typeof checkAdmission!=='function'||typeof resolveCatalogue!=='function')fail('missing_dependencies');
  const active=new WeakMap();
  async function transaction(fn){const db=await pool.connect();let destroy=false;try{await db.query('BEGIN');const value=await fn(db);await db.query('COMMIT');return value;}catch(e){try{await db.query('ROLLBACK');}catch{destroy=true;}throw e;}finally{db.release(destroy);}}
  async function enqueueReviewed({id,change,admissionRef}){
    if(!UUID.test(id)||!change||!['community','documentary'].includes(change.kind)||typeof admissionRef!=='string'||!admissionRef||admissionRef.length>200||Object.hasOwn(change,'catalog'))fail('invalid_job');
    const hash=digest({change,admissionRef});const body=JSON.stringify(change);if(Buffer.byteLength(body)>1024*1024)fail('job_too_large');
    return transaction(async db=>{await db.query('INSERT INTO knowledge_publication_job(id,digest,kind,reviewed_change,admission_ref) VALUES($1,$2,$3,$4::jsonb,$5) ON CONFLICT(id) DO NOTHING',[id,hash,change.kind,body,admissionRef]);const row=(await db.query('SELECT digest,state FROM knowledge_publication_job WHERE id=$1 FOR UPDATE',[id])).rows[0];if(!row||row.digest!==hash)fail('idempotency_conflict');return {id,status:row.state};});
  }
  async function nextPending(){const r=await pool.query("SELECT id FROM knowledge_publication_job WHERE state='queued' ORDER BY created_at,id LIMIT 1");return r.rows[0]?.id??null;}
  async function assertPublicationAllowed(job){const db=active.get(job);if(!db)fail('publication_outside_transaction');if(await checkAdmission(db,job)!==true)fail('admission_revoked');}
  async function withPublication(id,fn){if(!UUID.test(id))fail('invalid_job');return transaction(async db=>{
    // One writer across processes. Transaction lock automatically releases on crash.
    await db.query('SELECT pg_advisory_xact_lock($1,$2)',[1128353106,1]);
    const row=(await db.query('SELECT * FROM knowledge_publication_job WHERE id=$1 FOR UPDATE',[id])).rows[0];if(!row)fail('unknown_job');
    if(row.state!=='queued')return {status:row.state,sequence:row.result_sequence===null?null:Number(row.result_sequence),head:row.result_head};
    if(digest({change:row.reviewed_change,admissionRef:row.admission_ref})!==row.digest)fail('job_integrity_failure');
    const job={id:row.id,admissionRef:row.admission_ref,change:structuredClone(row.reviewed_change),digest:row.digest};active.set(job,db);
    try{await assertPublicationAllowed(job);if(job.change.kind==='community')job.change.catalog=await resolveCatalogue(db,job);const result=await fn(job);if(!['published','already_integrated'].includes(result.status)||!Number.isSafeInteger(result.sequence)||!/^[a-f0-9]{40}$/.test(result.head))fail('invalid_publication_result');await db.query("UPDATE knowledge_publication_job SET state='published',completed_at=now(),result_sequence=$2,result_head=$3 WHERE id=$1",[id,result.sequence,result.head]);return result;}
    catch(e){const state=e.code==='admission_revoked'?'cancelled':REVIEW.has(e.code)?'review_required':null;if(!state)throw e;await db.query('UPDATE knowledge_publication_job SET state=$2,completed_at=now() WHERE id=$1',[id,state]);return {status:state};}finally{active.delete(job);}
  });}
  return {enqueueReviewed,nextPending,withPublication,assertPublicationAllowed};
}
module.exports={createPostgresPublicationQueue};
