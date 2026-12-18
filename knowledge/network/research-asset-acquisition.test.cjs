"use strict";
const test=require('node:test'),a=require('node:assert/strict'),fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
const {execFileSync}=require('node:child_process');
const {openPrivateIntake}=require('./private-research-intake.cjs');
const {acquireIndexedAsset,acquireIndexedBatch,acquisitionStatus,indexLocalAssets,gitBlobHash}=require('./research-asset-acquisition.cjs');
async function fixture(t){
 const root=await fs.mkdtemp(path.join(os.tmpdir(),'camarodiag-acquisition-'));t.after(()=>fs.rm(root,{recursive:true,force:true}));
 const checkout=path.join(root,'checkout'),intake=path.join(root,'intake');
 await fs.mkdir(checkout);await fs.mkdir(intake,{mode:0o700});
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

test('reconciliation distinguishes available verified local copies from index links and false locators',async t=>{
 const h=await fixture(t),args={store:h.store,indexRecordId:h.record.recordId,selection:h.selection,repositoryDirectory:h.checkout};
 let status=await acquisitionStatus(h.store,h.record.recordId);
 a.equal(status.counts.missing,1);a.equal(status.counts.acquired,0);
 const sourceRef='git:'+h.input.sources[0].repository+'@'+h.input.sources[0].treeSha+':generic.bin';
 await h.store.importBytes(Buffer.alloc(4,9),{kindHint:'unknown',origin:'manual_review',sourceRef});
 status=await acquisitionStatus(h.store,h.record.recordId);
 a.equal(status.counts.integrityConflicts,1);a.equal(status.counts.acquired,0);
 await acquireIndexedAsset(args);
 status=await acquisitionStatus(h.store,h.record.recordId);
 a.equal(status.counts.acquired,1);a.equal(status.counts.uniqueAcquiredObjects,1);
 a.equal(status.items[0].status,'acquired_awaiting_review');a.equal(status.items[0].acquiredLocationCount,1);
 a.equal(status.items[0].publicationAuthorized,false);
 a.deepEqual((await acquisitionStatus(h.store,h.record.recordId,{offset:1,limit:1})).items,[]);
});

test('local discovery indexes the pinned tree rather than mutable working files',async t=>{
 const h=await fixture(t);
 await fs.writeFile(path.join(h.checkout,'copy.bin'),h.bytes);h.git('add','copy.bin');
 await fs.writeFile(path.join(h.checkout,'notes.txt'),'not an asset');h.git('add','notes.txt');
 const treeSha=h.git('write-tree');
 await fs.writeFile(path.join(h.checkout,'untracked.bin'),Buffer.alloc(10));
 const s=h.input.sources[0];
 const source={repository:s.repository,ref:s.branch,treeSha,rights:s.rights,category:s.category};
 const r=await indexLocalAssets({store:h.store,repositoryDirectory:h.checkout,source});
 a.equal(r.indexedObjects,1);a.equal(r.inspectedEntries,3);a.equal(r.duplicateLocations,1);
 a.equal(r.publicationAuthorized,false);
 const {parseAssetSourceIndex}=require('./research-asset-references.cjs');
 await h.store.withBytes(r.recordId,b=>{
  const index=parseAssetSourceIndex(b.toString('utf8'));
  a.deepEqual(index.rows[0].locations.map(x=>x.path).sort(),['copy.bin','generic.bin']);
 });
 const status=await acquisitionStatus(h.store,r.recordId);a.equal(status.counts.missing,1);
 await a.rejects(indexLocalAssets({store:h.store,repositoryDirectory:h.checkout,source:{...source,treeSha:h.selection.gitBlobSha}}),/source_tree_mismatch/);
});

test('batch prevalidates every permission and preserves private provenance while deduplicating bytes',async t=>{
 const h=await fixture(t);await fs.writeFile(path.join(h.checkout,'copy.hex'),h.bytes);h.git('add','copy.hex');
 const s=h.input.sources[0],source={repository:s.repository,ref:s.branch,treeSha:h.git('write-tree'),rights:s.rights,category:s.category};
 const index=await indexLocalAssets({store:h.store,repositoryDirectory:h.checkout,source});
 const a1=h.selection,a2={...a1,path:'copy.hex'};
 const args={store:h.store,indexRecordId:index.recordId,repositoryDirectory:h.checkout};
 await a.rejects(acquireIndexedBatch({...args,selections:[a1,{...a2,permissionToCopy:false}]}),/invalid_source_selection/);
 a.equal((await h.store.list()).items.length,2);
 const r=await acquireIndexedBatch({...args,selections:[a1,a2]});
 a.equal(r.acquired,2);a.equal(r.failed,0);a.equal(r.items[1].duplicateObject,true);
 a.notEqual(r.items[1].recordId,r.items[0].recordId);
 a.equal((await acquisitionStatus(h.store,index.recordId)).counts.uniqueAcquiredObjects,1);
 a.equal((await acquireIndexedAsset({...args,selection:a2})).duplicateRecord,true);
 await a.rejects(acquireIndexedBatch({...args,selections:[a1,a1]}),/invalid_source_selection/);
});

test('organized checkout resolves a pinned commit, indexes old and recent model years and compares acquired variants',async t=>{
 const h=await fixture(t);h.git('remote','set-url','origin','https://github.com/Hellorheaven/CamaroDiag-Knowledge.git');
 const {runOrganizedCheckout}=require('./research-organized-assets.cjs');
 const put=async(year,bytes)=>{
  const rel='pending/firmware/chevrolet/camaro/'+year+'/essence/3.6/ecm/12635020-'+gitBlobHash(bytes).slice(0,12)+'.bin';
  await fs.mkdir(path.dirname(path.join(h.checkout,rel)),{recursive:true});
  await fs.writeFile(path.join(h.checkout,rel),bytes);h.git('add',rel);
  return rel;
 };
 const first=await put(1997,Buffer.from([1,2,3,4])),second=await put(2011,Buffer.from([1,2,3,5]));
 const solo='pending/firmware/chevrolet/camaro/2000/essence/3.8/ecm/12203795-'+gitBlobHash(Buffer.from([4,3,2,1])).slice(0,12)+'.bin';
 await fs.mkdir(path.dirname(path.join(h.checkout,solo)),{recursive:true});
 await fs.writeFile(path.join(h.checkout,solo),Buffer.from([4,3,2,1]));h.git('add',solo);
 h.git('-c','user.name=Fixture','-c','user.email=fixture@example.invalid','commit','-qm','organized synthetic fixture');
 const commitSha=h.git('rev-parse','HEAD'),treeSha=h.git('rev-parse','HEAD^{tree}');
 await fs.writeFile(path.join(h.checkout,first),Buffer.alloc(4,9));
 await put(2012,Buffer.from([2,2,3,4])); // staged but not in pinned commit
 const args={store:h.store,repositoryDirectory:h.checkout,commitSha};
 const plan=await runOrganizedCheckout(args);
 a.equal(plan.treeSha,treeSha);a.notEqual(plan.treeSha,plan.commitSha);
 a.equal(plan.plan.counts.files,3);a.equal(plan.plan.counts.uniqueGitObjects,3);
 a.equal(plan.plan.cohorts.length,1);a.deepEqual(plan.plan.items.map(i=>i.path),[first,solo,second]);
 a.equal(plan.acquisition,null);a.equal(plan.comparison,null);
 const result=await runOrganizedCheckout({...args,permissionToCopy:true});
 a.equal(result.indexRecordId,plan.indexRecordId);
 a.equal(result.acquisition.acquired,3);a.equal(result.acquisition.failed,0);
 a.equal(result.coverage.counts.pairedFiles,2);a.equal(result.coverage.counts.unpairedFiles,1);
 a.equal(result.coverage.counts.noMatchingReference,1);
 a.equal(result.coverage.files.find(x=>x.path===solo).comparisonState,'no_matching_reference');
 a.equal(result.coverage.reconciliation.acquired,3);
 a.equal(result.comparison.counts.compared,1);a.equal(result.comparison.counts.missing,0);
 a.equal(result.comparison.groups[0].comparisons[0].comparison.changedBytes,1);
 a.equal(result.comparison.groups[0].comparisons[0].evidence.classification,'distinct_same_size');
 a.equal(result.comparison.groups[0].reviewState,'comparison_complete_unreviewed');
 a.equal(result.comparison.classifications.distinct_same_size,1);
 a.equal(result.publicationAuthorized,false);
 a.equal(plan.comparisonRecordId,null);
 a.match(result.comparisonRecordId,/^[a-f0-9]{64}$/);
 await h.store.withBytes(result.comparisonRecordId,(bytes,record)=>{
  const evidence=JSON.parse(bytes.toString('utf8'));
  a.equal(evidence.schema,'camarodiag-private-organized-evidence-v1');
  a.equal(evidence.commitSha,commitSha);a.equal(evidence.treeSha,treeSha);
  a.equal(evidence.indexRecordId,plan.indexRecordId);
  a.equal(evidence.comparison.counts.compared,1);
  a.equal(evidence.coverage.counts.unpairedFiles,1);
  a.equal(evidence.publicationAuthorized,false);
  a.equal(record.metadata.sourceRef,'git-organized-comparison:Hellorheaven/CamaroDiag-Knowledge@'+treeSha);
 });
 const again=await runOrganizedCheckout({...args,permissionToCopy:true});
 a.equal(again.comparisonRecordId,result.comparisonRecordId);
 a(again.acquisition.items.every(item=>item.duplicateRecord));
 await a.rejects(runOrganizedCheckout({...args,commitSha:treeSha}),/source_tree_mismatch/);
 await a.rejects(runOrganizedCheckout({...args,commitSha:'main'}),/invalid_source_selection/);
});
