"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {gunzipSync,gzipSync}=require('node:zlib');
const {sealCandidates}=require('./archive-legacy-help.cjs');
const {restoreBatches,unpack}=require('./restore-legacy-help.cjs');
const {buildDrafts:legacy}=require('./legacy-help-import.cjs');
const {buildDrafts:application}=require('./application-help-import.cjs');
const revision='a'.repeat(40);
function fixture(){
 const raw={schema:'camarodiag-legacy-help-candidates-v1',source_revision:revision,review_status:'awaiting_review',
  publication_authorized:false,counts:{generic:1},records:[{kind:'generic',code:'P0010',meaning:{fr:'Défaut',en:'Fault'}}]};
 const app=application({revision,english:'<string name="guide_connect_step_body">Connect</string>',
  french:'<string name="guide_connect_step_body">Connexion</string>',
  mapping:'Resource("guide_connect_step_body",R.string.guide_connect_step_body)'});
 const inputs={'legacy-help.json':raw,'legacy-help-review.json':legacy(raw),'application-help-review.json':app};
 return {app,bytes:sealCandidates(inputs,revision,app)};
}
test('restores separate unapproved batches into private content-addressed intake',async()=>{
 const {app,bytes}=fixture(),seen=[];
 const store={async importBytes(data,meta){seen.push({row:JSON.parse(data.toString()),meta});return {recordId:String(seen.length)}}};
 const result=await restoreBatches(store,bytes,revision,app);
 assert.equal(result.records,2);assert.equal(result.batches.length,2);
 assert.equal(result.publicationAuthorized,false);assert.equal(result.status,'awaiting_independent_review');
 assert.deepEqual(seen.map(x=>x.meta.kindHint),['dtc','documentation']);
 assert.ok(seen.every(x=>x.row.publicationAuthorized===false&&x.row.executionAuthorized===false&&x.row.draft.assessment===undefined));
 assert.equal(unpack(bytes)['legacy-help.json'].records.length,1);
});
test('rejects wrong revision, changed metadata and truncated tar before any store write',async()=>{
 const {app,bytes}=fixture();let calls=0;
 const store={async importBytes(){calls++;throw Error('unexpected write')}};
 await assert.rejects(restoreBatches(store,bytes,'b'.repeat(40),app));
 const tar=gunzipSync(bytes);
 tar[100]=49; // alter header mode without updating checksum
 await assert.rejects(restoreBatches(store,gzipSync(tar),revision,app));
 await assert.rejects(restoreBatches(store,gzipSync(tar.subarray(0,tar.length-512)),revision,app));
 const different=structuredClone(app);
 different.batches[0].entries[0].record.summary.en='changed';
 await assert.rejects(restoreBatches(store,bytes,revision,different));
 assert.equal(calls,0);
});
