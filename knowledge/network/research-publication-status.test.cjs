"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {publicationStatus}=require('./research-publication-status.cjs');
const id='a'.repeat(64),rows=[
 {jobId:'one',reviewDigest:'b'.repeat(64),changeDigest:'c'.repeat(64),status:'submitted_for_publication'},
 {jobId:'two',reviewDigest:'d'.repeat(64),changeDigest:'e'.repeat(64),status:'submission_prepared'},
 {jobId:'three',reviewDigest:'f'.repeat(64),changeDigest:null,status:'submitted_for_publication'}];
const store={submissions:async()=>({recordId:id,items:rows,sourceFullyReviewed:false})};
test('status distinguishes publication, missing admission, review and legacy without disclosing change digests',async()=>{
 const r=await publicationStatus(store,id,async q=>{
  a.deepEqual(q,[{id:'one',hash:rows[0].changeDigest},{id:'two',hash:rows[1].changeDigest}]);
  return [{id:'one',status:'published',sequence:10},{id:'two',status:'review'}];
 });
 a.equal(r.items[0].publishedSequence,10);a.equal(r.items[1].remoteStatus,'review');a.equal(r.items[2].remoteStatus,'legacy_digest_unavailable');
 a(!JSON.stringify(r).includes(rows[0].changeDigest));a.equal(r.sourceFullyReviewed,false);
 const missing=await publicationStatus(store,id,async()=>[{id:'one',status:'not_found'},{id:'two',status:'not_found'}]);
 a.equal(missing.items[0].remoteStatus,'remote_receipt_missing');a.equal(missing.items[1].remoteStatus,'not_found');
});
test('unknown or duplicate queue response fails closed; empty sources need no network',async()=>{
 await a.rejects(publicationStatus(store,id,async()=>[{id:'one',status:'pending'},{id:'one',status:'published',sequence:1}]),/invalid_queue_lookup/);
 await a.rejects(publicationStatus(store,id,async()=>[{id:'one',status:'published'},{id:'two',status:'pending'}]),/invalid_queue_lookup/);
 const empty=await publicationStatus({submissions:async()=>({recordId:id,items:[],sourceFullyReviewed:false})},id,async()=>{throw Error('network');});
 a.deepEqual(empty.items,[]);
});
