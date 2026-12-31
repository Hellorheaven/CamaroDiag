"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
const {createHash}=require('node:crypto');
const {documentFileName,createDocumentEvidenceVerifier}=require('./table-review-documents.cjs');
const bytes=Buffer.from('Synthetic documentation, not real vehicle data.');
const sha=b=>createHash('sha256').update(b).digest('hex');
const evidence={sourceId:'fixture.source',documentDigest:sha(bytes),catalogueDigest:'a'.repeat(64)};
async function fixture(t){
 const directory=await fs.mkdtemp(path.join(os.tmpdir(),'camarodiag-document-check-'));
 t.after(()=>fs.rm(directory,{recursive:true,force:true}));
 const file=path.join(directory,documentFileName(evidence.sourceId));
 return {directory,file,verify:await createDocumentEvidenceVerifier(directory)};
}
test('checks exact bytes without exporting document content or local paths',async t=>{
 const h=await fixture(t);
 assert.match(documentFileName('fixture/source'),/^source-[a-f0-9]{64}\.bin$/);
 assert.equal((await h.verify([evidence])).rows[0].status,'missing_document');
 await fs.writeFile(h.file,bytes,{mode:0o600});
 const result=await h.verify([evidence]);
 assert.equal(result.allMatched,true);
 assert.deepEqual(result.rows,[{sourceId:evidence.sourceId,status:'digest_matched'}]);
 assert.equal(result.semanticReviewVerified,false);assert.equal(result.rightsVerified,false);
 assert.equal(result.publicationAuthorized,false);
 assert(!JSON.stringify(result).includes(h.directory));
 assert(!JSON.stringify(result).includes(evidence.documentDigest));
 await fs.writeFile(h.file,Buffer.from('Other document'));
 assert.equal((await h.verify([evidence])).rows[0].status,'digest_mismatch');
});
test('rejects malformed, duplicate or unbounded evidence before reading files',async t=>{
 const h=await fixture(t);
 for(const rows of [[],[evidence,evidence],[{...evidence,path:'../private'}],[{...evidence,documentDigest:'invalid'}],
  Array.from({length:9},(_,i)=>({...evidence,sourceId:'fixture.'+i}))])
  await assert.rejects(h.verify(rows),/invalid_documentary_evidence/);
 assert.throws(()=>documentFileName('../private'),/invalid_documentary_source/);
 const ac=new AbortController();ac.abort();
 await assert.rejects(h.verify([evidence],{signal:ac.signal}),{name:'AbortError'});
});
test('rejects oversized documents and linked or public files',async t=>{
 const h=await fixture(t);
 const f=await fs.open(h.file,'wx',0o600);
 try{await f.truncate(32*1024*1024+1);}finally{await f.close();}
 await assert.rejects(h.verify([evidence]),/documentary_evidence_budget/);
 await fs.rm(h.file);
 const other=path.join(h.directory,'other');
 await fs.writeFile(other,bytes,{mode:0o600});
 await fs.link(other,h.file);
 await assert.rejects(h.verify([evidence]),/invalid_documentary_file/);
 await fs.rm(h.file);
 if(process.platform!=='win32'){
  await fs.symlink(other,h.file);
  await assert.rejects(h.verify([evidence]),/invalid_documentary_file/);
  await fs.rm(h.file);
  await fs.writeFile(h.file,bytes,{mode:0o644});
  await assert.rejects(h.verify([evidence]),/invalid_documentary_file/);
 }
});
test('requires a private directory outside Git and rechecks permissions',async t=>{
 const h=await fixture(t);
 await assert.rejects(createDocumentEvidenceVerifier('relative'),/invalid_documentary_directory/);
 const git=path.join(h.directory,'.git');await fs.mkdir(git);
 await assert.rejects(createDocumentEvidenceVerifier(h.directory),/documentary_directory_must_be_outside_git/);
 await fs.rm(git,{recursive:true});
 if(process.platform!=='win32'){
  await fs.chmod(h.directory,0o755);
  await assert.rejects(h.verify([evidence]),/invalid_documentary_directory/);
  await fs.chmod(h.directory,0o700);
 }
});
