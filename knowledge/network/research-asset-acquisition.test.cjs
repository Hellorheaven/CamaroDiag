"use strict";
const test=require('node:test'),a=require('node:assert/strict'),fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
const {execFileSync}=require('node:child_process');
const {openPrivateIntake}=require('./private-research-intake.cjs');
const {acquireIndexedAsset,gitBlobHash}=require('./research-asset-acquisition.cjs');
async function fixture(t){
 const root=await fs.mkdtemp(path.join(os.tmpdir(),'camarodiag-acquisition-'));t.after(()=>fs.rm(root,{recursive:true,force:true}));
 const checkout=path.join(root,'checkout'),intake=path.join(root,'intake');
 await fs.mkdir(checkout);
 const git=(...args)=>execFileSync('git',['-C',checkout,...args],{encoding:'utf8'}).trim();
 git('init','-q');git('remote','add','origin','https://github.com/Fixture/Repo.git');
 const bytes=Buffer.from([1,2,3,4]);await fs.writeFile(path.join(checkout,'generic.bin'),bytes);
 git('add','generic.bin');const tree=git('write-tree'),blob=git('rev-parse',':generic.bin');
 const source={repository:'Fixture/Repo',branch:'main',treeSha:tree,rights:'not reviewed',category:'synthetic'};
 const location={repository:source.repository,ref:source.branch,path:'generic.bin'};
 const input={schema:'camarodiag-unreviewed-asset-source-index-v1',state:'reference_only',publicationAuthorized:false,sources:[source],records:[
  {gitBlobSha:blob,sizeBytes:bytes.length,extension:'bin',kind:'binary_image_unclassified',locations:[location],status:'unreviewed_reference',downloaded:false,redistributionAuthorized:false,compatibilityConfirmed:false}]};
 const store=await openPrivateIntake(intake);
 const record=await store.importBytes(Buffer.from(JSON.stringify(input)),{kindHint:'unknown',origin:'manual_review',sourceRef:'index.json'});
 return {git,bytes,store,checkout,record,input,selection:{...location,gitBlobSha:blob,permissionToCopy:true}};
}
test('pinned Git source is admitted only to private review and duplicate import is idempotent',async t=>{
 const h=await fixture(t),args={store:h.store,indexRecordId:h.record.recordId,selection:h.selection,repositoryDirectory:h.checkout};
 a.equal(gitBlobHash(h.bytes),h.selection.gitBlobSha);
 await fs.writeFile(path.join(h.checkout,'generic.bin'),Buffer.alloc(4,9)); // dirty worktree is not source
 const r=await acquireIndexedAsset(args);
 a.equal(r.gitBlobMatched,true);a.equal(r.redistributionAuthorized,false);a.equal(r.publicationAuthorized,false);
 a.equal((await h.store.inspect(r.recordId)).metadata.kindHint,'unknown');
 await h.store.withBytes(r.recordId,b=>a.deepEqual(b,h.bytes));
 const repeated=await acquireIndexedAsset(args);a.equal(repeated.recordId,r.recordId);a.equal(repeated.duplicateObject,true);
});
test('refuses unapproved copying, missing tree paths, wrong origin and cancellation',async t=>{
 const h=await fixture(t),args={store:h.store,indexRecordId:h.record.recordId,selection:h.selection,repositoryDirectory:h.checkout};
 await a.rejects(acquireIndexedAsset({...args,selection:{...h.selection,permissionToCopy:false}}),/invalid_source_selection/);
 await a.rejects(acquireIndexedAsset({...args,selection:{...h.selection,path:'other.bin'}}),/invalid_source_selection/);
 h.git('remote','set-url','origin','https://github.com/Other/Repo.git');
 await a.rejects(acquireIndexedAsset(args),/source_repository_mismatch/);
 const ac=new AbortController();ac.abort();await a.rejects(acquireIndexedAsset({...args,signal:ac.signal}),{name:'AbortError'});
 a.equal((await h.store.list()).items.length,1);
});
