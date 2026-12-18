"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {analyzeResearch,dtcCandidates,signalCandidates}=require('./research-candidate-analysis.cjs');
const dtc={code:'P0001',title:{en:'Synthetic fault label',de:'Synthetische Meldung'},sourceUrls:['https://example.invalid/ref'],upstreamReviewedOn:'2026-01-01'};
test('generic DTC candidates preserve references and expose conflicts without verified applicability',()=>{
 const rows=[dtc,dtc,{...dtc,title:{...dtc.title,en:'Other label'}},{...dtc,code:'P0002'},{...dtc,code:'bad'}];
 const record={recordId:'fixture',metadata:{kindHint:'dtc',sourceRef:'historical:dtc/part.jsonl'}};
 const result=analyzeResearch(Buffer.from(rows.map(JSON.stringify).join('\n')),record,{limit:1});
 a.equal(result.candidateCount,2);a.equal(result.invalidCount,1);a.equal(result.duplicateCount,1);a.equal(result.conflictCount,1);
 a.equal(result.items[0].status,'conflicting_candidates');a.equal(result.items[0].applicabilityVerified,false);
 a.equal(result.publicationAuthorized,false);a.equal(result.nextOffset,1);
});
test('OBDb inventory preserves license and unverified scope without executing formats',()=>{
 const input={schema:'camarodiag-obdb-research-v1',publicationAuthorized:false,executionAuthorized:false,
 source:{repository:'Fixture/Model',path:'signals.json',gitBlobSha:'a'.repeat(40),license:'CC-BY-SA-4.0',licenseUrl:'https://example.invalid/license',attribution:'Fixture attribution'},
 commands:[{hdr:'7E0',rax:'7E8',cmd:{'01':'0C'},dbg:true,dbgfilter:{from:2012},signals:[{id:'fixture.signal',name:'Synthetic RPM',fmt:{len:16,div:4,unit:'rpm'}}]},
 {hdr:'7E0',cmd:{'2E':'1234'},signals:[]}]};
 const result=signalCandidates(JSON.stringify(input));
 a.equal(result.rows.length,1);a.equal(result.invalidCount,1);a.equal(result.rows[0].debug,true);
 a.deepEqual(result.rows[0].scopeHints.debugFilter,{from:2012});a.equal(result.provenance.license,'CC-BY-SA-4.0');
 a.equal(result.rows[0].executionAuthorized,false);a.equal(result.rows[0].applicabilityVerified,false);
 a.throws(()=>signalCandidates(JSON.stringify({...input,publicationAuthorized:true})),/invalid_obdb_research/);
});
test('unsupported formats and non-text remain review-only',()=>{
 const r={recordId:'fixture',metadata:{kindHint:'firmware',sourceRef:'fixture'}};
 a.equal(analyzeResearch(Buffer.from([0xff,0xff]),r).reason,'non_text');
 a.equal(analyzeResearch(Buffer.from('not parsed'),r).kind,'manual_review');
 a.throws(()=>analyzeResearch(Buffer.from('x'),r,{limit:101}),/invalid_research_analysis/);
});
