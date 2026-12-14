"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),c=require('node:crypto');
const {createDesktopSync,readPublicHead}=require('./desktop-sync.cjs');
const hash=b=>c.createHash('sha256').update(b).digest('hex');
function setup(){
 const kp=c.generateKeyPairSync('ed25519'),trustedPublicKey=kp.publicKey.export({format:'pem',type:'spki'}),signingKeyId='fixture';
 const commit='a'.repeat(40),keyId='b'.repeat(32),bytes=Buffer.alloc(24,7);
 function head(sequence=2){
  const m={schema:'camarodiag-knowledge-encrypted-manifest-v1',corpus_schema:'camarodiag-knowledge-seed-v1',signing_key_id:signingKeyId,sequence,corpus_revision:sequence,content_key_id:keyId,release_tag:'v0.'+sequence+'.0',published_at:'2026-01-01T00:00:00Z',compression:'zstd',cipher:'aes-256-gcm',nonce:Buffer.alloc(12).toString('base64'),plaintext_size_bytes:32,compressed_size_bytes:8,artifact:{name:'knowledge.enc',size_bytes:bytes.length,sha256:hash(bytes)}};
  const manifest=Buffer.from(JSON.stringify(m));
  return {commit,sequence,manifestSha256:hash(manifest),manifestBase64:manifest.toString('base64'),signature:c.sign(null,manifest,kp.privateKey).toString('base64'),contentKeyId:keyId,releaseTag:m.release_tag,artifactUrl:'https://raw.githubusercontent.com/Hellorheaven/CamaroDiag-Knowledge/'+commit+'/knowledge.enc',artifactSha256:hash(bytes),artifactSize:bytes.length};
 }
 let current=head(),state=null,requests=0,installs=0,allowed=true,body=bytes;
 let statusDenied=false,afterInstall=()=>{},duringFetch=()=>{};
 const cache={watermark:async()=>state,status:async()=>{if(statusDenied)throw Error('rollback_detected');return state;},install:async(files,guard,expected)=>{guard();if(expected!==state&&JSON.stringify(expected)!==JSON.stringify(state))throw Error('cache_changed');assert.deepEqual(files['knowledge.enc'],bytes);installs++;state={sequence:current.sequence,manifestHash:current.manifestSha256,hasArtifact:true};afterInstall();return state;}};
 const sync=createDesktopSync({cache,readHead:async()=>current,assertAuthorized:()=>{if(!allowed)throw Error('not_authorized');},trustedPublicKey,signingKeyId,fetchImpl:async(url,options)=>{
  requests++;assert.equal(url,current.artifactUrl);assert.equal(options.redirect,'error');assert.deepEqual(options.headers,{Accept:'application/octet-stream'});duringFetch();return new Response(body);
 }});
 return {sync,head,trustedPublicKey,signingKeyId,denyStatus:()=>{statusDenied=true;},setHead:x=>{current=x;},setState:x=>{state=x;},setAllowed:x=>{allowed=x;},setBody:x=>{body=x;},afterInstall:x=>{afterInstall=x;},duringFetch:x=>{duringFetch=x;},counts:()=>({requests,installs})};
}
test('uses pinned transport, does not download unchanged release, honors eviction pause',async()=>{
 const x=setup(),installed=await x.sync.sync();assert.equal(installed.action,'installed');
 assert.deepEqual(x.counts(),{requests:1,installs:1});
 assert.equal((await x.sync.sync()).action,'unchanged');
 x.setState({...installed.state,hasArtifact:false});x.setHead(x.head(3));
 assert.equal((await x.sync.sync()).action,'evicted');
 assert.equal((await x.sync.sync({restoreEvicted:true})).state.sequence,3);
 assert.deepEqual(x.counts(),{requests:2,installs:2});
});
test('refuses forged URL, stale/conflicting head, cancelled or unauthorized session before download',async()=>{
 const x=setup();x.setHead({...x.head(),artifactUrl:'https://example.invalid/knowledge.enc'});
 await assert.rejects(x.sync.sync(),/invalid_head/);
 x.setHead(x.head());x.setState({sequence:3,manifestHash:'0'.repeat(64),hasArtifact:true});
 await assert.rejects(x.sync.sync(),/rollback_detected/);
 x.setState({sequence:2,manifestHash:'0'.repeat(64),hasArtifact:true});
 await assert.rejects(x.sync.sync(),/rollback_detected/);
 x.setState(null);x.setAllowed(false);await assert.rejects(x.sync.sync(),/not_authorized/);
 x.setAllowed(true);const ctl=new AbortController();ctl.abort();await assert.rejects(x.sync.sync({signal:ctl.signal}));
 assert.deepEqual(x.counts(),{requests:0,installs:0});
});
test('download corruption cannot reach cache installation',async()=>{
 const x=setup();x.setBody(Buffer.alloc(24,8));await assert.rejects(x.sync.sync(),/download_integrity_mismatch/);
 assert.deepEqual(x.counts(),{requests:1,installs:0});
});

