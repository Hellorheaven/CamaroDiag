"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {parseAssetSourceIndex}=require('./research-asset-references.cjs');
const {extractResearch}=require('./research-candidate-analysis.cjs');
const {createInventory}=require('./research-global-inventory.cjs');
const source={repository:'Fixture/Model',branch:'main',treeSha:'b'.repeat(40),rights:'unverified',category:'Fixture'};
const record={gitBlobSha:'a'.repeat(40),sizeBytes:32,extension:'bin',kind:'binary_image_unclassified',
 locations:[{repository:source.repository,ref:source.branch,path:'fixture.bin'}],status:'unreviewed_reference',
 downloaded:false,redistributionAuthorized:false,compatibilityConfirmed:false};
const input={schema:'camarodiag-unreviewed-asset-source-index-v1',state:'reference_only',publicationAuthorized:false,sources:[source],records:[record]};
test('index keeps provenance and rights claims without verified binary identity',()=>{
 const r=parseAssetSourceIndex(JSON.stringify(input));
 a.equal(r.rows.length,1);a.equal(r.rows[0].downloaded,false);a.equal(r.rows[0].redistributionAuthorized,false);
 a.equal(r.rows[0].locations[0].rightsClaim,'unverified');a.equal(r.rows[0].applicabilityVerified,false);
 a(!Object.hasOwn(r.rows[0],'sha256'));
});
test('rejects invalid source paths, missing source and claimed approval',()=>{
 const invalid=[{...record,locations:[{...record.locations[0],path:'../private.bin'}]},{...record,sizeBytes:0},
  {...record,locations:[{...record.locations[0],repository:'Other/Repo'}]},{...record,redistributionAuthorized:true}];
 const r=parseAssetSourceIndex(JSON.stringify({...input,records:[record,...invalid]}));a.equal(r.rows.length,1);a.equal(r.invalidCount,4);
 a.throws(()=>parseAssetSourceIndex(JSON.stringify({...input,publicationAuthorized:true})),/invalid_asset_source_index/);
});
test('asset references are grouped separately in global private inventory',()=>{
 const i=createInventory();
 for(const id of ['one','two'])i.add(extractResearch(Buffer.from(JSON.stringify(input)),{recordId:id,formatHint:'json_candidate',metadata:{kindHint:'unknown',sourceRef:'asset-source-index.json'}}));
 const r=i.finish();a.equal(r.counts.assetReferenceGroups,1);a.equal(r.counts.assetReferenceRows,2);
 a.equal(r.rows[0].variants[0].evidence.length,2);a.equal(r.publicationAuthorized,false);
});

test('multiple locations of one kind merge without inventing a classification conflict',()=>{
 const second={...record,locations:[{...record.locations[0],path:'other.bin'}]};
 const r=parseAssetSourceIndex(JSON.stringify({...input,records:[record,second,record]}));
 a.equal(r.rows.length,1);a.equal(r.conflictCount,0);a.equal(r.duplicateCount,1);
 a.equal(r.rows[0].locations.length,2);
 const conflict=parseAssetSourceIndex(JSON.stringify({...input,records:[record,{...second,kind:'firmware_candidate'}]}));
 a.equal(conflict.conflictCount,1);a.equal(conflict.rows[0].alternatives.length,1);
});
