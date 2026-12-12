"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
const {reviewFileName,createDirectoryReviewProvider}=require('./table-review-directory.cjs');
const a='asset-ref.'+'a'.repeat(64),b='asset-ref.'+'b'.repeat(64);
const request={referenceBindingId:a,candidateBindingId:b};
async function fixture(t){
 const directory=await fs.mkdtemp(path.join(os.tmpdir(),'camarodiag-review-directory-'));
 t.after(()=>fs.rm(directory,{recursive:true,force:true}));
 const file=path.join(directory,reviewFileName(request));
 return {directory,file,provider:await createDirectoryReviewProvider(directory)};
}
test('file identity is canonical and independent of caller-supplied path or metadata',async t=>{
 const h=await fixture(t);
 assert.match(reviewFileName(request),/^review-[a-f0-9]{64}\.json$/);
 assert.equal(reviewFileName(request),reviewFileName({referenceBindingId:b,candidateBindingId:a}));
 assert.throws(()=>reviewFileName({referenceBindingId:'../outside',candidateBindingId:b}),/invalid_table_review/);
 assert.equal(await h.provider(request),null);
 const bundle={statement:{fixture:true},change:{fixture:true},signature:'test'};
 await fs.writeFile(h.file,JSON.stringify(bundle),{mode:0o600});
 assert.deepEqual(await h.provider(request),bundle);
 assert.deepEqual(await h.provider({referenceBindingId:b,candidateBindingId:a,path:'../outside'}),bundle);
});
test('provider rejects oversized, invalid and linked files',async t=>{
 const h=await fixture(t);
 await fs.writeFile(h.file,Buffer.alloc(1024*1024+1),{mode:0o600});
 await assert.rejects(h.provider(request),/invalid_review_file/);
 await fs.writeFile(h.file,Buffer.from([0xff]));
 await assert.rejects(h.provider(request),/invalid_review_file/);
 await fs.rm(h.file);
 const other=path.join(h.directory,'other');
 await fs.writeFile(other,'{}',{mode:0o600});
 await fs.link(other,h.file);
 await assert.rejects(h.provider(request),/invalid_review_file/);
 await fs.rm(h.file);
 if(process.platform!=='win32'){
  await fs.symlink(other,h.file);
  await assert.rejects(h.provider(request),/invalid_review_file/);
  await fs.rm(h.file);
  await fs.writeFile(h.file,'{}',{mode:0o644});
  await assert.rejects(h.provider(request),/invalid_review_file/);
 }
});
test('provider rejects Git worktrees and nonprivate directories, honors cancellation',async t=>{
 const h=await fixture(t);
 const ac=new AbortController();ac.abort();
 await assert.rejects(h.provider(request,{signal:ac.signal}),{name:'AbortError'});
 await assert.rejects(createDirectoryReviewProvider('relative'),/invalid_review_directory/);
 const git=path.join(h.directory,'.git');await fs.mkdir(git);
 await assert.rejects(createDirectoryReviewProvider(h.directory),/review_directory_must_be_outside_git/);
 await fs.rm(git,{recursive:true});
 if(process.platform!=='win32'){
  await fs.chmod(h.directory,0o755);
  await assert.rejects(createDirectoryReviewProvider(h.directory),/invalid_review_directory/);
  await fs.chmod(h.directory,0o700);
 }
});
