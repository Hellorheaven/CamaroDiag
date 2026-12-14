"use strict";
const test=require('node:test'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const fs=require('node:fs'),path=require('node:path'),os=require('node:os'),{execFileSync}=require('node:child_process');
const {seal,open,configured}=require('./build-content-key.cjs');
const {stage,collect}=require('./stage-desktop.cjs');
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
test('desktop package contains runnable CLI and UI assets, not plaintext build keys or publisher entrypoints',t=>{
 const dir=fs.mkdtempSync(path.join(os.tmpdir(),'camarodiag-stage-'));t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
 const key=crypto.randomBytes(32),encoded=key.toString('base64');
 try{
  const report=stage(dir,{KNOWLEDGE_CONTENT_KEY_ID:id,KNOWLEDGE_ENCRYPTION_KEY:encoded});
  assert.equal(report.contentConfigured,true);
  const names=fs.readdirSync(dir);
  for(const name of ['knowledge-cli.cjs','desktop-chat.html','desktop-community.html','desktop-chat.css','camarodiag-knowledge.cmd','generated-content-key.cjs'])assert(names.includes(name),name);
  assert(collect().includes('desktop-sync.cjs'));assert(!names.includes('stage-desktop.cjs'));assert(!names.some(n=>n.endsWith('.test.cjs')||n.startsWith('enqueue-')));
  assert(!fs.readFileSync(path.join(dir,'generated-content-key.cjs'),'utf8').includes(encoded));
  assert.deepEqual(open(id,require(path.join(dir,'generated-content-key.cjs'))),key);
  const help=execFileSync(process.execPath,[path.join(dir,'knowledge-cli.cjs'),'--help'],{encoding:'utf8',env:{...process.env,KNOWLEDGE_ENCRYPTION_KEY:'',KNOWLEDGE_CONTENT_KEY_ID:''}});
  assert.match(help,/cache-sync/);assert(!help.includes(encoded));
  assert.throws(()=>stage(dir,{}),/nonempty_stage_directory/);
 }finally{key.fill(0);}
});
test('development package without secret stages tools without inventing a key',t=>{
 const dir=fs.mkdtempSync(path.join(os.tmpdir(),'camarodiag-stage-'));t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
 assert.equal(stage(dir,{}).contentConfigured,false);
 assert.equal(require(path.join(dir,'generated-content-key.cjs')),null);
});
