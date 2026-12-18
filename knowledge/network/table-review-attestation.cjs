"use strict";
// An independently controlled reviewer signs the exact change and source
// catalogue records. The application cannot manufacture a reviewer signature.
const crypto=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const {prepareTableReview}=require('./ecu-table-review.cjs');
const SCHEMA='camarodiag-documentary-attestation-v1';
const SHA=/^[a-f0-9]{64}$/;
const KEY=/^[a-z0-9][a-z0-9.-]{0,63}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
function statement(corpus,sequence,request,change,keyId,documents){
 if(!Number.isSafeInteger(sequence)||sequence<1||typeof keyId!=='string'||!KEY.test(keyId))fail('invalid_documentary_attestation');
 const prepared=prepareTableReview(corpus,request,change);
 if(!['prepared','already_integrated'].includes(prepared.status))fail('documentary_review_required');
 const ids=change.input.sourceIds;
 if(!Array.isArray(documents)||documents.length!==ids.length)fail('invalid_documentary_attestation');
 const sources=new Map((corpus.sources??[]).map(s=>[s.id,s]));
 const evidence=documents.map((d,i)=>{
  if(!exact(d,['sourceId','documentDigest'])||d.sourceId!==ids[i]||typeof d.documentDigest!=='string'||!SHA.test(d.documentDigest))fail('invalid_documentary_attestation');
  const source=sources.get(d.sourceId);if(!source)fail('missing_source');
  return {sourceId:d.sourceId,documentDigest:d.documentDigest,catalogueDigest:digest(source)};
 });
 return {schema:SCHEMA,keyId,sequence,changeDigest:digest(change),evidence};
}
function signedBytes(s){return Buffer.from('camarodiag-documentary-attestation-v1:'+digest(s),'utf8');}
function verifyAttestation({corpus,sequence,request,bundle,trustedReviewers,allowLaterSequence=false}){
 if(!exact(bundle,['statement','change','signature'])||!(trustedReviewers instanceof Map)||
    !exact(bundle.statement,['schema','keyId','sequence','changeDigest','evidence'])||
    bundle.statement.schema!==SCHEMA||!Number.isSafeInteger(sequence)||sequence<1||
    !Number.isSafeInteger(bundle.statement.sequence)||bundle.statement.sequence<1||
    (allowLaterSequence?bundle.statement.sequence>sequence:bundle.statement.sequence!==sequence)||
    !Array.isArray(bundle.statement.evidence)||bundle.statement.evidence.length>8||
    bundle.statement.evidence.some(e=>!exact(e,['sourceId','documentDigest','catalogueDigest'])))fail('invalid_documentary_attestation');
 const key=trustedReviewers.get(bundle.statement.keyId);
 if(!key)fail('unknown_documentary_reviewer');
 let publicKey;
 try{publicKey=key.type==='public'?key:crypto.createPublicKey(key);}catch{fail('invalid_documentary_reviewer');}
 if(publicKey.asymmetricKeyType!=='ed25519'||publicKey.type!=='public')fail('invalid_documentary_reviewer');
 const expected=statement(corpus,bundle.statement.sequence,request,bundle.change,bundle.statement.keyId,
  bundle.statement.evidence.map(({sourceId,documentDigest})=>({sourceId,documentDigest})));
 if(digest(expected)!==digest(bundle.statement))fail('documentary_attestation_mismatch');
 const signature=bundle.signature;
 if(typeof signature!=='string'||! /^[A-Za-z0-9+/]{86}==$/.test(signature))fail('invalid_documentary_signature');
 const bytes=Buffer.from(signature,'base64');
 if(bytes.length!==64||bytes.toString('base64')!==signature||!crypto.verify(null,signedBytes(expected),publicKey,bytes))fail('invalid_documentary_signature');
 return {change:structuredClone(bundle.change),changeDigest:expected.changeDigest};
}
// Stable queue identity derived solely from the generalized reviewed change,
// never from a participant, request UUID, document fingerprint or timestamp.
function reviewJobId(changeDigest){
 if(typeof changeDigest!=='string'||!SHA.test(changeDigest))fail('invalid_documentary_attestation');
 const h=crypto.createHash('sha256').update('camarodiag-documentary-job-v1:'+changeDigest).digest('hex');
 return h.slice(0,8)+'-'+h.slice(8,12)+'-4'+h.slice(13,16)+'-8'+h.slice(17,20)+'-'+h.slice(20,32);
}
// Configuration is a bounded allowlist of public Ed25519 keys only.
function normalizeTrustedReviewers(keys,{releasePublicKey}={}){
 if(!(keys instanceof Map)||keys.size>32)fail('invalid_documentary_reviewers');
 const result=new Map(),fingerprints=new Set();
 const release=releasePublicKey===undefined?null:(releasePublicKey?.type==='public'?releasePublicKey:crypto.createPublicKey(releasePublicKey)).export({type:'spki',format:'der'});
 for(const [id,key] of keys){
  if(typeof id!=='string'||!KEY.test(id))fail('invalid_documentary_reviewer');
  if(key?.type!=='public'&&(typeof key!=='string'||!key.startsWith('-----BEGIN PUBLIC KEY-----\n')||key.length>1024))fail('invalid_documentary_reviewer');
  let pub;try{pub=key?.type==='public'?key:crypto.createPublicKey(key);}catch{fail('invalid_documentary_reviewer');}
  if(pub.asymmetricKeyType!=='ed25519'||pub.type!=='public')fail('invalid_documentary_reviewer');
  const der=pub.export({type:'spki',format:'der'}),fingerprint=der.toString('base64');
  if(fingerprints.has(fingerprint)||release?.equals(der))fail('documentary_keys_must_be_distinct');
  fingerprints.add(fingerprint);result.set(id,pub);
 }
 return result;
}
function parseTrustedReviewers(value,options){
 if(value===undefined||value==='')return new Map();
 if(typeof value!=='string'||Buffer.byteLength(value)>32768)fail('invalid_documentary_reviewers');
 let rows;try{rows=JSON.parse(value);}catch{fail('invalid_documentary_reviewers');}
 if(!rows||Object.getPrototypeOf(rows)!==Object.prototype)fail('invalid_documentary_reviewers');
 return normalizeTrustedReviewers(new Map(Object.entries(rows)),options);
}
module.exports={statement,signedBytes,verifyAttestation,reviewJobId,normalizeTrustedReviewers,parseTrustedReviewers};
