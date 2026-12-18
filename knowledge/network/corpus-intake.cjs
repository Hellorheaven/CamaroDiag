'use strict';
// The maintenance secret never leaves the runner. Only its domain-specific
// public recipient key is needed by the sender.
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const {execFileSync} = require('node:child_process');
const {keyBytes} = require('./queue-envelope-codec.cjs');
const {restore} = require('./restore-corpus-snapshot.cjs');
const {build, verify} = require('./migrate-corpus-snapshot.cjs');
const repo = 'Hellorheaven/CamaroDiag';
const max = 128 * 1024 * 1024;
const prefix = Buffer.from('CDI1');
const derive = (secret, label) => Buffer.from(crypto.hkdfSync('sha256', secret, Buffer.alloc(32), 'CamaroDiag/Knowledge/intake/v1/'+label,32));
function recipient(master) {
  const seed = derive(master,'receiver');
  try {
    return crypto.createPrivateKey({format:'der',type:'pkcs8',key:Buffer.concat([Buffer.from('302e020100300506032b656e04220420','hex'),seed])});
  } finally {seed.fill(0);}
}
const encode = key => key.export({type:'spki',format:'der'});
function decode(b) {
  const key=crypto.createPublicKey({type:'spki',format:'der',key:b});
  if(key.asymmetricKeyType!=='x25519'||!encode(key).equals(b)) throw Error('recipient');
  return key;
}
function session(privateKey,publicKey) {
  const secret=crypto.diffieHellman({privateKey,publicKey});
  try {return derive(secret,'batch');} finally {secret.fill(0);}
}
function seal(data,publicKey) {
  const pair=crypto.generateKeyPairSync('x25519');
  const nonce=crypto.randomBytes(12);
  const header=Buffer.concat([prefix,encode(pair.publicKey),nonce]);
  const key=session(pair.privateKey,publicKey);
  try {
    const cipher=crypto.createCipheriv('aes-256-gcm',key,nonce);
    cipher.setAAD(header);
    return Buffer.concat([header,cipher.update(data),cipher.final(),cipher.getAuthTag()]);
  } finally {key.fill(0);}
}
function open(bytes,master) {
  if(bytes.length<77||bytes.length>max+76||!bytes.subarray(0,4).equals(prefix))throw Error('format');
  const key=session(recipient(master),decode(bytes.subarray(4,48)));
  try {
    const cipher=crypto.createDecipheriv('aes-256-gcm',key,bytes.subarray(48,60));
    cipher.setAAD(bytes.subarray(0,60));
    cipher.setAuthTag(bytes.subarray(-16));
    return Buffer.concat([cipher.update(bytes.subarray(60,-16)),cipher.final()]);
  } finally {key.fill(0);}
}
function valid(name) {
  if(typeof name!=='string'||!name.startsWith('pending/')||name.length>1024||
     /[\\:\x00-\x1f\x7f]/.test(name)||name.split('/').some(s=>!s||/[. ]$/.test(s)||/^\.git/i.test(s)))throw Error('path');
}
function pack(dir) {
  const chunks=[];let total=0;
  function walk(folder,base) {
    for(const entry of fs.readdirSync(folder,{withFileTypes:true})) {
      const file=path.join(folder,entry.name),name=base+'/'+entry.name;
      valid(name);
      if(entry.isDirectory()){walk(file,name);continue;}
      if(!entry.isFile()||fs.statSync(file).size+total>max)throw Error('input');
      const b=fs.readFileSync(file),n=Buffer.from(name),header=Buffer.alloc(8);
      header.writeUInt32BE(n.length);header.writeUInt32BE(b.length,4);
      total+=8+n.length+b.length;
      if(total>max||chunks.length>=3000)throw Error('limit');
      chunks.push(header,n,b);
    }
  }
  if(!fs.lstatSync(dir).isDirectory())throw Error('input');
  walk(dir,'pending');
  if(!total)throw Error('empty');
  return Buffer.concat(chunks);
}
function merge(dir,batch) {
  const git=(args,input)=>execFileSync('git',args,{cwd:dir,input,stdio:['pipe','pipe','pipe'],maxBuffer:max}).toString('utf8');
  const rows=git(['ls-files','-s','-z']).split('\0').filter(Boolean);
  const old=new Map(rows.map(row=>[row.slice(row.indexOf('\t')+1),row.split(' ')[1]]));
  const names=new Set([...old.keys()].map(n=>n.normalize('NFC').toLowerCase()));
  const additions=[];
  let offset=0,count=0;
  while(offset<batch.length) {
    const len=batch.readUInt32BE(offset),size=batch.readUInt32BE(offset+4);
    offset+=8;
    if(++count>1000||len>4096||offset+len+size>batch.length)throw Error('bounds');
    const name=new TextDecoder('utf-8',{fatal:true}).decode(batch.subarray(offset,offset+len));
    valid(name);offset+=len;
    const data=batch.subarray(offset,offset+size);offset+=size;
    const oid=git(['hash-object','-w','--stdin'],data).trim();
    if(old.get(name)===oid)continue;
    const normalized=name.normalize('NFC').toLowerCase();
    if(names.has(normalized))throw Error('conflicting_path');
    names.add(normalized);
    additions.push('100644 '+oid+'\t'+name+'\0');
  }
  if(!count)throw Error('empty');
  if(!additions.length)return 0;
  git(['update-index','-z','--index-info'],Buffer.from(additions.join('')));
  const tree=git(['write-tree']).trim();
  const after=git(['ls-tree','-rz',tree]).split('\0').filter(Boolean);
  const expected=new Set(rows.map(r=>r.replace(/^([0-9]+) ([a-f0-9]+) 0\t/,'$1 blob $2\t')));
  for(const row of after)expected.delete(row);
  if(expected.size||after.length!==rows.length+additions.length)throw Error('lost_entry');
  const commit=git(['-c','user.name=CamaroDiag','-c','user.email=ci@example.invalid','commit-tree',tree,'-m','Private intake']).trim();
  git(['update-ref','HEAD',commit]);
  return additions.length;
}
const batchTag = bytes => 'intake-'+crypto.createHash('sha256').update(bytes).digest('hex');
function send(dir,pub,gh=args=>execFileSync('gh',args,{stdio:['ignore','inherit','inherit']})) {
  const b=Buffer.from(pub,'base64');
  if(b.length!==44||b.toString('base64')!==pub)throw Error('recipient');
  const receiver=decode(b);
  const raw=pack(dir);
  let encrypted;
  try {encrypted=seal(raw,receiver);} finally {raw.fill(0);}
  const tag=batchTag(encrypted);
  const temp=fs.mkdtempSync(path.join(os.tmpdir(),'cdi-'));
  try {
    const file=path.join(temp,'batch.enc');
    fs.writeFileSync(file,encrypted,{flag:'wx',mode:0o600});
    gh(['release','create',tag,'--repo',repo+'-Knowledge','--draft','--title',tag,'--notes','Encrypted intake',file]);
    console.log('Encrypted draft: '+tag);
    gh(['workflow','run','knowledge-corpus-encryption.yml','--repo',repo,'--ref','main','-f','batch='+tag]);
  } finally {fs.rmSync(temp,{recursive:true,force:true});}
}
function main() {
  const [mode,arg]=process.argv.slice(2);
  if(mode==='send')return send(arg,process.env.KNOWLEDGE_INTAKE_PUBLIC);
  const master=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);
  delete process.env.KNOWLEDGE_QUEUE_KEY;
  try {
    if(mode==='public')return console.log(encode(crypto.createPublicKey(recipient(master))).toString('base64'));
    if(mode!=='merge')throw Error('usage');
    const bytes=fs.readFileSync('batch.enc');
    if(batchTag(bytes)!==process.env.BATCH)throw Error('batch_mismatch');
    const batch=open(bytes,master);
    let before;
    let added;
    try {
      before=restore('current','private.git',master);
      added=merge('private.git',batch);
    } finally {batch.fill(0);}
    if(!added){console.log('No new paths');return;}
    const result=build('private.git','next',master);
    if(result.count!==before.count+added)throw Error('count');
    verify('private.git','next',master);
    const proof=restore('next','proof.git',master);
    const tree=execFileSync('git',['-C','private.git','rev-parse','HEAD^{tree}'],{encoding:'utf8'}).trim();
    if(proof.tree!==tree)throw Error('restore');
    fs.writeFileSync('ready','verified',{flag:'wx'});
    console.log(JSON.stringify({before:before.count,added,after:result.count}));
  } finally {master.fill(0);}
}
if(require.main===module)try{main();}catch(e){
  console.error(e.message==='conflicting_path'?'Existing path has different content. Rename the incoming file.':'Intake failed. Check credentials, archive, recipient key and input.');
  process.exitCode=1;
}
module.exports={open,seal,recipient,merge,pack,send,batchTag};
