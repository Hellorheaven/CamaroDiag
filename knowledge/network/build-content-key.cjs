"use strict";
// Build-time AES-GCM envelope, not a hardware secret. The shipped wrapping
// material is intentionally recoverable by the application, as on Android.
const crypto=require('node:crypto');
const fail=()=>{throw Error('invalid_knowledge_build_key');};
const idPattern=/^[a-f0-9]{32}$/;
function decode(value,size){
 if(typeof value!=='string'||value.length!==4*Math.ceil(size/3))fail();
 const b=Buffer.from(value,'base64');
 if(b.length!==size||b.toString('base64')!==value){b.fill(0);fail();}
 return b;
}
function seal(id,raw){
 if(!idPattern.test(id??'')||!Buffer.isBuffer(raw)||raw.length!==32)fail();
 const wrap=crypto.randomBytes(32),nonce=crypto.randomBytes(12);
 try{
  const c=crypto.createCipheriv('aes-256-gcm',wrap,nonce);c.setAAD(Buffer.from(id));
  const envelope=Buffer.concat([nonce,c.update(raw),c.final(),c.getAuthTag()]);
  return {id,wrap:wrap.toString('base64'),envelope:envelope.toString('base64')};
 }finally{wrap.fill(0);nonce.fill(0);}
}
function open(expected,value){
 if(!idPattern.test(expected??'')||expected!==value?.id)fail();
 const wrap=decode(value.wrap,32);let sealed;
 try{
  sealed=decode(value.envelope,60);
  const c=crypto.createDecipheriv('aes-256-gcm',wrap,sealed.subarray(0,12));
  c.setAAD(Buffer.from(expected));c.setAuthTag(sealed.subarray(44));
  const prefix=c.update(sealed.subarray(12,44));
  try{return Buffer.concat([prefix,c.final()]);}finally{prefix.fill(0);}
 }finally{wrap.fill(0);sealed?.fill(0);}
}
function configured(env=process.env,embedded=null){
 const id=env.KNOWLEDGE_CONTENT_KEY_ID,text=env.KNOWLEDGE_ENCRYPTION_KEY;
 if(id||text){
  if(!idPattern.test(id??''))fail();
  return {id,key:decode(text,32)};
 }
 if(!embedded)return null;
 return {id:embedded.id,key:open(embedded.id,embedded)};
}
module.exports={seal,open,configured};
