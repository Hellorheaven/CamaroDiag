"use strict";
const NAMES=['knowledge.enc','manifest.json','manifest.sig'];
const SHA=/^[a-f0-9]{40}$/;
const UUID='[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}';
const QUEUE_PATH=new RegExp('^(?:(?:pending|review)/(?:firmware/|cartography/|definitions/|community/)?|receipts/)'+UUID+'\\.enc$');
const QUEUE_DIR=/^(?:(?:pending|review)(?:\/(?:firmware|cartography|definitions|community))?|receipts)$/;
const allowed=p=>NAMES.includes(p)||QUEUE_PATH.test(p);
const limit=p=>p==='knowledge.enc'?16*1024*1024:NAMES.includes(p)?65536:2*1024*1024;
function createGitHubPackageStore({token,repository='Hellorheaven/CamaroDiag-Knowledge',fetchImpl=fetch}){
  if(!token||!/^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(repository))throw Error('invalid_repository_config');
  const base='https://api.github.com/repos/'+repository;
  async function api(path,method='GET',body){let r;try{r=await fetchImpl(base+path,{method,headers:{Authorization:'Bearer '+token,Accept:'application/vnd.github+json','X-GitHub-Api-Version':'2022-11-28','Content-Type':'application/json'},body:body===undefined?undefined:JSON.stringify(body),redirect:'error',signal:AbortSignal.timeout(30000)});}catch{throw Object.assign(Error('github_transport'),{code:'github_transport'});}if(!r.ok)throw Object.assign(Error('github_http_'+r.status),{status:r.status});return r.json();}
  const sha=x=>{if(typeof x!=='string'||!SHA.test(x))throw Error('invalid_git_sha');return x;};
  async function head(){return sha((await api('/git/ref/heads/main')).object.sha);}
  async function readHead(){
    const h=await head(),commit=await api('/git/commits/'+h),treeSha=sha(commit.tree.sha);
    const t=await api('/git/trees/'+treeSha+'?recursive=1');
    if(t.truncated||!Array.isArray(t.tree))throw Error('unexpected_package_tree');
    const rows=new Map();
    for(const row of t.tree){if(row.type==='tree'&&QUEUE_DIR.test(row.path))continue;
      if(!allowed(row.path)||row.type!=='blob'||row.mode!=='100644'||!Number.isSafeInteger(row.size)||row.size<1||row.size>limit(row.path)||rows.has(row.path))throw Error('unexpected_package_tree');
      sha(row.sha);rows.set(row.path,row);}
    if(!NAMES.every(n=>rows.has(n)))throw Error('missing_package_files');
    return {sha:h,treeSha,rows};
  }
  async function readFile(snapshot,path){const row=snapshot.rows.get(path);if(!row)throw Error('missing_blob');const b=await api('/git/blobs/'+sha(row.sha));if(b.encoding!=='base64')throw Error('unexpected_blob_encoding');const bytes=Buffer.from(b.content,'base64');if(bytes.length!==row.size)throw Error('invalid_blob_size');return bytes;}
  async function readPackage(snapshot){const files={};for(const n of NAMES)files[n]=await readFile(snapshot,n);return files;}
  // Every queue transition and package replacement uses the same branch CAS.
  // base_tree retains arrivals/receipts not touched by this transaction.
  async function commitCAS(snapshot,edits){const expected=sha(snapshot.sha);if(await head()!==expected)return null;
    if(!edits||!Object.keys(edits).length)throw Error('empty_edits');
    const packageCount=NAMES.filter(n=>Object.hasOwn(edits,n)).length;
    if(packageCount!==0&&packageCount!==3)throw Error('partial_package');
    const tree=[];
    for(const [path,value] of Object.entries(edits)){if(!allowed(path))throw Error('invalid_path');
      if(value===null){if(NAMES.includes(path)||!snapshot.rows.has(path))throw Error('invalid_delete');tree.push({path,mode:'100644',type:'blob',sha:null});continue;}
      if(!Buffer.isBuffer(value)||!value.length||value.length>limit(path))throw Error('invalid_file');
      const blob=await api('/git/blobs','POST',{encoding:'base64',content:value.toString('base64')});tree.push({path,mode:'100644',type:'blob',sha:sha(blob.sha)});}
    const t=await api('/git/trees','POST',{base_tree:sha(snapshot.treeSha),tree});
    const commit=sha((await api('/git/commits','POST',{message:packageCount?'Publish knowledge package':'Update encrypted queue',tree:sha(t.sha),parents:[expected]})).sha);
    try{const r=await api('/git/refs/heads/main','PATCH',{sha:commit,force:false});if(r.object?.sha!==commit)throw Error('unexpected_ref');return commit;}
    catch(e){let h;try{h=await head();}catch{throw Object.assign(Error('ambiguous_publish'),{code:'ambiguous_publish'});}if(h===commit)return commit;if(h!==expected||e.status===409||e.status===422)return null;throw Object.assign(Error('ambiguous_publish'),{code:'ambiguous_publish'});}
  }
  // Compatibility with the existing publication engine. Retains queue files.
  async function publishCAS(expected,files){if(await head()!==expected)return null;const s=await readHead();if(s.sha!==expected)return null;if(Object.keys(files).sort().join(',')!==NAMES.slice().sort().join(','))throw Error('unexpected_package_files');return commitCAS(s,files);}
  return {readHead:async()=>{const s=await readHead();return {...s,files:await readPackage(s)};},readSnapshot:readHead,readFile,readPackage,commitCAS,publishCAS};
}
module.exports={createGitHubPackageStore};
