"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {extractResearch}=require('./research-candidate-analysis.cjs');
const {createInventory,scanIntake,pageInventory}=require('./research-global-inventory.cjs');
const dtc={code:'P0001',title:{en:'Fixture label',de:'Fixture DE'},sourceUrls:['https://example.invalid/a'],upstreamReviewedOn:null};
const extract=(id,rows)=>extractResearch(Buffer.from(rows.map(JSON.stringify).join('\n')),{recordId:id,metadata:{kindHint:'dtc',sourceRef:'fixture.jsonl'}});
test('global inventory merges exact interpretations but preserves conflicting source rows',()=>{
 const i=createInventory();
 i.add(extract('first',[dtc,{...dtc,title:{...dtc.title,en:'Different label'}}]));
 i.add(extract('second',[{...dtc,sourceUrls:['https://example.invalid/b']}]));
 const r=i.finish();
 a.equal(r.counts.dtcRows,2);a.equal(r.counts.dtcGroups,1);a.equal(r.counts.conflictingGroups,1);
 a.equal(r.counts.mergedObservations,1);a.equal(r.rows[0].variants.length,2);
 a.equal(r.rows[0].variants.find(v=>v.evidence.length===2).evidence[1].sourceUrls[0],'https://example.invalid/b');
 a.equal(r.publicationAuthorized,false);a.equal(r.rows[0].applicabilityVerified,false);
 a.throws(()=>i.add(extract('first',[dtc])),/invalid_research_inventory/);
});
test('signal identities include upstream vehicle repository and exact conditions',()=>{
 const input={schema:'camarodiag-obdb-research-v1',publicationAuthorized:false,executionAuthorized:false,
 source:{repository:'Fixture/A',path:'signals.json',gitBlobSha:'a'.repeat(40),license:'CC-BY-SA-4.0',licenseUrl:'https://example.invalid/license',attribution:'Fixture'},
 commands:[{hdr:'7E0',cmd:{'01':'0C'},signals:[{id:'rpm',name:'RPM',fmt:{len:16,div:4}}]}]};
 const i=createInventory();
 function add(id){i.add(extractResearch(Buffer.from(JSON.stringify(input)),{recordId:id,formatHint:'json_candidate',metadata:{kindHint:'pid',sourceRef:'signals.json'}}));}
 add('first');input.commands[0].dbg=true;add('second');input.source.repository='Fixture/B';add('third');
 const r=i.finish();a.equal(r.counts.signalGroups,2);a.equal(r.counts.conflictingGroups,1);
 a.equal(pageInventory(r,{kind:'signal',limit:1}).nextOffset,1);
});
test('scan reads each file once, includes unsupported files and refuses duplicate pages',async()=>{
 const raw=Buffer.from(JSON.stringify(dtc)),items=[{recordId:'a',sizeBytes:raw.length},{recordId:'b',sizeBytes:2}];let reads=0;
 const store={list:async()=>({items,nextOffset:null}),withBytes:async(id,fn)=>{reads++;return fn(id==='a'?raw:Buffer.from('xx'),{recordId:id,metadata:{kindHint:id==='a'?'dtc':'unknown',sourceRef:'fixture.jsonl'}});}};
 const r=await scanIntake(store);a.equal(reads,2);a.equal(r.counts.manualFiles,1);a.equal(r.counts.dtcGroups,1);
});
