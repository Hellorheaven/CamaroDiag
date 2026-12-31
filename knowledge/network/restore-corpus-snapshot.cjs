"use strict";
// Trusted maintenance only. Never check out unverified or unreviewed content.
const c=require('node:crypto'),fs=require('node:fs'),path=require('node:path');
const {spawnSync}=require('node:child_process');
const {keyBytes,envelopeCodec}=require('./queue-envelope-codec.cjs');
const CHUNK=512*1024, MAX_FILE=128*1024*1024;
const sha=b=>c.createHash('sha256').update(b).digest('hex');
function git(dir,args,input){
 const env={...process.env};delete env.KNOWLEDGE_QUEUE_KEY;delete env.KNOWLEDGE_REPO_TOKEN;delete env.GH_TOKEN;
 for(const k of Object.keys(env))if(k.startsWith('GIT_'))delete env[k];
 const r=spawnSync('git',args,{cwd:dir,input,env,maxBuffer:MAX_FILE,stdio:['pipe','pipe','pipe']});
 if(r.status!==0||r.error)throw Error('restore_git_failed');
 return r.stdout.toString('utf8').trim();
}
function restore(source,destination,master){
 const stat=fs.lstatSync(destination);
 if(!stat.isDirectory()||stat.isSymbolicLink()||fs.readdirSync(destination).length||
    (process.platform!=='win32'&&(stat.mode&0o077)!==0))throw Error('private_empty_destination_required');
 const key=Buffer.from(c.hkdfSync('sha256',master,Buffer.alloc(32),Buffer.from('camarodiag-corpus-snapshot-v1'),32));
 const codec=envelopeCodec(key),seen=new Set(),names=new Set(),index=[];
 const entries=fs.readdirSync(source,{withFileTypes:true});
 if(entries.some(e=>!e.isFile()||!(e.name==='receipt.json'||/^[a-f0-9-]{36}\.enc$/.test(e.name))))throw Error('invalid_snapshot_directory');
 function read(ref){
  if(!ref||!/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(ref.id)||seen.has(ref.id)||
     !Number.isSafeInteger(ref.size)||ref.size<30||ref.size>1024*1024+29||!/^[a-f0-9]{64}$/.test(ref.sha256))throw Error('invalid_ref');
  seen.add(ref.id);
  const bytes=fs.readFileSync(path.join(source,ref.id+'.enc'));
  if(bytes.length!==ref.size||sha(bytes)!==ref.sha256)throw Error('ciphertext_integrity_failed');
  return codec.open(ref.id,'job',bytes);
 }
 try{
  const receipt=JSON.parse(fs.readFileSync(path.join(source,'receipt.json'),'utf8'));
  if(receipt.schema!=='corpus-receipt-v1')throw Error('invalid_receipt');
  const root=read(receipt.root);
  if(root.schema!=='corpus-snapshot-v1'||!/^[a-f0-9]{40}$/.test(root.snapshot)||!Number.isSafeInteger(root.count)||root.count<1||
     !Number.isSafeInteger(root.total)||root.total<0||!Array.isArray(root.pages))throw Error('invalid_root');
  git(destination,['init','--bare','--object-format=sha1','--quiet']);
  git(destination,['read-tree','--empty']);
  let count=0,total=0;
  for(const p of root.pages){
   const page=read(p);
   if(page.schema!=='corpus-page-v1'||!Array.isArray(page.files))throw Error('invalid_page');
   for(const f of page.files){
    const m=read(f);
    if(m.schema!=='corpus-file-v1'||!['100644','100755','120000'].includes(m.mode)||!/^[a-f0-9]{40}$/.test(m.oid)||
       !Number.isSafeInteger(m.size)||m.size<0||m.size>MAX_FILE||!/^[a-f0-9]{64}$/.test(m.sha256)||
       typeof m.name!=='string'||!m.name||m.name.includes('\0')||m.name.includes('\\')||m.name.split('/').some(v=>!v||v==='.'||v==='..'||v.toLowerCase()==='.git')||
       names.has(m.name)||!Array.isArray(m.parts)||m.parts.length!==Math.ceil(m.size/CHUNK))throw Error('invalid_file_manifest');
    names.add(m.name);
    const data=Buffer.alloc(m.size);
    try{
     let offset=0;
     for(const part of m.parts){
      const o=read(part);
      if(o.schema!=='corpus-chunk-v1'||typeof o.data!=='string')throw Error('invalid_chunk');
      const b=Buffer.from(o.data,'base64');
      try{
       if(b.toString('base64')!==o.data||!b.length||b.length!==Math.min(CHUNK,data.length-offset))throw Error('chunk_size_mismatch');
       b.copy(data,offset);offset+=b.length;
      }finally{b.fill(0);}
     }
     if(offset!==m.size||sha(data)!==m.sha256||git(destination,['hash-object','-w','--stdin'],data)!==m.oid)throw Error('restored_blob_mismatch');
     index.push(m.mode+' '+m.oid+'\t'+m.name+'\0');
     count++;total+=m.size;
    }finally{data.fill(0);}
   }
  }
  if(count!==root.count||total!==root.total||entries.length!==seen.size+1)throw Error('incomplete_snapshot');
  git(destination,['update-index','-z','--index-info'],Buffer.from(index.join('')));
  const tree=git(destination,['write-tree']);
  return {status:'encrypted_snapshot_restorable',snapshot:root.snapshot,tree,count,total};
 }finally{key.fill(0);}
}
if(require.main===module){
 let key;
 try{
  if(process.argv.length!==4)throw Error('usage');
  key=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);
  console.log(JSON.stringify(restore(process.argv[2],process.argv[3],key)));
 }catch(e){console.error('Corpus restoration failed: '+(e.message&&/^[a-z_]+$/.test(e.message)?e.message:'operation_failed'));process.exitCode=1;}
 finally{key?.fill(0);}
}
module.exports={restore};

