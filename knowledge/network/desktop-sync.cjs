"use strict";
// Native desktop host adapter. Direct GitHub metadata and encrypted artifacts;
// content key comes from the local build envelope or authorized developer host.
// Wake-up events carry no authority. Every sync verifies a fresh signed head.
const crypto=require('node:crypto');
const MAX=16*1024*1024,SHA=/^[a-f0-9]{64}$/,COMMIT=/^[a-f0-9]{40}$/;
const ROOT='https://raw.githubusercontent.com/Hellorheaven/CamaroDiag-Knowledge/';
const fail=code=>{throw Object.assign(Error(code),{code});};
const hash=b=>crypto.createHash('sha256').update(b).digest('hex');
function exactB64(s,max){if(typeof s!=='string'||!s.length||s.length>4*Math.ceil(max/3))fail('invalid_head');const b=Buffer.from(s,'base64');if(!b.length||b.length>max||b.toString('base64')!==s)fail('invalid_head');return b;}
function verifyHead(value,{trustedPublicKey,signingKeyId}){
 if(!value||!COMMIT.test(value.commit??'')||!SHA.test(value.manifestSha256??''))fail('invalid_head');
 const manifest=exactB64(value.manifestBase64,65536),signature=exactB64(value.signature,64);
 const pub=crypto.createPublicKey(trustedPublicKey);
 if(pub.asymmetricKeyType!=='ed25519'||signature.length!==64||hash(manifest)!==value.manifestSha256||!crypto.verify(null,manifest,pub,signature))fail('invalid_head');
 const m=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(manifest));
 const integer=(n,max=Number.MAX_SAFE_INTEGER)=>Number.isSafeInteger(n)&&n>0&&n<=max;
 if(m.schema!=='camarodiag-knowledge-encrypted-manifest-v1'||m.corpus_schema!=='camarodiag-knowledge-seed-v1'||m.signing_key_id!==signingKeyId||
    !integer(m.sequence)||!integer(m.corpus_revision)||m.sequence!==value.sequence||! /^[a-f0-9]{32}$/.test(m.content_key_id??'')||m.content_key_id!==value.contentKeyId||
    ! /^v\d+\.\d+\.\d+$/.test(m.release_tag??'')||m.release_tag!==value.releaseTag||!Number.isFinite(Date.parse(m.published_at))||
    m.compression!=='zstd'||m.cipher!=='aes-256-gcm'||exactB64(m.nonce,12).length!==12||!integer(m.plaintext_size_bytes,32*1024*1024)||
    !integer(m.compressed_size_bytes,MAX-16)||m.artifact?.name!=='knowledge.enc'||m.artifact.size_bytes!==m.compressed_size_bytes+16||
    m.artifact.size_bytes!==value.artifactSize||!SHA.test(m.artifact.sha256??'')||m.artifact.sha256!==value.artifactSha256||
    value.artifactUrl!==ROOT+value.commit+'/knowledge.enc')fail('invalid_head');
 return {sequence:m.sequence,manifestHash:value.manifestSha256,manifest,signature:Buffer.from(value.signature,'utf8'),artifactUrl:value.artifactUrl,artifactSize:m.artifact.size_bytes,artifactHash:m.artifact.sha256};
}
async function readPublicHead({trustedPublicKey,signingKeyId='seed-01',fetchImpl=fetch,signal}={}){
 async function read(url,max){
  const timeout=AbortSignal.timeout(15000),combined=signal?AbortSignal.any([signal,timeout]):timeout;
  const r=await fetchImpl(url,{method:'GET',redirect:'error',headers:{Accept:url.startsWith('https://api.github.com/')?'application/vnd.github+json':'application/octet-stream'},signal:combined});
  if(!r.ok||!r.body){await r.body?.cancel().catch(()=>{});fail('head_unavailable');}
  const length=r.headers.get('content-length');
  if(length!==null&&(!/^[0-9]+$/.test(length)||Number(length)>max)){await r.body.cancel();fail('invalid_head');}
  const reader=r.body.getReader(),chunks=[];let total=0;
  try{
   for(;;){combined.throwIfAborted();const {done,value}=await reader.read();if(done)break;
    total+=value.length;if(total>max)fail('invalid_head');chunks.push(Buffer.from(value));}
   if(!total||length!==null&&Number(length)!==total)fail('invalid_head');
   return Buffer.concat(chunks,total);
  }catch(e){await reader.cancel().catch(()=>{});throw e;}finally{reader.releaseLock();}
 }
 const parse=b=>JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(b));
 const ref=parse(await read('https://api.github.com/repos/Hellorheaven/CamaroDiag-Knowledge/git/ref/heads/main',65536));
 const commit=ref?.object?.sha;if(ref?.object?.type!=='commit'||!COMMIT.test(commit??''))fail('invalid_head');
 const root=ROOT+commit+'/';
 const [manifest,sig]=await Promise.all([read(root+'manifest.json',65536),read(root+'manifest.sig',256)]);
 const m=parse(manifest),head={commit,sequence:m.sequence,manifestSha256:hash(manifest),
  manifestBase64:manifest.toString('base64'),signature:sig.toString('utf8').trim(),contentKeyId:m.content_key_id,
  releaseTag:m.release_tag,artifactUrl:root+'knowledge.enc',artifactSha256:m.artifact?.sha256,artifactSize:m.artifact?.size_bytes};
 verifyHead(head,{trustedPublicKey,signingKeyId});return head;
}
async function download(head,fetchImpl,signal,guard){
 guard();
 const r=await fetchImpl(head.artifactUrl,{method:'GET',redirect:'error',headers:{Accept:'application/octet-stream'},signal});
 if(!r.ok||!r.body){await r.body?.cancel().catch(()=>{});fail('download_failed');}
 const length=r.headers.get('content-length');
 if(length!==null&&(!/^[0-9]+$/.test(length)||Number(length)!==head.artifactSize)){await r.body.cancel();fail('download_size_mismatch');}
 const bytes=Buffer.alloc(head.artifactSize),reader=r.body.getReader();let offset=0;
 try{for(;;){guard();const {done,value}=await reader.read();if(done)break;if(offset+value.length>bytes.length)fail('download_size_mismatch');bytes.set(value,offset);offset+=value.length;}
  guard();if(offset!==bytes.length||hash(bytes)!==head.artifactHash)fail('download_integrity_mismatch');return bytes;
 }catch(e){bytes.fill(0);await reader.cancel().catch(()=>{});throw e;}finally{reader.releaseLock();}
}
function createDesktopSync({cache,readHead,assertAuthorized,trustedPublicKey,signingKeyId,fetchImpl=fetch}){
 if(!cache||typeof cache.watermark!=='function'||typeof cache.status!=='function'||typeof cache.install!=='function'||typeof readHead!=='function'||typeof assertAuthorized!=='function')fail('invalid_host');
 let busy=false;
 return Object.freeze({async sync({signal,restoreEvicted=false}={}){
  if(busy)fail('sync_busy');busy=true;
  const guard=()=>{signal?.throwIfAborted();assertAuthorized();};
  try{
   guard();const head=verifyHead(await readHead(),{trustedPublicKey,signingKeyId});guard();
   const local=await cache.watermark();guard();
   if(local&&(local.sequence>head.sequence||local.sequence===head.sequence&&local.manifestHash!==head.manifestHash))fail('rollback_detected');
   if(local?.sequence===head.sequence&&local.hasArtifact){const state=await cache.status();guard();if(!state||state.sequence!==head.sequence||state.manifestHash!==head.manifestHash||!state.hasArtifact)fail('cache_changed');return {action:'unchanged',state};}
   // Explicit eviction is a persistent pause, even if a newer head appears.
   if(local&&!local.hasArtifact&&!restoreEvicted)return {action:'evicted',state:local};
   const timeout=AbortSignal.timeout(60000),combined=signal?AbortSignal.any([signal,timeout]):timeout;
   const bytes=await download(head,fetchImpl,combined,guard);
   try{
    guard();
    const current=verifyHead(await readHead(),{trustedPublicKey,signingKeyId});guard();
    if(current.sequence!==head.sequence||current.manifestHash!==head.manifestHash)fail('head_changed');
    const state=await cache.install({'manifest.json':head.manifest,'manifest.sig':head.signature,'knowledge.enc':bytes},guard,local);
    guard();const installed=await cache.status();guard();
    if(!installed||installed.sequence!==head.sequence||installed.manifestHash!==head.manifestHash||installed.hasArtifact!==true)fail('cache_changed');
    // Installation may have committed just before cancellation or sign-out.
    // Do not expose its result to a replaced host session. The next sync
    // will reconcile the durable watermark without replaying the download.
    guard();if(!state||state.sequence!==head.sequence||state.manifestHash!==head.manifestHash||state.hasArtifact!==true)fail('cache_changed');
    return {action:'installed',state};
   }finally{bytes.fill(0);}
  }finally{busy=false;}
 }});
}
module.exports={createDesktopSync,verifyHead,readPublicHead};
