"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto'),fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
const {createCodec}=require('./encrypted-codec.cjs');
const {createDesktopCache}=require('./desktop-package-cache.cjs');
function fixture(revision){return {schema:'camarodiag-knowledge-seed-v1',revision,sources:[{id:'fixture.source',url:'https://example.invalid/ref',verification:'document_reviewed',locator:'Synthetic fixture'}],entries:[{id:'fixture.entry',make:'Fixture A',model:'Model X',year:2013,engine:'gasoline only',topic:'dtc:P0299',text:'Synthetic boost check',source_ids:['fixture.source'],execution_authorized:false}]};}
async function setup(t){
 const dir=await fs.mkdtemp(path.join(os.tmpdir(),'camarodiag-cache-test-'));t.after(()=>fs.rm(dir,{recursive:true,force:true}));
 const kp=crypto.generateKeyPairSync('ed25519'),key=crypto.randomBytes(32),keyId='a'.repeat(32);
 const options={trustedPublicKey:kp.publicKey.export({format:'pem',type:'spki'}),signingKeyId:'fixture',resolveKey:async()=>key};
 const writer=createCodec({...options,signingPrivateKey:kp.privateKey.export({format:'pem',type:'pkcs8'}),newKey:async()=>({id:keyId,key}),allowExistingContentKey:true});
 const prev={schema:'camarodiag-knowledge-encrypted-manifest-v1',sequence:1,release_tag:'v0.1.0',published_at:new Date().toISOString(),signing_key_id:'fixture',content_key_id:'b'.repeat(32),corpus_schema:'camarodiag-knowledge-seed-v1',corpus_revision:1,compression:'zstd',cipher:'aes-256-gcm',nonce:Buffer.alloc(12).toString('base64'),plaintext_size_bytes:1,compressed_size_bytes:1};
 const v2=await writer.seal(fixture(2),prev),otherV2=await writer.seal(fixture(2),prev),v3=await writer.seal(fixture(3),JSON.parse(v2['manifest.json']));
 return {dir,options,v2,otherV2,v3,cache:createDesktopCache(dir,options)};
}
test('cache persists only encrypted package and signed watermark; offline queries survive restart',async t=>{
 const {dir,options,v2,cache}=await setup(t);assert.equal(await cache.status(),null);
 const state=await cache.install(v2);assert.equal(state.sequence,2);assert.equal(state.hasArtifact,true);
 const text=await fs.readFile(path.join(dir,'knowledge-cache-v1.json'),'utf8');
 assert(!text.includes('Synthetic boost check'));assert(!text.includes('Fixture A'));
 const reopened=createDesktopCache(dir,options);assert.deepEqual(await reopened.status(),state);
 const {sequence,orchestrator}=await reopened.open();assert.equal(sequence,2);
 assert.equal(orchestrator.run('diagnose',{vehicle:{make:'Fixture A',model:'Model X',year:2013,engine:'gasoline only',propulsion:'combustion',fuel:'gasoline'},dtcs:['P0299'],symptoms:''}).data.hits.length,1);
});
test('refuses conflicting same-sequence manifests, tampering, and rollback after eviction',async t=>{
 const {cache,v2,otherV2,v3}=await setup(t);
 const first=await cache.install(v2);await assert.rejects(cache.install(otherV2),/rollback_detected/);
 const bad={...v3,'knowledge.enc':Buffer.from(v3['knowledge.enc'])};bad['knowledge.enc'][0]^=1;
 await assert.rejects(cache.install(bad));assert.deepEqual(await cache.status(),first);
 assert.equal((await cache.install(v3)).sequence,3);assert.equal((await cache.evict()).hasArtifact,false);
 await assert.rejects(cache.open(),/cache_empty/);await assert.rejects(cache.install(v2),/rollback_detected/);
 assert.equal((await cache.install(v3)).hasArtifact,true);
});
test('external floor and exclusive writer lock fail closed',async t=>{
 const {dir,cache,options,v2,v3}=await setup(t);
 await cache.install(v2);
 const advanced=createDesktopCache(dir,{...options,minimumSequence:3});
 await assert.rejects(advanced.open(),/rollback_detected/);assert.equal((await advanced.watermark()).sequence,2);assert.equal((await advanced.install(v3)).sequence,3);
 const conflict=createDesktopCache(dir,{...options,minimumSequence:3,expectedManifestHash:'0'.repeat(64)});
 await assert.rejects(conflict.status(),/rollback_detected/);
 const lock=path.join(dir,'knowledge-cache-v1.lock');await fs.writeFile(lock,'',{flag:'wx'});
 await assert.rejects(cache.evict(),/cache_busy/);await fs.unlink(lock);
 assert.equal((await cache.status()).hasArtifact,true);
});

test('compare-and-install preserves explicit eviction and rejects intervening cache updates',async t=>{
 const {cache,v2,v3}=await setup(t);
 const first=await cache.install(v2);
 const evicted=await cache.evict();
 await assert.rejects(cache.install(v3,()=>{},first),/cache_changed/);
 assert.deepEqual(await cache.status(),evicted);
 await assert.rejects(cache.install(v3,()=>{},null),/cache_changed/);
 assert.deepEqual(await cache.status(),evicted);
 const restored=await cache.install(v3,()=>{},evicted);
 assert.equal(restored.sequence,3);assert.equal(restored.hasArtifact,true);
 await assert.rejects(cache.install(v3,()=>{},evicted),/cache_changed/);
 assert.deepEqual(await cache.status(),restored);
});
