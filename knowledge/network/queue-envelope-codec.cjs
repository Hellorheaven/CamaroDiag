"use strict";
const c=require('node:crypto');
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const MAX=1024*1024;
function fail(code){throw Object.assign(Error(code),{code});}
function keyBytes(s){if(typeof s!=='string'||! /^[A-Za-z0-9+/]{43}=$/.test(s))fail('invalid_queue_key');const b=Buffer.from(s,'base64');if(b.length!==32||b.toString('base64')!==s)fail('invalid_queue_key');return b;}
function envelopeCodec(key){if(!Buffer.isBuffer(key)||key.length!==32)fail('invalid_queue_key');
  function aad(id,type){if(!UUID.test(id)||!['job','receipt'].includes(type))fail('invalid_queue_id');return Buffer.from('camarodiag-queue-v1:'+type+':'+id);}
  function seal(id,type,value){const a=aad(id,type),plain=Buffer.from(JSON.stringify(value));try{if(plain.length>MAX)fail('queue_payload_too_large');const nonce=c.randomBytes(12),cipher=c.createCipheriv('aes-256-gcm',key,nonce);cipher.setAAD(a);return Buffer.concat([Buffer.from([1]),nonce,cipher.update(plain),cipher.final(),cipher.getAuthTag()]);}finally{plain.fill(0);}}
  function open(id,type,b){const a=aad(id,type);if(!Buffer.isBuffer(b)||b.length<30||b.length>MAX+29||b[0]!==1)fail('invalid_queue_envelope');let p;try{const d=c.createDecipheriv('aes-256-gcm',key,b.subarray(1,13));d.setAAD(a);d.setAuthTag(b.subarray(-16));p=Buffer.concat([d.update(b.subarray(13,-16)),d.final()]);return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(p));}catch{fail('invalid_queue_envelope');}finally{p?.fill(0);}}
  return {seal,open};
}
module.exports={keyBytes,envelopeCodec};
