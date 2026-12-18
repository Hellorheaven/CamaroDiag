'use strict';
const test=require('node:test'),a=require('node:assert/strict'),c=require('node:crypto'),fs=require('node:fs'),os=require('node:os'),path=require('node:path');
const {execFileSync:run}=require('node:child_process');
const {open,seal,recipient,pack,merge}=require('./corpus-intake.cjs');
const {build}=require('./migrate-corpus-snapshot.cjs');
const {restore}=require('./restore-corpus-snapshot.cjs');
test('authenticated encrypted intake, restoration, replay and collisions',()=>{
 const tmp=fs.mkdtempSync(path.join(os.tmpdir(),'cdi-test-'));
 try{
  const p=n=>path.join(tmp,n);
  for(const n of ['src','current','private.git','proof.git','next','in','recovered'])fs.mkdirSync(p(n),{mode:0o700});
  const git=(...args)=>run('git',['-C',p('src'),...args]);
  git('init','-q');
  fs.writeFileSync(p('src/old.bin'),c.randomBytes(600000));
  git('add','.');git('-c','user.name=CI','-c','user.email=test@example.invalid','commit','-qm','test');
  const key=c.randomBytes(32);
  build(p('src'),p('current'),key);
  fs.writeFileSync(p('in/é.bin'),c.randomBytes(800000));
  fs.writeFileSync(p('in/empty'),'');
  const original=fs.readFileSync(p('in/é.bin'));
  const raw=pack(p('in')),blob=seal(raw,c.createPublicKey(recipient(key)));
  a.deepEqual(open(blob,key),raw);
  a.throws(()=>open(blob,c.randomBytes(32)));
  const corrupt=Buffer.from(blob);corrupt[70]^=1;a.throws(()=>open(corrupt,key));
  fs.writeFileSync(p('batch.enc'),blob);
  run(process.execPath,[path.join(__dirname,'corpus-intake.cjs'),'merge'],{cwd:tmp,env:{...process.env,KNOWLEDGE_QUEUE_KEY:key.toString('base64')}});
  a.equal(fs.readFileSync(p('ready'),'utf8'),'verified');
  a.equal(merge(p('private.git'),raw),0);
  fs.writeFileSync(p('in/é.bin'),'different');
  a.throws(()=>merge(p('private.git'),pack(p('in'))),/conflicting_path/);
  const result=restore(p('next'),p('recovered'),key);
  a.equal(result.count,3);
  for(const [name,source] of [['old.bin','src/old.bin'],['pending/é.bin','in/é.bin']]){
   const data=run('git',['-C',p('recovered'),'cat-file','blob',result.tree+':'+name]);
   if(name==='old.bin')a.deepEqual(data,fs.readFileSync(p(source)));
   else a.deepEqual(data,original);
  }
 }finally{fs.rmSync(tmp,{recursive:true,force:true});}
});
