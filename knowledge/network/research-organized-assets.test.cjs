"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {planOrganizedAssets}=require('./research-organized-assets.cjs');
const row=(year,sha,size=1024,reference='12635020',module='ecm')=>({gitBlobSha:sha,extension:'bin',sizeBytes:size,status:'awaiting_review',
 locations:[{repository:'Hellorheaven/CamaroDiag-Knowledge',ref:'main',path:'pending/firmware/chevrolet/camaro/'+year+'/essence/3.6/'+module+'/'+reference+'-'+sha.slice(0,12)+'.bin'}]});
const parsed=rows=>({rows,invalidCount:0,conflictCount:0});
test('retains older years, same-reference variants and separate controllers',()=>{
 const p=planOrganizedAssets(parsed([row(1997,'a'.repeat(40)),row(2010,'b'.repeat(40)),row(2011,'c'.repeat(40)),row(2011,'d'.repeat(40),1024,'12635020','tcm')]));
 assert.equal(p.counts.files,4);assert.equal(p.counts.uniqueGitObjects,4);
 assert.equal(p.items[0].year,1997);assert.equal(p.cohorts.length,1);assert.equal(p.cohorts[0].members.length,3);
 assert.equal(p.cohorts[0].equivalenceVerified,false);assert.equal(p.publicationAuthorized,false);
 assert.equal(Object.hasOwn(p.batches[0][0],'permissionToCopy'),false);
});
test('unknowns stay visible but do not imply a cohort',()=>{
 const p=planOrganizedAssets(parsed([row(2012,'a'.repeat(40),1024,'unknown'),row(2012,'b'.repeat(40),1024,'unknown')]));
 assert.equal(p.counts.uncertain,2);assert.equal(p.cohorts.length,0);
});
test('batches respect existing file and byte limits',()=>{
 const rows=Array.from({length:51},(_,i)=>row(2010+i,i.toString(16).padStart(40,'a'),1024));
 assert.deepEqual(planOrganizedAssets(parsed(rows)).batches.map(x=>x.length),[50,1]);
 assert.deepEqual(planOrganizedAssets(parsed(rows.slice(0,5).map(x=>({...x,sizeBytes:64*1024*1024})))).batches.map(x=>x.length),[4,1]);
});
test('invalid path suffix is excluded and no eligible rows fails',()=>{
 const a=row(2012,'a'.repeat(40)),b=row(2013,'b'.repeat(40));
 b.locations[0].path=b.locations[0].path.replace('bbbbbbbbbbbb','cccccccccccc');
 assert.equal(planOrganizedAssets(parsed([a,b])).excluded.length,1);
 assert.throws(()=>planOrganizedAssets(parsed([b])),{code:'invalid_source_selection'});
});

test('private comparison plans only raw binary cohorts',()=>{
 const rows=[row(2012,'a'.repeat(40)),row(2012,'b'.repeat(40))];
 for(const r of rows){r.extension='hex';r.locations[0].path=r.locations[0].path.replace(/\.bin$/,'.hex');}
 const p=planOrganizedAssets(parsed(rows));assert.equal(p.counts.files,2);assert.equal(p.cohorts.length,0);
});
