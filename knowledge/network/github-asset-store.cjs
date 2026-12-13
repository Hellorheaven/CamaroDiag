"use strict";
const MAX=64*1024*1024; // Shared reviewed-object upper bound; quarantine chunks are smaller.
const MAX_CIPHER=MAX+29;
const NAME=/^object-[a-f0-9]{64}\.enc$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const integer=n=>Number.isSafeInteger(n)&&n>0;
// Only approved encrypted objects, never plaintext. No caller-supplied URLs,
// release IDs from another repository, token redirects or automatic deletions.
function createReleaseStore({token,repository='Hellorheaven/CamaroDiag-Knowledge',tag,fetchImpl=fetch,quarantine=false}){
 if(typeof token!=='string'||!token||!/^[-A-Za-z0-9_.]+\/[-A-Za-z0-9_.]+$/.test(repository)||!(quarantine?tag==='research-quarantine-v1':/^technical-objects-v[1-9][0-9]*$/.test(tag)))fail('invalid_asset_store');
 const api='https://api.github.com/repos/'+repository,upload='https://uploads.github.com/repos/'+repository;
 const headers={Authorization:'Bearer '+token,'X-GitHub-Api-Version':'2022-11-28',Accept:'application/vnd.github+json'};
 async function request(url,options={}){try{return await fetchImpl(url,{...options,signal:AbortSignal.timeout(120000),redirect:'manual'});}catch{fail('asset_transport_failure');}}
 async function json(path,method='GET',body){const r=await request(api+path,{method,headers:{...headers,'Content-Type':'application/json'},body:body===undefined?undefined:JSON.stringify(body)});if(!r.ok)throw Object.assign(Error('asset_http_failure'),{code:'asset_http_failure',status:r.status});return r.json();}
 async function getRelease(){let r;try{r=await json('/releases/tags/'+tag);}catch(e){if(e.status!==404)throw e;try{r=await json('/releases','POST',{tag_name:tag,target_commitish:'main',name:quarantine?'Encrypted research quarantine':'Encrypted technical objects',body:quarantine?'Unreviewed encrypted research. Not part of the production corpus.':'Encrypted technical objects.',draft:false,prerelease:quarantine,make_latest:'false'});}catch(e2){if(![422,409].includes(e2.status)&&e2.code!=='asset_transport_failure')throw e2;r=await json('/releases/tags/'+tag);}}if(!integer(r.id)||r.tag_name!==tag||r.draft!==false||(quarantine&&r.prerelease!==true))fail('invalid_asset_release');return r.id;}
 async function list(releaseId){if(!integer(releaseId))fail('invalid_asset_release');const rows=[];for(let page=1;page<=10;page++){const found=await json('/releases/'+releaseId+'/assets?per_page=100&page='+page);if(!Array.isArray(found)||found.length>100)fail('invalid_asset_release');rows.push(...found);if(found.length<100)return rows;}return rows;}
 async function bounded(r,expected){if(!r.ok||!r.body)fail('asset_download_failure');const len=r.headers.get('content-length');if(len!==null&&Number(len)!==expected)fail('asset_size_mismatch');const chunks=[];const reader=r.body.getReader();let total=0;try{while(true){const {done,value}=await reader.read();if(done)break;total+=value.length;if(total>expected){await reader.cancel();fail('asset_size_mismatch');}chunks.push(Buffer.from(value));}if(total!==expected)fail('asset_size_mismatch');return Buffer.concat(chunks,total);}finally{reader.releaseLock();}}
 async function read(s){if(!integer(s.releaseId)||!integer(s.assetId)||!NAME.test(s.name)||!Number.isSafeInteger(s.encryptedSize)||s.encryptedSize<30||s.encryptedSize>MAX_CIPHER)fail('invalid_asset_storage');const found=(await list(s.releaseId)).find(x=>x.id===s.assetId);if(!found||found.name!==s.name||found.size!==s.encryptedSize||found.state!=='uploaded')fail('asset_missing');
   let r=await request(api+'/releases/assets/'+s.assetId,{headers:{...headers,Accept:'application/octet-stream'}});
   if([301,302,303,307,308].includes(r.status)){const location=r.headers.get('location');let u;try{u=new URL(location);}catch{fail('invalid_asset_redirect');}if(u.protocol!=='https:'||u.username||u.password||u.port||!['release-assets.githubusercontent.com','objects.githubusercontent.com'].includes(u.hostname))fail('invalid_asset_redirect');r=await request(u.href);}
   return bounded(r,s.encryptedSize);
 }
 async function ensure(name,encrypted,verifyExisting){if(!NAME.test(name)||!Buffer.isBuffer(encrypted)||encrypted.length<30||encrypted.length>MAX_CIPHER||typeof verifyExisting!=='function')fail('invalid_asset_storage');const releaseId=await getRelease();let rows=await list(releaseId);let row=rows.find(x=>x.name===name);
   if(!row){if(rows.length>=900)fail('asset_release_capacity');try{const r=await request(upload+'/releases/'+releaseId+'/assets?name='+encodeURIComponent(name),{method:'POST',headers:{...headers,'Content-Type':'application/octet-stream','Content-Length':String(encrypted.length)},body:encrypted});if(!r.ok)throw Object.assign(Error('asset_http_failure'),{code:'asset_http_failure',status:r.status});row=await r.json();}catch(e){if(![409,422,502,503,504].includes(e.status)&&e.code!=='asset_transport_failure')throw e;rows=await list(releaseId);row=rows.find(x=>x.name===name);if(!row)fail('asset_upload_retry');}}
   if(row.name!==name||row.size!==encrypted.length||row.state!=='uploaded'||!integer(row.id))fail('asset_upload_retry');const stored={releaseId,assetId:row.id,name,encryptedSize:row.size};const data=await read(stored);try{const checked=verifyExisting(data);if(checked.encryptedSize!==row.size||!(/^[a-f0-9]{64}$/).test(checked.encryptedSha256))fail('asset_hash_mismatch');return {releaseId,assetId:row.id,...checked};}finally{data.fill(0);}
 }
 // Recovery is read-only and restricted to the isolated quarantine release.
 async function listResearchObjects(){
  if(!quarantine)fail('invalid_asset_store');
  const release=await json('/releases/tags/'+tag);
  if(!integer(release.id)||release.tag_name!==tag||release.draft!==false||release.prerelease!==true)fail('invalid_asset_release');
  const rows=await list(release.id);
  if(rows.length>=900)fail('asset_release_capacity');
  return rows.filter(r=>r.state==='uploaded'&&NAME.test(r.name)&&integer(r.id)&&integer(r.size)&&r.size>=30&&r.size<=1024*1024+29)
   .map(r=>({releaseId:release.id,assetId:r.id,name:r.name,encryptedSize:r.size}));
 }
 return quarantine?{ensure,read,listResearchObjects}:{ensure,read};
}
function createGitHubAssetStore(options){return createReleaseStore({...options,tag:options.tag??'technical-objects-v1',quarantine:false});}
function createResearchQuarantineStore(options){return createReleaseStore({...options,repository:'Hellorheaven/CamaroDiag-Knowledge',tag:'research-quarantine-v1',quarantine:true});}
module.exports={createGitHubAssetStore,createResearchQuarantineStore};
