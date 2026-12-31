"use strict";
// Whole-corpus migration stage 1: authenticated snapshot, not production publication.
// Existing queue envelope format; domain-separated key from the existing secret.
const c=require('node:crypto'),fs=require('node:fs'),path=require('node:path');
const {spawnSync}=require('node:child_process');
const {keyBytes,envelopeCodec}=require('./queue-envelope-codec.cjs');
const CHUNK=512*1024;
const sha=b=>c.createHash('sha256').update(b).digest('hex');
function run(cwd,args,maxBuffer=128*1024*1024){
 const r=spawnSync('git',args,{cwd,maxBuffer,stdio:['ignore','pipe','pipe']});
 if(r.status!==0||r.error)throw Error('git_read_failed');
 return r.stdout;
}
function build(repo,out,master){
 const snapshot=run(repo,['rev-parse','HEAD']).toString().trim();
 if(!/^[a-f0-9]{40}$/.test(snapshot))throw Error('invalid_snapshot');
 const key=Buffer.from(c.hkdfSync('sha256',master,Buffer.alloc(32),Buffer.from('camarodiag-corpus-snapshot-v1'),32));
 const codec=envelopeCodec(key);
 const tree=run(repo,['ls-tree','-rz','--full-tree',snapshot]).toString('utf8').split('\0').filter(Boolean);
 if(!tree.length)throw Error('empty_snapshot');
 const files=[]; let count=0,total=0;
 function put(value){
  const id=c.randomUUID(),name=id+'.enc',sealed=codec.seal(id,'job',value);
  try{
   fs.writeFileSync(path.join(out,name),sealed,{flag:'wx',mode:0o600});
   const read=fs.readFileSync(path.join(out,name));
   if(JSON.stringify(codec.open(id,'job',read))!==JSON.stringify(value))throw Error('local_roundtrip_failed');
   return {id,sha256:sha(read),size:read.length};
  }finally{sealed.fill(0);}
 }
 try{
  for(const entry of tree){
   const match=/^([0-7]{6}) blob ([a-f0-9]{40})\t([\s\S]+)$/.exec(entry);
   if(!match)throw Error('unsupported_tree_entry');
   const [,mode,oid,name]=match;
   const data=run(repo,['cat-file','blob',oid]);
   try{
    if(data.subarray(0,100).toString().startsWith('version https://git-lfs.github.com/spec/v1'))throw Error('lfs_content_not_migrated');
    const parts=[];
    for(let i=0;i<data.length;i+=CHUNK)parts.push(put({schema:'corpus-chunk-v1',data:data.subarray(i,i+CHUNK).toString('base64')}));
    files.push(put({schema:'corpus-file-v1',name,mode,oid,size:data.length,sha256:sha(data),parts}));
    count++;total+=data.length;
   }finally{data.fill(0);}
  }
  // Manifest pages keep the existing envelope's 1 MiB maximum.
  const pages=[];
  for(let i=0;i<files.length;i+=1000)pages.push(put({schema:'corpus-page-v1',files:files.slice(i,i+1000)}));
  const root=put({schema:'corpus-snapshot-v1',snapshot,count,total,pages});
  fs.writeFileSync(path.join(out,'receipt.json'),JSON.stringify({schema:'corpus-receipt-v1',root})+'\n',{flag:'wx',mode:0o600});
  return {count,total};
 }finally{key.fill(0);}
}
function verify(repo,dir,master){
 const snapshot=run(repo,['rev-parse','HEAD']).toString().trim();
 const key=Buffer.from(c.hkdfSync('sha256',master,Buffer.alloc(32),Buffer.from('camarodiag-corpus-snapshot-v1'),32));
 const codec=envelopeCodec(key),seen=new Set();
 const read=ref=>{
  if(!ref||!/^[a-f0-9-]{36}$/.test(ref.id)||seen.has(ref.id))throw Error('invalid_ref');
  seen.add(ref.id);
  const bytes=fs.readFileSync(path.join(dir,ref.id+'.enc'));
  if(bytes.length!==ref.size||sha(bytes)!==ref.sha256)throw Error('ciphertext_integrity_failed');
  return codec.open(ref.id,'job',bytes);
 };
 try{
  const receipt=JSON.parse(fs.readFileSync(path.join(dir,'receipt.json'),'utf8'));
  if(receipt.schema!=='corpus-receipt-v1')throw Error('invalid_receipt');
  const root=read(receipt.root);
  if(root.schema!=='corpus-snapshot-v1'||root.snapshot!==snapshot)throw Error('snapshot_mismatch');
  const expected=run(repo,['ls-tree','-rz','--full-tree',snapshot]).toString('utf8').split('\0').filter(Boolean);
  let count=0,total=0;
  for(const page of root.pages){
   const p=read(page);if(p.schema!=='corpus-page-v1')throw Error('invalid_page');
   for(const f of p.files){
    const m=read(f);
    if(m.schema!=='corpus-file-v1'||expected[count]!==m.mode+' blob '+m.oid+'\t'+m.name)throw Error('file_identity_mismatch');
    const original=run(repo,['cat-file','blob',m.oid]);
    try{
     if(original.length!==m.size||sha(original)!==m.sha256)throw Error('source_digest_mismatch');
     let offset=0;
     for(const part of m.parts){
      const o=read(part);
      if(o.schema!=='corpus-chunk-v1')throw Error('invalid_chunk');
      const b=Buffer.from(o.data,'base64');
      try{
       if(b.toString('base64')!==o.data||b.length!==Math.min(CHUNK,original.length-offset)||!b.length||!b.equals(original.subarray(offset,offset+b.length)))throw Error('chunk_mismatch');
       offset+=b.length;
      }finally{b.fill(0);}
     }
     if(offset!==original.length)throw Error('incomplete_file');
     count++;total+=offset;
    }finally{original.fill(0);}
   }
  }
  if(count!==expected.length||count!==root.count||total!==root.total||fs.readdirSync(dir).length!==seen.size+1)throw Error('incomplete_snapshot');
  return {count,total};
 }finally{key.fill(0);}
}
if(require.main===module){
 let key;
 try{
  const [mode,repo,dir]=process.argv.slice(2);
  if(!['build','verify'].includes(mode)||!repo||!dir||process.argv.length!==5)throw Error('usage');
  key=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);
  const result=(mode==='build'?build:verify)(repo,dir,key);
  console.log(JSON.stringify({status:mode==='build'?'encrypted_snapshot_created':'encrypted_snapshot_verified',...result}));
 }catch(e){console.error('Corpus snapshot failed: '+(e.message&&/^[a-z_]+$/.test(e.message)?e.message:'operation_failed'));process.exitCode=1;}
 finally{key?.fill(0);}
}
module.exports={build,verify};

