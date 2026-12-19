'use strict';
const test=require('node:test'),a=require('node:assert/strict'),c=require('node:crypto'),fs=require('node:fs'),os=require('node:os'),path=require('node:path');
const {execFileSync:run}=require('node:child_process');
const {open,seal,recipient,pack,merge,send,batchTag}=require('./corpus-intake.cjs');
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
  const mergeBatch=tag=>run(process.execPath,[path.join(__dirname,'corpus-intake.cjs'),'merge'],{cwd:tmp,stdio:'pipe',env:{...process.env,BATCH:tag,KNOWLEDGE_QUEUE_KEY:key.toString('base64')}});
  a.throws(()=>mergeBatch(batchTag(seal(raw,c.createPublicKey(recipient(key))))));
  a.deepEqual(fs.readdirSync(p('private.git')),[]);
  a.ok(!fs.existsSync(p('ready')));
  mergeBatch(batchTag(blob));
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

test('only ciphertext is staged and dispatch binds the exact uploaded bytes', t=>{
 const dir=fs.mkdtempSync(path.join(os.tmpdir(),'cdi-send-'));
 t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
 const name='private-firmware-name.bin', data=c.randomBytes(2048);
 fs.writeFileSync(path.join(dir,name),data);
 const key=c.randomBytes(32);
 const pub=c.createPublicKey(recipient(key)).export({type:'spki',format:'der'}).toString('base64');
 let tag,staged,calls=0;
 send(dir,pub,args=>{
   a.ok(!args.join(' ').includes(dir));
   a.ok(!args.join(' ').includes(name));
   if(++calls===1){
     a.deepEqual(args.slice(0,2),['release','create']);
     a.ok(args.includes('--draft'));
     staged=args.at(-1);
     a.equal(path.basename(staged),'batch.enc');
     const bytes=fs.readFileSync(staged);
     a.ok(!bytes.includes(name)&&!bytes.includes(data));
     a.deepEqual(open(bytes,key),pack(dir));
     tag='intake-'+c.createHash('sha256').update(bytes).digest('hex');
     a.equal(args[2],tag);
   }else{
     a.deepEqual(args,['workflow','run','knowledge-corpus-encryption.yml','--repo','Hellorheaven/CamaroDiag','--ref','main','-f','batch='+tag]);
   }
 });
 a.equal(calls,2);
 a.ok(!fs.existsSync(staged));
 let attempts=0;
 a.throws(()=>send(dir,pub,args=>{
   attempts++;
   staged=args.at(-1);
   throw Error('upload interrupted');
 }),/upload interrupted/);
 a.equal(attempts,1);
 a.ok(!fs.existsSync(staged));
 a.deepEqual(fs.readFileSync(path.join(dir,name)),data);
});

test('queue envelopes reject altered tags, identity and type',()=>{
 const {envelopeCodec}=require('./queue-envelope-codec.cjs');
 const key=c.randomBytes(32);
 try {
   const codec=envelopeCodec(key);
   const id='12345678-1234-4234-8234-123456789abc';
   const other='12345678-1234-4234-8234-123456789abd';
   const payload={path:'pending/example.bin',data:'synthetic'};
   const blob=codec.seal(id,'job',payload);
   a.deepEqual(codec.open(id,'job',blob),payload);
   a.throws(()=>codec.open(other,'job',blob),/invalid_queue_envelope/);
   a.throws(()=>codec.open(id,'receipt',blob),/invalid_queue_envelope/);
   for(const offset of [1,13,blob.length-1]){
     const changed=Buffer.from(blob);changed[offset]^=1;
     a.throws(()=>codec.open(id,'job',changed),/invalid_queue_envelope/);
   }
 } finally {key.fill(0);}
});
