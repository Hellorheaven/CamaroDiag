"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {compareCohort,validateCohortReport}=require('./calibration-cohort.cjs');
test('same positional comparison as Android, retaining distinct support levels',()=>{
 const baseline=Buffer.alloc(5),one=Buffer.from([1,2,3,0,0]),two=Buffer.from([1,4,0,0,5]);
 const r=compareCohort(baseline,[one,two]);
 a.deepEqual(r.changedByExactly,[1,2,2]);a.deepEqual(r.candidateChangedBytes,[3,3]);
 a.equal(r.unanimousChangedBytes,1);a.equal(r.conflictingChangedBytes,1);
 a.equal(r.compatibilityConfirmed,false);a.equal(r.executionAuthorized,false);
 a.deepEqual(baseline,Buffer.alloc(5));a.deepEqual(one,Buffer.from([1,2,3,0,0]));
 const text=JSON.stringify(r);for(const field of ['sha256','offset','path','referenceId'])a(!text.includes(field));
});
test('three alternatives, duplicates, incompatible lengths and invalid statistics',()=>{
 const baseline=Buffer.alloc(4),one=Buffer.from([1,1,1,0]),two=Buffer.from([1,2,0,0]),three=Buffer.from([1,0,0,0]);
 const r=compareCohort(baseline,[one,two,three]);
 a.deepEqual(r.changedByExactly,[1,1,1,1]);a.deepEqual(r.candidateChangedBytes,[3,2,1]);
 a.equal(r.unanimousChangedBytes,1);a.equal(r.conflictingChangedBytes,0);
 for(const candidates of [[one,Buffer.from(one)],[one,Buffer.from(baseline)],[one,Buffer.alloc(3)],[one],[one,two,three,Buffer.from([2,0,0,0])]])
  a.throws(()=>compareCohort(baseline,candidates),/invalid_calibration_cohort/);
 for(const invalid of [{...r,publicationAuthorized:true},{...r,changedByExactly:[0,1,1,2]},{...r,conflictingChangedBytes:2},{...r,raw:'private'}])
  a.throws(()=>validateCohortReport(invalid),/invalid_calibration_cohort/);
 a.throws(()=>compareCohort(baseline,[one,two],{guard:()=>{throw Error('cancelled');}}),/cancelled/);
});
