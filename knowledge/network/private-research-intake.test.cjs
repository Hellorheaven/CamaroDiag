"use strict";
const test=require('node:test'),a=require('node:assert/strict'),fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
const {openPrivateIntake}=require('./private-research-intake.cjs');
const meta={kindHint:'documentation',origin:'public_document',sourceRef:'fixture source'};
async function fixture(t){
 const root=await fs.mkdtemp(path.join(os.tmpdir(),'cd-intake-'));
 t.after(()=>fs.rm(root,{recursive:true,force:true}));
 const file=path.join(root,'sample');await fs.writeFile(file,'{"fixture":true}',{mode:0o600});
 return {root,file,store:await openPrivateIntake(root)};
}
test('local plaintext intake deduplicates bytes and preserves separate source records',async t=>{
 const h=await fixture(t),first=await h.store.importFile(h.file,meta),again=await h.store.importFile(h.file,meta);
 a.equal(first.formatHint,'json_candidate');a.equal(first.status,'awaiting_review');a.equal(again.recordId,first.recordId);
 a.equal(again.duplicateObject,true);a.equal(again.duplicateRecord,true);
 const other=await h.store.importFile(h.file,{...meta,sourceRef:'other source'});
 a.notEqual(other.recordId,first.recordId);a.equal(other.duplicateObject,true);
 a.equal((await fs.readdir(path.join(h.root,'objects'))).length,1);
 a.equal((await h.store.list({limit:1})).nextOffset,1);
 const r=await h.store.inspect(first.recordId);
 a.equal(r.metadata.sourceRef,meta.sourceRef);
 let held;
 await h.store.withBytes(first.recordId,bytes=>{held=bytes;a.equal(bytes.toString(),'{"fixture":true}');});
 a(held.every(x=>x===0));
 const st=await fs.stat(path.join(h.root,'objects',r.objectId+'.bin'));a.equal(st.mode&0o077,0);
});
test('submission receipts are immutable, and data tampering fails closed',async t=>{
 const h=await fixture(t),first=await h.store.importFile(h.file,meta);
 const receipt={jobId:'00000000-0000-4000-8000-000000000001',reviewDigest:'a'.repeat(64)};
 await a.rejects(h.store.markSubmitted(first.recordId,receipt),/intake_intent_required/);
 await h.store.prepareSubmission(first.recordId,{...receipt,changeDigest:'c'.repeat(64)});
 a.equal((await h.store.list()).items[0].status,'submission_prepared');
 await h.store.markSubmitted(first.recordId,receipt);await h.store.markSubmitted(first.recordId,receipt);
 a.equal((await h.store.list()).items[0].status,'submitted_for_publication');
 await a.rejects(h.store.markSubmitted(first.recordId,{...receipt,reviewDigest:'b'.repeat(64)}),/intake_conflict/);
 const r=await h.store.inspect(first.recordId);
 await fs.writeFile(path.join(h.root,'objects',r.objectId+'.bin'),'{"fixture":false}');
 await a.rejects(h.store.withBytes(first.recordId,()=>{}),/intake_integrity_failed/);
});
test('private root, links, metadata and path traversal are checked',async t=>{
 const h=await fixture(t);
 await a.rejects(h.store.inspect('../outside'),/invalid_intake_id/);
 await a.rejects(h.store.importFile(h.file,{...meta,approved:true}),/invalid_intake_metadata/);
 const link=path.join(h.root,'link');await fs.symlink(h.file,link);
 await a.rejects(h.store.importFile(link,meta),/invalid_intake_file/);
 await fs.mkdir(path.join(h.root,'.git'));await a.rejects(h.store.list(),/intake_must_be_outside_git/);
 await fs.rm(path.join(h.root,'.git'),{recursive:true});await fs.chmod(h.root,0o755);
 await a.rejects(openPrivateIntake(h.root),/invalid_intake_directory/);await fs.chmod(h.root,0o700);
});

test('one source supports independent immutable submission slots and legacy replays',async t=>{
 const h=await fixture(t),first=await h.store.importFile(h.file,meta),id=first.recordId;
 const firstReview={jobId:'00000000-0000-4000-8000-000000000001',reviewDigest:'a'.repeat(64),changeDigest:'c'.repeat(64)};
 const secondReview={jobId:'00000000-0000-4000-8000-000000000002',reviewDigest:'b'.repeat(64),changeDigest:'d'.repeat(64)};
 await h.store.prepareSubmission(id,firstReview);await h.store.markSubmitted(id,firstReview);
 await h.store.prepareSubmission(id,secondReview,{perReview:true});await h.store.markSubmitted(id,secondReview,{perReview:true});
 const rows=await h.store.submissions(id);a.equal(rows.items.length,2);a.equal(rows.sourceFullyReviewed,false);
 for(const expected of [firstReview,secondReview])await h.store.withBytes(id,(_,record,prior,intent)=>{
  a.equal(prior.jobId,expected.jobId);a.equal(intent.changeDigest,expected.changeDigest);
 },{reviewDigest:expected.reviewDigest});
 await h.store.withBytes(id,(_,record,prior,intent)=>{a.equal(prior,null);a.equal(intent,null);},{reviewDigest:'e'.repeat(64)});
 await a.rejects(h.store.prepareSubmission(id,{...secondReview,changeDigest:'f'.repeat(64)},{perReview:true}),/intake_conflict/);
 const reopened=await openPrivateIntake(h.root);a.deepEqual(await reopened.submissions(id),rows);
});
