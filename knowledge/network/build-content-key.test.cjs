"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {seal,open,configured}=require('./build-content-key.cjs');
const {generate}=require('./generate-native-content-key.cjs');
const id='a'.repeat(32);
test('build envelope interoperates with AES-GCM layout and rejects a different release key id',()=>{
 const key=crypto.randomBytes(32);
 try{
  const a=seal(id,key),b=seal(id,key);
  assert.notDeepEqual(a,b);assert.equal(Buffer.from(a.envelope,'base64').length,60);
  assert.deepEqual(open(id,a),key);assert.throws(()=>open('b'.repeat(32),a));
  const bad=Buffer.from(a.envelope,'base64');bad[bad.length-1]^=1;
  assert.throws(()=>open(id,{...a,envelope:bad.toString('base64')}));
  assert.deepEqual(configured({},a).key,key);
  assert.deepEqual(configured({KNOWLEDGE_CONTENT_KEY_ID:id,KNOWLEDGE_ENCRYPTION_KEY:key.toString('base64')},null).key,key);
  assert.throws(()=>configured({KNOWLEDGE_CONTENT_KEY_ID:id},a));
  assert.equal(configured({},null),null);
 }finally{key.fill(0);}
});
test('Windows and Linux builds generate only native envelope source, not a plaintext key or Node runtime',t=>{
 const dir=fs.mkdtempSync(path.join(os.tmpdir(),'camarodiag-native-key-'));t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
 const key=crypto.randomBytes(32),encoded=key.toString('base64');
 try{
  const env={KNOWLEDGE_CONTENT_KEY_ID:id,KNOWLEDGE_ENCRYPTION_KEY:encoded};
  for(const [platform,name] of [['windows','KnowledgeBuildKey.g.cs'],['linux','knowledge_build_key.generated.hpp']]){
   const file=path.join(dir,name);
   assert.equal(generate(platform,file,env).configured,true);
   const code=fs.readFileSync(file,'utf8');
   assert(!code.includes(encoded));assert(code.includes(id));
   const parts=[...code.matchAll(/"([A-Za-z0-9+/=]+)"/g)].map(m=>m[1]);
   assert.deepEqual(open(id,{id:parts[0],wrap:parts[1],envelope:parts[2]}),key);
   assert.throws(()=>generate(platform,file,env),/EEXIST/);
  }
  assert.deepEqual(fs.readdirSync(dir).sort(),['KnowledgeBuildKey.g.cs','knowledge_build_key.generated.hpp'].sort());
 }finally{key.fill(0);}
});
test('unconfigured development build does not invent a key',t=>{
 const dir=fs.mkdtempSync(path.join(os.tmpdir(),'camarodiag-native-key-'));t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
 const file=path.join(dir,'KnowledgeBuildKey.g.cs');
 assert.equal(generate('windows',file,{}).configured,false);
 assert.match(fs.readFileSync(file,'utf8'),/Id = ""|Id=""/);
});
test('release packages contain no Node runtime tools',()=>{
 const root=path.resolve(__dirname,'../..');
 const release=fs.readFileSync(path.join(root,'.github/workflows/release-apk.yml'),'utf8');
 const deb=fs.readFileSync(path.join(root,'connectors/host/linux-native/packaging/build-deb.sh'),'utf8');
 assert.doesNotMatch(release,/stage-desktop\.cjs|CAMARODIAG_KNOWLEDGE_STAGE|generated-content-key\.cjs/);
 assert.doesNotMatch(deb,/nodejs|knowledge-cli\.cjs|camarodiag-knowledge/);
 assert.match(release,/generate-native-content-key\.cjs windows/);
 assert.match(release,/generate-native-content-key\.cjs linux/);
});
