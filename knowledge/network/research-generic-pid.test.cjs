"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {parseGenericPid}=require('./research-generic-pid.cjs');
const {extractResearch}=require('./research-candidate-analysis.cjs');
const {createInventory}=require('./research-global-inventory.cjs');
const row=(pid='0C',mode='01',formula='(256*A + B) / 4')=>`- pid: "${pid}"
  mode: "${mode}"
  bytes: 2
  formula: "${formula}"
  unit: rpm
  range: [0, 16383.75]
  name:
    en: Fixture RPM
    de: Fixture DE
  sources:
    - https://example.invalid/ref
`;
test('strict generic PID parser keeps formula as text and preserves source references',()=>{
 const r=parseGenericPid(Buffer.from(row()),'01');
 a.equal(r.rows[0].parameter,'0C');a.equal(r.rows[0].formula,'(256*A + B) / 4');
 a.equal(r.rows[0].executionAuthorized,false);a.equal(r.provenance.licenseVerified,false);
 a.match(r.provenance.gitBlobSha,/^[a-f0-9]{40}$/);
 const conflict=parseGenericPid(Buffer.from(row()+row('0C','01','A')),'01');
 a.equal(conflict.rows[0].alternatives.length,1);a.equal(conflict.conflictCount,1);
});
test('rejects general YAML features, malformed range, duplicate keys and mode mismatch',()=>{
 for(const bad of [row().replace('rpm','&alias rpm'),row().replace('range: [0, 16383.75]','range: [3, 1]'),row().replace('  bytes: 2','  bytes: 2\n  bytes: 3'),row('0C','09'),row()+'---\n'])
  a.throws(()=>parseGenericPid(Buffer.from(bad),'01'),/invalid_pid_yaml/);
});
test('generic PID inventory is separate from manufacturer signals; identifier definition is tagged',()=>{
 const i=createInventory();
 for(const [id,mode] of [['one','01'],['two','09']]){
  const raw=Buffer.from(row(mode==='09'?'02':'0C',mode));
  i.add(extractResearch(raw,{recordId:id,metadata:{kindHint:'pid',sourceRef:'historical:upstream/obdex/mode'+mode+'.yaml'}}));
 }
 const result=i.finish();a.equal(result.counts.genericPidGroups,2);a.equal(result.counts.signalGroups,0);
 a.equal(result.rows.find(r=>r.mode==='09').variants[0].candidate.identifierSensitive,true);
});
