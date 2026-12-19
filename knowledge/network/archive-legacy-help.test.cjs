"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {gunzipSync}=require('node:zlib');
const {sealCandidates}=require('./archive-legacy-help.cjs');
const {buildDrafts:legacy}=require('./legacy-help-import.cjs');
const {buildDrafts:application}=require('./application-help-import.cjs');
const revision='a'.repeat(40);
function fixture(){
 const raw={schema:'camarodiag-legacy-help-candidates-v1',source_revision:revision,review_status:'awaiting_review',
  publication_authorized:false,counts:{generic:1},records:[{kind:'generic',code:'P0010',meaning:{fr:'Défaut',en:'Fault'}}]};
 const app=application({revision,english:'<string name="guide_connect_step_body">Connect</string>',
  french:'<string name="guide_connect_step_body">Connexion</string>',
  mapping:'Resource("guide_connect_step_body",R.string.guide_connect_step_body)'});
 return {app,inputs:{'legacy-help.json':raw,'legacy-help-review.json':{...structuredClone(legacy(raw)),intake:{privateReceipt:'not-archived'}},
  'application-help-review.json':structuredClone(app)}};
}
function unpack(bytes){
 const tar=gunzipSync(bytes),rows={};let offset=0;
 while(tar[offset]!==0){
  const header=tar.subarray(offset,offset+512),name=header.subarray(0,100).toString().split('\0')[0];
  const size=parseInt(header.subarray(124,136).toString(),8);
  const sum=parseInt(header.subarray(148,156).toString(),8),copy=Buffer.from(header);
  copy.fill(32,148,156);assert.equal(copy.reduce((a,b)=>a+b,0),sum);
  rows[name]=JSON.parse(tar.subarray(offset+512,offset+512+size).toString());
  offset+=512+Math.ceil(size/512)*512;
 }
 assert.equal(tar.length-offset,1024);return rows;
}
test('deterministic source-derived archive excludes private intake metadata',()=>{
 const {app,inputs}=fixture(),bytes=sealCandidates(inputs,revision,app);
 assert.deepEqual(bytes,sealCandidates(inputs,revision,app));
 const rows=unpack(bytes);
 assert.deepEqual(Object.keys(rows),['application-help-review.json','legacy-help-review.json','legacy-help.json']);
 assert.equal(rows['legacy-help-review.json'].intake,undefined);
 assert.deepEqual(rows['legacy-help-review.json'],legacy(inputs['legacy-help.json']));
 assert.deepEqual(rows['application-help-review.json'],app);
});
test('rejects altered review content and wrong source revision',()=>{
 const {app,inputs}=fixture();
 inputs['legacy-help-review.json'].batches[0].entries[0].record.summary.en='changed';
 assert.throws(()=>sealCandidates(inputs,revision,app),/invalid_help_review/);
 const second=fixture();second.inputs['application-help-review.json'].batches[0].entries[0].record.summary.en='changed';
 assert.throws(()=>sealCandidates(second.inputs,revision,second.app),/invalid_help_review/);
 const third=fixture();
 assert.throws(()=>sealCandidates(third.inputs,'b'.repeat(40),third.app),/invalid_help_revision/);
});
