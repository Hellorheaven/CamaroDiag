"use strict";
const test=require('node:test'),a=require('node:assert/strict'),c=require('node:crypto');
const {archiveResearch,restoreResearch,recoverResearchReceipt,researchKey}=require('./migrate-research-quarantine.cjs');
function storage(){
 const rows=new Map();let id=0;
 return {rows,async ensure(name,encrypted,verify){
  if(!rows.has(name))rows.set(name,{assetId:++id,bytes:Buffer.from(encrypted)});
  const r=rows.get(name),checked=verify(Buffer.from(r.bytes));
  return {releaseId:1,assetId:r.assetId,...checked};
 },async listResearchObjects(){return [...rows].map(([name,r])=>({name,releaseId:1,assetId:r.assetId,encryptedSize:r.bytes.length}));},async read(p){const r=rows.get(p.name);if(!r||r.assetId!==p.assetId)throw Error('missing');return Buffer.from(r.bytes);}};
}
test('research archive round trips, is encrypted and retries without duplicate assets',async()=>{
 const key=c.randomBytes(32),archive=Buffer.concat([Buffer.from('synthetic research'),c.randomBytes(1100000)]),s=storage();
 const first=await archiveResearch(archive,key,s);a.equal(first.status,'encrypted_archive_verified');a.equal(first.partCount,3);
 a.equal(s.rows.size,4);for(const r of s.rows.values())a(!r.bytes.includes(Buffer.from('synthetic research')));
 const second=await archiveResearch(archive,key,s);a.deepEqual(first,second);a.equal(s.rows.size,4);
 a.deepEqual(await restoreResearch(first.receipt,key,s),archive);
 a(!researchKey(key).equals(key));
});
test('wrong key, corrupt ciphertext and missing chunks fail closed',async()=>{
 const key=c.randomBytes(32),archive=Buffer.from('synthetic research'),s=storage(),r=await archiveResearch(archive,key,s);
 await a.rejects(restoreResearch(r.receipt,c.randomBytes(32),s));
 const part=[...s.rows.keys()].find(n=>n!==r.receipt.name),saved=Buffer.from(s.rows.get(part).bytes);
 s.rows.get(part).bytes[15]^=1;await a.rejects(restoreResearch(r.receipt,key,s),/research_integrity_failed/);
 s.rows.get(part).bytes=saved;s.rows.delete(part);await a.rejects(restoreResearch(r.receipt,key,s));
});

test('receipt is recoverable from the remote encrypted manifest without historical Git or CI artifact',async()=>{
 const key=c.randomBytes(32),archive=Buffer.from('synthetic research'),s=storage();
 const first=await archiveResearch(archive,key,s);
 a.deepEqual(await recoverResearchReceipt(key,s),first);
 await a.rejects(recoverResearchReceipt(c.randomBytes(32),s),/research_manifest_not_found/);
 await a.rejects(recoverResearchReceipt(key,s,{snapshot:'a'.repeat(40)}),/research_manifest_not_found/);
 const second=await archiveResearch(Buffer.from('different synthetic archive'),key,s);
 a.notEqual(first.receipt.name,second.receipt.name);
 await a.rejects(recoverResearchReceipt(key,s),/ambiguous_research_manifest/);
});
