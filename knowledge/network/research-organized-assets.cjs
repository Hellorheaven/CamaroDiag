"use strict";
// Private intake adapter for the already organized Knowledge drop tree.
// No remote download, public index, binary modification or promotion.
const {parseAssetSourceIndex}=require('./research-asset-references.cjs');
const {acquireIndexedBatch}=require('./research-asset-acquisition.cjs');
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
   gitBlobSha:row.gitBlobSha,repository:loc.repository,ref:loc.ref,path:loc.path,
   classificationUncertain:[fuel,engine,module,reference].some(x=>['unknown','inconnu','inconnue'].includes(x))};
  items.push(item);
  if(!item.classificationUncertain){
   // Same claimed reference is a comparison lead, never proof of equivalence.
   const group=JSON.stringify([kind,make,model,fuel,engine,module,reference]);
   const members=groups.get(group)??[];members.push(item);groups.set(group,members);
  }
 }
 if(!items.length||items.length>1000)fail('invalid_source_selection');
 items.sort((a,b)=>a.path.localeCompare(b.path,'en')||a.ref.localeCompare(b.ref,'en'));
 if(new Set(items.map(x=>x.ref)).size!==1)fail('invalid_source_selection');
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
   bytes:items.reduce((n,x)=>n+x.sizeBytes,0),uncertain:items.filter(x=>x.classificationUncertain).length,comparisonCohorts:cohorts.length},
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
module.exports={planOrganizedAssets,planFromIntake,acquireOrganizedAssets};