test('unchanged release still passes protected external floor',async()=>{const x=setup();await x.sync.sync();x.denyStatus();await assert.rejects(x.sync.sync(),/rollback_detected/);assert.deepEqual(x.counts(),{requests:1,installs:1});});

test('authorization loss during a committed install suppresses its result and resumes without downloading again',async()=>{
 const x=setup();x.afterInstall(()=>x.setAllowed(false));
 await assert.rejects(x.sync.sync(),/not_authorized/);
 assert.deepEqual(x.counts(),{requests:1,installs:1});
 x.setAllowed(true);assert.equal((await x.sync.sync()).action,'unchanged');
 assert.deepEqual(x.counts(),{requests:1,installs:1});
});
test('a mismatched installation receipt never reports a successful sync',async()=>{
 const x=setup();x.afterInstall(()=>x.setState({sequence:2,manifestHash:'0'.repeat(64),hasArtifact:true}));
 await assert.rejects(x.sync.sync(),/cache_changed/);
});
test('cancellation after durable installation suppresses the replaced session result',async()=>{
 const x=setup(),abort=new AbortController();x.afterInstall(()=>abort.abort());
 await assert.rejects(x.sync.sync({signal:abort.signal}),{name:'AbortError'});
 assert.equal((await x.sync.sync()).action,'unchanged');
 assert.deepEqual(x.counts(),{requests:1,installs:1});
});

test('signed head rotation during download is not installed',async()=>{
 const x=setup();x.duringFetch(()=>x.setHead(x.head(3)));
 await assert.rejects(x.sync.sync(),/head_changed/);
 assert.deepEqual(x.counts(),{requests:1,installs:0});
});
test('new explicit eviction during a refresh is not resurrected',async()=>{
 const x=setup(),first=await x.sync.sync();x.setHead(x.head(3));
 const evicted={...first.state,hasArtifact:false};
 x.duringFetch(()=>x.setState(evicted));
 await assert.rejects(x.sync.sync(),/cache_changed/);
 assert.equal((await x.sync.sync()).action,'evicted');
 assert.deepEqual(x.counts(),{requests:2,installs:1});
});

test('direct public metadata discovery pins one Git commit and does not send an account credential',async()=>{
 const x=setup(),head=x.head(),calls=[];
 const fetchImpl=async(url,request)=>{
  calls.push({url,request});
  const root='https://raw.githubusercontent.com/Hellorheaven/CamaroDiag-Knowledge/'+head.commit+'/';
  if(url==='https://api.github.com/repos/Hellorheaven/CamaroDiag-Knowledge/git/ref/heads/main')return new Response(JSON.stringify({object:{type:'commit',sha:head.commit}}));
  if(url===root+'manifest.json')return new Response(Buffer.from(head.manifestBase64,'base64'));
  if(url===root+'manifest.sig')return new Response(head.signature+'\n');
  throw Error('unexpected_request');
 };
 assert.deepEqual(await readPublicHead({trustedPublicKey:x.trustedPublicKey,signingKeyId:x.signingKeyId,fetchImpl}),head);
 assert.equal(calls.length,3);assert.equal(calls[0].request.headers.Accept,'application/vnd.github+json');
 assert(calls.every(c=>c.request.redirect==='error'&&!c.request.headers.Authorization));
 const bad=async(url,request)=>url.endsWith('manifest.sig')?new Response(Buffer.alloc(64).toString('base64')):fetchImpl(url,request);
 await assert.rejects(readPublicHead({trustedPublicKey:x.trustedPublicKey,signingKeyId:x.signingKeyId,fetchImpl:bad}),/invalid_head/);
 const invalidRef=async()=>new Response(JSON.stringify({object:{type:'commit',sha:'main'}}));
 await assert.rejects(readPublicHead({trustedPublicKey:x.trustedPublicKey,signingKeyId:x.signingKeyId,fetchImpl:invalidRef}),/invalid_head/);
});
