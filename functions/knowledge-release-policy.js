"use strict";
// No diagnostic data, credentials, or account details are stored or logged here.
const { createHash, createPublicKey, verify } = require('node:crypto');
const { isAccountOwner, isSessionRevoked, isValidAuthTime } = require('./account-policy');
const { resolveKnowledgeKey } = require('./knowledge-key-policy');
const REPO='Hellorheaven/CamaroDiag-Knowledge';
const PUBLIC_KEY='-----BEGIN PUBLIC KEY-----\nMCowBQYDK2VwAyEA0aSwn2Hi2ukB2kWvivAzP/aBSLsROzbcwtYZEzuTOwY=\n-----END PUBLIC KEY-----\n';
const KEY_ID='586ba1f72e1a1f1e89196181bbc3eda3';
const SHA=/^[a-f0-9]{40}$/; const HASH=/^[a-f0-9]{64}$/;
const MAX=16*1024*1024;
const fail=code=>{throw Object.assign(Error('Knowledge release unavailable'),{code});};
function integer(x,max=Number.MAX_SAFE_INTEGER){return Number.isSafeInteger(x)&&x>0&&x<=max;}
function b64(s,n){return typeof s==='string'&&Buffer.from(s,'base64').length===n&&Buffer.from(s,'base64').toString('base64')===s;}
function decodeManifest(bytes,signature,publicKey=PUBLIC_KEY){
  if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>65536||!b64(signature,64))fail('unavailable');
  if(!verify(null,bytes,createPublicKey(publicKey),Buffer.from(signature,'base64')))fail('unavailable');
  let m;try{m=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));}catch{fail('unavailable');}
  if(!m||m.schema!=='camarodiag-knowledge-encrypted-manifest-v1'||m.corpus_schema!=='camarodiag-knowledge-seed-v1'||
    m.signing_key_id!=='seed-01'||!integer(m.sequence)||!integer(m.corpus_revision)||
    !/^v\d+\.\d+\.\d+$/.test(m.release_tag)||!Number.isFinite(Date.parse(m.published_at))||
    !/^[a-f0-9]{32}$/.test(m.content_key_id)||m.compression!=='zstd'||m.cipher!=='aes-256-gcm'||!b64(m.nonce,12)||
    !integer(m.plaintext_size_bytes,32*1024*1024)||!integer(m.compressed_size_bytes,MAX-16)||
    m.artifact?.name!=='knowledge.enc'||m.artifact.size_bytes!==m.compressed_size_bytes+16||!HASH.test(m.artifact.sha256))fail('unavailable');
  return m;
}
async function boundedFetch(url,max,fetchImpl){
  const r=await fetchImpl(url,{headers:{Accept:'application/vnd.github+json','User-Agent':'CamaroDiag-Knowledge'},redirect:'error',signal:AbortSignal.timeout(10000)});
  if(!r.ok||!r.body)fail('unavailable');
  const declared=r.headers.get('content-length');if(declared!==null&&Number(declared)>max)fail('unavailable');
  const reader=r.body.getReader(),chunks=[];let total=0;
  try{while(true){const {done,value}=await reader.read();if(done)break;total+=value.length;if(total>max){await reader.cancel();fail('unavailable');}chunks.push(Buffer.from(value));}}finally{reader.releaseLock();}
  return Buffer.concat(chunks,total);
}
// All three downloads are pinned to one immutable commit, never mutable main.
// Cache only verified PUBLIC release metadata, never keys or account state.
function createHeadReader({fetchImpl=fetch,publicKey=PUBLIC_KEY,now=Date.now,ttlMs=15000}={}){
  let cached=null,inflight=null;
  async function load(){
    const ref=JSON.parse((await boundedFetch(`https://api.github.com/repos/${REPO}/git/ref/heads/main`,65536,fetchImpl)).toString('utf8'));
    const commit=ref?.object?.sha;if(!SHA.test(commit)||ref.object.type!=='commit')fail('unavailable');
    const root=`https://raw.githubusercontent.com/${REPO}/${commit}/`;
    const [bytes,sig]=await Promise.all([boundedFetch(root+'manifest.json',65536,fetchImpl),boundedFetch(root+'manifest.sig',256,fetchImpl)]);
    const signature=sig.toString('utf8').trim(),m=decodeManifest(bytes,signature,publicKey);
    const manifestSha256=createHash('sha256').update(bytes).digest('hex');
    if(cached&&(m.sequence<cached.value.sequence||(m.sequence===cached.value.sequence&&manifestSha256!==cached.value.manifestSha256)))fail('unavailable');
    const value={commit,sequence:m.sequence,manifestSha256,contentKeyId:m.content_key_id,releaseTag:m.release_tag,
      manifestBase64:bytes.toString('base64'),signature,artifactUrl:root+'knowledge.enc',artifactSha256:m.artifact.sha256,artifactSize:m.artifact.size_bytes};
    cached={value,expires:now()+ttlMs};return value;
  }
  return async()=>{if(cached&&now()<cached.expires)return {...cached.value};if(!inflight)inflight=load().finally(()=>{inflight=null;});return {...await inflight};};
}
async function authorizeOwner(request,getUser,nowSeconds){
  if(!request?.app||!request.auth?.uid||!isValidAuthTime(request.auth.token?.auth_time)||request.auth.token.auth_time>nowSeconds)fail('unauthenticated');
  const user=await getUser(request.auth.uid);
  if(!user||user.uid!==request.auth.uid||!user.emailVerified||!user.email||user.disabled||!isAccountOwner(user)||isSessionRevoked(user.tokensValidAfterTime,request.auth.token.auth_time))fail('permission-denied');
  return user;
}
async function getHead(request,{getUser,readHead,nowSeconds}){
  await authorizeOwner(request,getUser,nowSeconds);
  if(!request.data||typeof request.data!=='object'||Array.isArray(request.data)||Object.keys(request.data).length!==0)fail('invalid-argument');
  return readHead();
}
// Reuse existing owner-only App Check policy. A signed HEAD is the release
// allowlist, and only the explicitly configured current content-key ID is served.
// No arbitrary URL, key ID lookup, automatic entitlement or secrets in cache.
async function getReleaseKey(request,{getUser,readHead,readKey,nowSeconds,contentKeyId=KEY_ID}){
  return resolveKnowledgeKey(request,{getUser,nowSeconds:()=>nowSeconds,readKeyConfig:async()=>{
    const head=await readHead();
    if(head.contentKeyId!==contentKeyId||head.sequence!==request.data.sequence||head.contentKeyId!==request.data.contentKeyId)return {releases:[]};
    return {releases:[{active:true,sequence:head.sequence,contentKeyId,key:await readKey()}]};
  }});
}
module.exports={PUBLIC_KEY,KEY_ID,decodeManifest,createHeadReader,getHead,getReleaseKey};
