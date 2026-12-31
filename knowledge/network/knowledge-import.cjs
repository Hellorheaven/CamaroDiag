"use strict";
// A single maintainer CLI. Import and inventory need no remote credentials.
// Only explicit reviewed promotion opens the protected Knowledge connection.
const fs=require('node:fs/promises'),path=require('node:path'),crypto=require('node:crypto');
const {openPrivateIntake,readFile}=require('./private-research-intake.cjs');
const {importHistoricalArchive}=require('./research-archive-intake.cjs');
const {acquireIndexedAsset,acquireIndexedBatch,acquisitionStatus,indexLocalAssets}=require('./research-asset-acquisition.cjs');
const {planFromIntake,acquireOrganizedAssets,compareOrganizedAssets}=require('./research-organized-assets.cjs');
const {analyzeResearch}=require('./research-candidate-analysis.cjs');
const {scanIntake,pageInventory}=require('./research-global-inventory.cjs');
const {compareInventory,pageComparison}=require('./research-corpus-comparison.cjs');
const {createSourceDossier,draftDocumentary}=require('./research-review-dossier.cjs');
const {inspectPrivateAsset,inspectPrivateStructure,compareIntake,compareIntakeCohort}=require('./research-private-assets.cjs');
const {publicationStatus}=require('./research-publication-status.cjs');
const {recoverResearchReceipt,restoreResearch}=require('./migrate-research-quarantine.cjs');
const {createResearchQuarantineStore}=require('./github-asset-store.cjs');
const {statement,signedBytes,createIntakePromoter}=require('./research-intake-promotion.cjs');
const {createReader}=require('./encrypted-codec.cjs');
const {createGitHubPackageStore}=require('./github-package-store.cjs');
const {createGitHubAssetStore}=require('./github-asset-store.cjs');
const {createObjectCodec}=require('./ecu-asset-library.cjs');
const {keyBytes,envelopeCodec,createGitHubPublicationQueue}=require('./github-publication-queue.cjs');
const {parseTrustedReviewers}=require('./table-review-attestation.cjs');
const PUBLIC_KEY='-----BEGIN PUBLIC KEY-----\nMCowBQYDK2VwAyEA0aSwn2Hi2ukB2kWvivAzP/aBSLsROzbcwtYZEzuTOwY=\n-----END PUBLIC KEY-----\n';
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
const fail=code=>{throw Object.assign(Error(code),{code});};
const HELP=`Private Knowledge import (trusted POSIX host only)
Set KNOWLEDGE_INTAKE_DIR to an existing absolute 0700 directory outside Git.

  knowledge-import.cjs import <file> <metadata.json>
  knowledge-import.cjs batch <manifest.json>
  knowledge-import.cjs import-archive <restored-research.tar.gz>
  knowledge-import.cjs recover-historical
  knowledge-import.cjs list [offset] [limit]
  knowledge-import.cjs inspect <record-id>
  knowledge-import.cjs submissions <record-id>
  knowledge-import.cjs publication-status <record-id>
  knowledge-import.cjs analyze <record-id> [offset] [limit]
  knowledge-import.cjs inventory [all|dtc|signal|generic_pid|asset_reference] [offset] [limit]
  knowledge-import.cjs compare-corpus [priority] [offset] [limit]
  knowledge-import.cjs review-dossier <record-id> [offset] [limit]
  knowledge-import.cjs draft-documentary <record-id> <selection.json>
  knowledge-import.cjs index-local-assets <absolute-local-checkout> <source.json>
  knowledge-import.cjs acquire-indexed-asset <index-record-id> <selection.json> <absolute-local-checkout>
  knowledge-import.cjs acquire-indexed-batch <index-record-id> <selections.json> <absolute-local-checkout>
  knowledge-import.cjs plan-organized-assets <index-record-id>
  knowledge-import.cjs compare-organized-assets <index-record-id>
  knowledge-import.cjs acquire-organized-assets <index-record-id> <absolute-local-checkout> --permission-to-copy
  knowledge-import.cjs asset-acquisition-status <index-record-id> [offset] [limit]
  knowledge-import.cjs asset-check <record-id> [vehicle.json]
  knowledge-import.cjs asset-structure <record-id>
  knowledge-import.cjs asset-compare <reference-record-id> <candidate-record-id>
  knowledge-import.cjs asset-compare-cohort <reference-record-id> <candidate-1> <candidate-2> [candidate-3]
  knowledge-import.cjs review-statement <record-id> <approved-payload.json> <reviewer-key-id>
  knowledge-import.cjs promote <record-id> <signed-review.json>

Metadata: {"kindHint":"documentation","origin":"public_document","sourceRef":"source locator"}
Batch: {"files":[{"file":"relative/path","metadata":{...}}]} (paths relative to manifest).
Local index source: {"repository":"owner/repo","ref":"main","treeSha":"<40 hex characters>","rights":"license to review","category":"candidate assets"}.
The index reads a pinned Git tree and is stored privately; no file content is downloaded.
Acquisition selection: {"gitBlobSha":"<40 hex characters>","repository":"owner/repo","ref":"main","path":"generic.bin","permissionToCopy":true}.
Only use permissionToCopy when the maintainer actually has permission to copy the file.
Batch selections.json is an array of 1–50 explicit selections from the same repository (256 MiB total maximum).
The checkout must already exist, with the indexed tree/blob locally available; no network fetch.
This imports unreviewed content into private intake, not Knowledge. Git identity is not a rights review.
Review statement uses a verified current catalogue; sign the returned signingBytes
with the separately held Ed25519 reviewer key, then form {statement,payload,signature}.
The approved payload is the existing documentary patch or {kind:"asset",descriptor,assessment,referenceIds}.
Promotion uses protected KNOWLEDGE_REPO_TOKEN, KNOWLEDGE_ENCRYPTION_KEY,
KNOWLEDGE_CONTENT_KEY_ID, KNOWLEDGE_QUEUE_KEY and KNOWLEDGE_DOCUMENTARY_REVIEWERS.
No release signing private key needed. Unreviewed input never leaves the local host.
Use inspect only in a private terminal; its provenance and hashes are not shareable.`;
async function json(file,max=1024*1024){const bytes=await readFile(file,max);try{return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));}finally{bytes.fill(0);}}
const integer=(s,min,max)=>{if(typeof s!=='string'||! /^(0|[1-9][0-9]*)$/.test(s)||!Number.isSafeInteger(Number(s))||Number(s)<min||Number(s)>max)fail('invalid_intake_page');return Number(s);};
async function batchImport(store,manifestPath){
 const manifest=await json(manifestPath,256*1024);
 if(!exact(manifest,['files'])||!Array.isArray(manifest.files)||manifest.files.length<1||manifest.files.length>100)fail('invalid_intake_manifest');
 const root=await fs.realpath(path.dirname(path.resolve(manifestPath))),files=[];
 for(const item of manifest.files){
  if(!exact(item,['file','metadata'])||typeof item.file!=='string'||!item.file||path.isAbsolute(item.file)||
     item.file.split(/[\\/]/).some(s=>s==='..'||s==='.'||!s))fail('invalid_intake_manifest');
  let file=root;
  for(const segment of item.file.split(/[\\/]/)){
   file=path.join(file,segment);if((await fs.lstat(file)).isSymbolicLink())fail('invalid_intake_manifest');
  }
  const real=await fs.realpath(file);
  if(!real.startsWith(root+path.sep))fail('invalid_intake_manifest');
  files.push({file:real,metadata:item.metadata});
 }
 const items=[];
 for(const [index,item] of files.entries()){
  try{items.push({index,...await store.importFile(item.file,item.metadata)});}
  catch{items.push({index,status:'import_failed'});}
 }
 return {items,imported:items.filter(x=>x.status!=='import_failed').length,failed:items.filter(x=>x.status==='import_failed').length};
}
async function withRemote(env,needQueue,consume){
 let content,queueKey;
 try{
  content=keyBytes(env.KNOWLEDGE_ENCRYPTION_KEY);
  const id=env.KNOWLEDGE_CONTENT_KEY_ID,token=env.KNOWLEDGE_REPO_TOKEN;
  if(!/^[a-f0-9]{32}$/.test(id??'')||!token)fail('missing_configuration');
  const repository=createGitHubPackageStore({token}),reader=createReader({trustedPublicKey:PUBLIC_KEY,signingKeyId:'seed-01',
   resolveKey:async keyId=>{if(keyId!==id)fail('unknown_content_key');return content;}});
  const loadSnapshot=async()=>{const {corpus,manifest}=await reader.open((await repository.readHead()).files);return {corpus,sequence:manifest.sequence};};
  if(!needQueue)return await consume({loadSnapshot});
  queueKey=keyBytes(env.KNOWLEDGE_QUEUE_KEY);if(crypto.timingSafeEqual(content,queueKey))fail('invalid_keys');
  const trustedReviewers=parseTrustedReviewers(env.KNOWLEDGE_DOCUMENTARY_REVIEWERS,{releasePublicKey:PUBLIC_KEY});
  const queue=createGitHubPublicationQueue({repository,envelopes:envelopeCodec(queueKey)});
  return await consume({loadSnapshot,queue,queueKey,trustedReviewers,releasePublicKey:PUBLIC_KEY,objectCodec:createObjectCodec(content,id),storage:createGitHubAssetStore({token})});
 }finally{content?.fill(0);queueKey?.fill(0);}
}
async function lookupRemoteQueue(env,items){
 const key=keyBytes(env.KNOWLEDGE_QUEUE_KEY);
 try{
  const repository=createGitHubPackageStore({token:env.KNOWLEDGE_REPO_TOKEN});
  const queue=createGitHubPublicationQueue({repository,envelopes:envelopeCodec(key)});
  return await queue.lookupReviewedBatch(items);
 }finally{key.fill(0);}
}
async function run(args,{env=process.env,openStore=openPrivateIntake,remote=withRemote,lookupQueue=lookupRemoteQueue}={}){
 const [cmd,a,b,c]=args;
 if(!cmd||cmd==='--help')return {help:HELP};
 const sizes={import:[3],batch:[2],'import-archive':[2],'recover-historical':[1],list:[1,2,3],inspect:[2],submissions:[2],'publication-status':[2],analyze:[2,3,4],inventory:[1,2,3,4],'compare-corpus':[1,2,3,4],'review-dossier':[2,3,4],'draft-documentary':[3],'index-local-assets':[3],'acquire-indexed-asset':[4],'acquire-indexed-batch':[4],'plan-organized-assets':[2],'compare-organized-assets':[2],'acquire-organized-assets':[4],'asset-acquisition-status':[2,3,4],'asset-check':[2,3],'asset-structure':[2],'asset-compare':[3],'asset-compare-cohort':[4,5],'review-statement':[4],promote:[3]};
 if(!Object.hasOwn(sizes,cmd)||!sizes[cmd].includes(args.length))fail('invalid_intake_command');
 const store=await openStore(env.KNOWLEDGE_INTAKE_DIR);
 switch(cmd){
  case 'import':return store.importFile(a,await json(b,16384));
  case 'batch':return batchImport(store,a);
  case 'import-archive':{
   const bytes=await readFile(a,64*1024*1024);try{return await importHistoricalArchive(store,bytes);}finally{bytes.fill(0);}
  }
  case 'recover-historical':{
   const key=keyBytes(env.KNOWLEDGE_QUEUE_KEY);let bytes;
   try{
    const storage=createResearchQuarantineStore({token:env.KNOWLEDGE_REPO_TOKEN});
    const {receipt}=await recoverResearchReceipt(key,storage);
    bytes=await restoreResearch(receipt,key,storage);
    return await importHistoricalArchive(store,bytes);
   }finally{bytes?.fill(0);key.fill(0);}
  }
  case 'list':return store.list({offset:a===undefined?0:integer(a,0,10000),limit:b===undefined?50:integer(b,1,100)});
  case 'inspect':return store.inspect(a);
  case 'submissions':return store.submissions(a);
  case 'publication-status':return publicationStatus(store,a,items=>lookupQueue(env,items));
  case 'index-local-assets':return indexLocalAssets({store,repositoryDirectory:a,source:await json(b,8192)});
  case 'acquire-indexed-asset':return acquireIndexedAsset({store,indexRecordId:a,selection:await json(b,8192),repositoryDirectory:c});
  case 'acquire-indexed-batch':return acquireIndexedBatch({store,indexRecordId:a,selections:await json(b,128*1024),repositoryDirectory:c});
  case 'plan-organized-assets':return planFromIntake(store,a);
  case 'compare-organized-assets':return compareOrganizedAssets({store,indexRecordId:a});
  case 'acquire-organized-assets':return acquireOrganizedAssets({store,indexRecordId:a,repositoryDirectory:b,permissionToCopy:c==='--permission-to-copy'});
  case 'asset-acquisition-status':return acquisitionStatus(store,a,{offset:b===undefined?0:integer(b,0,10000),limit:c===undefined?50:integer(c,1,100)});
  case 'asset-check':{
   const vehicle=b===undefined?undefined:await json(b,8192);
   return remote(env,false,async({loadSnapshot})=>{
    const {corpus,sequence}=await loadSnapshot();
    return store.withBytes(a,(bytes,record)=>inspectPrivateAsset(bytes,record,corpus,sequence,{vehicle}));
   });
  }
  case 'asset-structure':return store.withBytes(a,(bytes,record)=>inspectPrivateStructure(bytes,record));
  case 'asset-compare':return compareIntake(store,a,b);
  case 'asset-compare-cohort':return compareIntakeCohort(store,a,args.slice(2));
  case 'review-dossier':
  case 'draft-documentary':{
   const selection=cmd==='draft-documentary'?await json(b,128*1024):null,inventory=await scanIntake(store);
   return remote(env,false,async({loadSnapshot})=>{
    const {corpus,sequence}=await loadSnapshot(),comparison=compareInventory(inventory,corpus,sequence);
    return store.withBytes(a,(bytes,record)=>{
     const input={bytes,record,inventory,comparison,corpus};
     return selection?draftDocumentary({...input,selection}):createSourceDossier({...input,offset:b===undefined?0:integer(b,0,50000),limit:c===undefined?25:integer(c,1,100)});
    });
   });
  }
  case 'compare-corpus':{
   const inventory=await scanIntake(store);
   return remote(env,false,async({loadSnapshot})=>{const {corpus,sequence}=await loadSnapshot();return pageComparison(compareInventory(inventory,corpus,sequence),{priority:a??'all',offset:b===undefined?0:integer(b,0,50000),limit:c===undefined?50:integer(c,1,100)});});
  }
  case 'inventory':return pageInventory(await scanIntake(store),{kind:a??'all',offset:b===undefined?0:integer(b,0,50000),limit:c===undefined?50:integer(c,1,100)});
  case 'analyze':return store.withBytes(a,(bytes,record)=>analyzeResearch(bytes,record,{offset:b===undefined?0:integer(b,0,20000),limit:c===undefined?50:integer(c,1,100)}));
  case 'review-statement':{
   const payload=await json(b);
   return remote(env,false,async({loadSnapshot})=>store.withBytes(a,async(_,record)=>{
    const snapshot=await loadSnapshot(),s=statement(record,snapshot.sequence,payload,c);
    return {statement:s,signingBytes:signedBytes(s).toString('utf8')};
   }));
  }
  case 'promote':{
   const bundle=await json(b,2*1024*1024);
   return remote(env,true,options=>createIntakePromoter({store,...options}).promote(a,bundle));
  }
 }
}
if(require.main===module)run(process.argv.slice(2)).then(r=>{
 if(r.help)console.log(r.help);else console.log(JSON.stringify(r));if(r.failed)process.exitCode=2;
}).catch(e=>{console.error('Knowledge import operation not completed. '+(/^[a-z_]{1,64}$/.test(e?.code??'')?e.code:'Check local configuration and review.'));process.exitCode=1;});
module.exports={run,batchImport};
