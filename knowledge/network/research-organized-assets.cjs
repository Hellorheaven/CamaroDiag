"use strict";
// Private intake adapter for the already organized Knowledge drop tree.
// No remote download, public index, binary modification or promotion.
const {parseAssetSourceIndex}=require('./research-asset-references.cjs');
const {acquireIndexedBatch,gitBlobHash,sourceLocator,indexLocalAssets,resolveLocalCommitTree,acquisitionStatus}=require('./research-asset-acquisition.cjs');
const {compareIntake}=require('./research-private-assets.cjs');
const SOURCE='Hellorheaven/CamaroDiag-Knowledge';
const PATH=/^pending\/(firmware|cartography)\/([a-z0-9][a-z0-9._-]{0,79})\/([a-z0-9][a-z0-9._-]{0,79})\/(\d{4})\/([a-z0-9][a-z0-9._-]{0,79})\/([a-z0-9][a-z0-9._-]{0,79})\/([a-z0-9][a-z0-9._-]{0,79})\/([0-9]{7,8}|unknown)-([a-f0-9]{12})\.(bin|hex|msq)$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
function planOrganizedAssets(parsed){
 if(!parsed||!Array.isArray(parsed.rows)||parsed.invalidCount||parsed.conflictCount)fail('invalid_asset_source_index');
 const items=[],excluded=[],seen=new Set(),groups=new Map();
 for(const row of parsed.rows)for(const loc of row.locations){
  if(loc.repository!==SOURCE||!/^pending\/(firmware|cartography)\//.test(loc.path))continue;
  const m=PATH.exec(loc.path);
  if(!m||Number(m[4])<1886||Number(m[4])>2100||m[9]!==row.gitBlobSha.slice(0,12)||
     m[10]!==row.extension||row.status!=='awaiting_review'){
   excluded.push(loc.path);continue;
  }
  const key=loc.repository+'\0'+loc.ref+'\0'+loc.path;
  if(seen.has(key))fail('invalid_source_selection');
  seen.add(key);
  const [,kind,make,model,year,fuel,engine,module,reference]=m;
  const item={kind,make,model,year:Number(year),fuel,engine,module,reference,sizeBytes:row.sizeBytes,
   gitBlobSha:row.gitBlobSha,repository:loc.repository,ref:loc.ref,treeSha:loc.treeSha,path:loc.path,extension:row.extension,
   classificationUncertain:[fuel,engine,module,reference].some(x=>['unknown','inconnu','inconnue'].includes(x))};
  items.push(item);
  if(!item.classificationUncertain&&item.extension==='bin'){
   // Same claimed reference is a comparison lead, never proof of equivalence.
   const group=JSON.stringify([kind,make,model,fuel,engine,module,reference]);
   const members=groups.get(group)??[];members.push(item);groups.set(group,members);
  }
 }
 if(!items.length||items.length>1000)fail('invalid_source_selection');
 items.sort((a,b)=>a.path.localeCompare(b.path,'en')||a.ref.localeCompare(b.ref,'en'));
 if(new Set(items.map(x=>x.ref+'\0'+(x.treeSha??''))).size!==1)fail('invalid_source_selection');
 const cohorts=[...groups.values()].filter(g=>g.length>1).map(g=>({
  reference:g[0].reference,kind:g[0].kind,make:g[0].make,model:g[0].model,fuel:g[0].fuel,engine:g[0].engine,module:g[0].module,
  members:g.map(x=>({path:x.path,year:x.year,sizeBytes:x.sizeBytes,gitBlobSha:x.gitBlobSha})).sort((a,b)=>a.path.localeCompare(b.path,'en')),
  distinctObjects:new Set(g.map(x=>x.gitBlobSha)).size,equivalenceVerified:false
 })).sort((a,b)=>a.members[0].path.localeCompare(b.members[0].path,'en'));
 const batches=[];let batch=[],bytes=0;
 for(const x of items){
  if(batch.length===50||bytes+x.sizeBytes>256*1024*1024){batches.push(batch);batch=[];bytes=0;}
  batch.push({gitBlobSha:x.gitBlobSha,repository:x.repository,ref:x.ref,path:x.path});bytes+=x.sizeBytes;
 }
 if(batch.length)batches.push(batch);
 return {schema:'camarodiag-private-organized-asset-plan-v1',items,batches,cohorts,excluded:excluded.sort(),
  counts:{files:items.length,uniqueGitObjects:new Set(items.map(x=>x.gitBlobSha)).size,
   bytes:items.reduce((n,x)=>n+x.sizeBytes,0),uncertain:items.filter(x=>x.classificationUncertain).length,comparisonCohorts:cohorts.length,unpairedFiles:items.length-cohorts.reduce((n,g)=>n+g.members.length,0)},
  publicationAuthorized:false,applicabilityVerified:false};
}
async function planFromIntake(store,indexRecordId){
 return store.withBytes(indexRecordId,bytes=>planOrganizedAssets(parseAssetSourceIndex(new TextDecoder('utf-8',{fatal:true}).decode(bytes))));
}
async function acquireOrganizedAssets({store,indexRecordId,repositoryDirectory,permissionToCopy,signal}){
 if(permissionToCopy!==true)fail('invalid_source_selection');
 const plan=await planFromIntake(store,indexRecordId);
 if(plan.excluded.length)fail('invalid_source_selection');
 const items=[];
 for(const batch of plan.batches){
  signal?.throwIfAborted();
  const result=await acquireIndexedBatch({store,indexRecordId,repositoryDirectory,signal,
   selections:batch.map(x=>({...x,permissionToCopy:true}))});
  for(const item of result.items)items.push({...item,path:batch[item.index].path,index:items.length});
 }
 return {schema:'camarodiag-private-organized-acquisition-v1',items,acquired:items.filter(x=>x.status==='awaiting_review').length,
  failed:items.filter(x=>x.status!=='awaiting_review').length,publicationAuthorized:false,independentReviewRequired:true};
}
// Describe comparison evidence without inferring which bytes are software,
// calibration, identifiers, or container metadata.
function summarizeComparison(result){
 const c=result.comparison,tail=result.endAlignedOverlap;
 const sameLength=c.referenceSize===c.observedSize;
 const alignmentImproves=!!tail&&tail.changedBytes<c.changedBytes;
 const classification=c.identical?'byte_identical':sameLength?'distinct_same_size':
  alignmentImproves?'distinct_size_alignment_lead':'distinct_size';
 return {classification,comparedBytes:c.comparedBytes,changedBytes:c.changedBytes,
  sizeDifferenceBytes:Math.abs(c.referenceSize-c.observedSize),
  changedFraction:c.changedBytes/c.comparedBytes,
  endAlignmentImproves:alignmentImproves,
  endAlignedChangedFraction:tail?tail.changedBytes/tail.comparedBytes:null,
  firmwareEquivalenceVerified:false,retainOriginals:true};
}
// Compare verified, already admitted private binaries only. All pairs, no
// deletion, no inferred equivalent firmware, and no new publication path.
async function compareOrganizedAssets({store,indexRecordId,signal}){
 const plan=await planFromIntake(store,indexRecordId);
 if(plan.excluded.length)fail('invalid_source_selection');
 const byPath=new Map(plan.items.map(x=>[x.path,x]));
 const needed=new Map();
 let pairs=0,budget=0;
 for(const group of plan.cohorts){
  for(const member of group.members){
   const item=byPath.get(member.path);
   if(!item||!(/^[a-f0-9]{40}$/).test(item.treeSha??''))fail('invalid_source_selection');
   needed.set(sourceLocator(item),item);
  }
  for(let i=0;i<group.members.length;i++)for(let j=i+1;j<group.members.length;j++){
   if(++pairs>256||(budget+=group.members[i].sizeBytes+group.members[j].sizeBytes)>512*1024*1024)fail('research_acquisition_budget');
  }
 }
 const matched=new Map(),seen=new Set();let offset=0,checked=0;
 for(;;){
  signal?.throwIfAborted();
  const page=await store.list({offset,limit:100});
  if(!Array.isArray(page?.items)||page.items.length>100)fail('invalid_intake_page');
  for(const item of page.items){
   signal?.throwIfAborted();
   if(seen.has(item.recordId)||seen.size>=10000)fail('intake_changed');
   seen.add(item.recordId);
   if(item.recordId===indexRecordId)continue;
   const record=await store.inspect(item.recordId),loc=record.metadata?.sourceRef,expected=needed.get(loc);
   if(!expected)continue;
   if(record.sizeBytes!==expected.sizeBytes||(checked+=record.sizeBytes)>256*1024*1024)fail('invalid_private_asset');
   await store.withBytes(item.recordId,(bytes,current)=>{
    if(current.metadata?.sourceRef!==loc||current.formatHint!=='unknown'||bytes.length!==expected.sizeBytes||gitBlobHash(bytes)!==expected.gitBlobSha)fail('source_blob_mismatch');
   });
   if(matched.has(expected.path)&&matched.get(expected.path)!==item.recordId)fail('ambiguous_source_blob');
   matched.set(expected.path,item.recordId);
  }
  if(page.nextOffset===null)break;
  if(!page.items.length||page.nextOffset!==offset+page.items.length)fail('invalid_intake_page');
  offset=page.nextOffset;
 }
 const groups=[];let compared=0,missing=0;
 const classifications={byte_identical:0,distinct_same_size:0,distinct_size_alignment_lead:0,distinct_size:0};
 for(const group of plan.cohorts){
  const comparisons=[];
  for(let i=0;i<group.members.length;i++)for(let j=i+1;j<group.members.length;j++){
   signal?.throwIfAborted();
   const left=group.members[i].path,right=group.members[j].path,a=matched.get(left),b=matched.get(right);
   if(!a||!b){comparisons.push({left,right,status:'awaiting_private_acquisition'});missing++;continue;}
   const result=await compareIntake(store,a,b);
   const evidence=summarizeComparison(result);classifications[evidence.classification]++;
   comparisons.push({left,right,status:'compared',comparison:result.comparison,endAlignedOverlap:result.endAlignedOverlap,evidence,equivalenceVerified:false});compared++;
  }
  groups.push({...group,comparisons,reviewState:comparisons.some(x=>x.status!=='compared')?'incomplete':'comparison_complete_unreviewed'});
 }
 return {schema:'camarodiag-private-organized-comparison-v1',groups,
  counts:{groups:groups.length,pairs,compared,missing},classifications,publicationAuthorized:false,independentReviewRequired:true};
}
// Single entry point for the owner's organized Knowledge checkout. Derive
// the source index directly from the immutable commit, without a manually
// maintained list or a mutable worktree. Planning alone admits metadata.
async function runOrganizedCheckout({store,repositoryDirectory,commitSha,permissionToCopy=false,signal}){
 if(typeof permissionToCopy!=='boolean')fail('invalid_source_selection');
 const treeSha=await resolveLocalCommitTree({repositoryDirectory,repository:SOURCE,commitSha,signal});
 const index=await indexLocalAssets({store,repositoryDirectory,signal,source:{
  repository:SOURCE,ref:'main',treeSha,rights:'owner-supplied; redistribution not reviewed',category:'organized pending assets'
 }});
 const indexRecordId=index.recordId,plan=await planFromIntake(store,indexRecordId);
 if(plan.excluded.length)fail('invalid_source_selection');
 let acquisition=null,comparison=null,comparisonRecordId=null,coverage=null;
 if(permissionToCopy){
  acquisition=await acquireOrganizedAssets({store,indexRecordId,repositoryDirectory,permissionToCopy,signal});
  comparison=await compareOrganizedAssets({store,indexRecordId,signal});
  // Reconcile all indexed objects, including files with no comparison peer.
  // A repeated import count does not itself prove coverage of the intake.
  const status=await acquisitionStatus(store,indexRecordId,{offset:0,limit:1,signal});
  const cohortPaths=new Set(plan.cohorts.flatMap(g=>g.members.map(m=>m.path)));
  const byPath=new Map(acquisition.items.map(x=>[x.path,x]));
  const files=plan.items.map(x=>{
   const admitted=byPath.get(x.path);
   const comparisonState=cohortPaths.has(x.path)?'comparison_peer_available':
    x.classificationUncertain?'classification_required':x.extension!=='bin'?'non_binary_review':'no_matching_reference';
   return {path:x.path,status:admitted?.status??'not_acquired',
    recordId:admitted?.recordId??null,comparisonState};
  });
  coverage={reconciliation:status.counts,files,counts:{
   pairedFiles:files.filter(x=>x.comparisonState==='comparison_peer_available').length,
   unpairedFiles:files.filter(x=>x.comparisonState!=='comparison_peer_available').length,
   classificationRequired:files.filter(x=>x.comparisonState==='classification_required').length,
   nonBinaryReview:files.filter(x=>x.comparisonState==='non_binary_review').length,
   noMatchingReference:files.filter(x=>x.comparisonState==='no_matching_reference').length
  }};
  signal?.throwIfAborted();
  // Retain the comparison evidence in the existing private intake. A
  // repeat of the same snapshot and findings yields the same record ID.
  // Never publish the report or embed any of the original binary bytes.
  const bytes=Buffer.from(JSON.stringify({schema:'camarodiag-private-organized-evidence-v1',
   commitSha,treeSha,indexRecordId,comparison,coverage,publicationAuthorized:false,applicabilityVerified:false}));
  try{
   const admitted=await store.importBytes(bytes,{kindHint:'unknown',origin:'manual_review',
    sourceRef:'git-organized-comparison:'+SOURCE+'@'+treeSha});
   comparisonRecordId=admitted.recordId;
  }finally{bytes.fill(0);}
 }
 return {schema:'camarodiag-organized-checkout-run-v1',commitSha,treeSha,indexRecordId,
  plan,acquisition,comparison,comparisonRecordId,coverage,publicationAuthorized:false,applicabilityVerified:false};
}
async function main(args){
 if(args.length===1&&args[0]==='--help'){
  console.log('Usage: node research-organized-assets.cjs <absolute Knowledge checkout> <commit SHA> <absolute private intake> [--acquire]');
  return;
 }
 if((args.length!==3&&args.length!==4)||(args.length===4&&args[3]!=='--acquire'))fail('invalid_source_selection');
 const [repositoryDirectory,commitSha,intakeDirectory]=args;
 const {openPrivateIntake}=require('./private-research-intake.cjs');
 const store=await openPrivateIntake(intakeDirectory);
 const result=await runOrganizedCheckout({store,repositoryDirectory,commitSha,permissionToCopy:args[3]==='--acquire'});
 // Private details remain in intake / caller memory; stdout reports only
 // aggregate coverage and the pinned snapshot, not paths or binary data.
 console.log(JSON.stringify({commitSha:result.commitSha,treeSha:result.treeSha,indexRecordId:result.indexRecordId,
  planned:result.plan.counts,acquired:result.acquisition?.acquired??null,failed:result.acquisition?.failed??null,
  comparison:result.comparison?.counts??null,classifications:result.comparison?.classifications??null,coverage:result.coverage?.counts??null,reconciliation:result.coverage?.reconciliation??null,comparisonRecordId:result.comparisonRecordId,publicationAuthorized:false}));
 if(result.acquisition?.failed||result.comparison?.counts.missing||result.coverage?.reconciliation.integrityConflicts)process.exitCode=1;
}
if(require.main===module)main(process.argv.slice(2)).catch(e=>{
 console.error('Organized intake failed: '+(typeof e?.code==='string'&&/^[a-z_]+$/.test(e.code)?e.code:'unexpected_error'));
 process.exitCode=1;
});
module.exports={planOrganizedAssets,planFromIntake,acquireOrganizedAssets,compareOrganizedAssets,runOrganizedCheckout,summarizeComparison};
