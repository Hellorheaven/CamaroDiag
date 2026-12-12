"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {analyzeComparison,explainComparisonInsights}=require('./asset-comparison-insights.cjs');
const {comparisonEvidence,explainAssetEvidence}=require('./asset-chat-evidence.cjs');
const base={kind:'comparison',referenceSize:100,localSizeBytes:100,changedBytes:5,changedRanges:3,identical:false,regionStatus:'no_reviewed_layout',regions:[],unclassifiedComparedBytes:null,unclassifiedChangedBytes:null,tables:{status:'no_reviewed_pair',tables:[]},executionAuthorized:false};
test('length differences and byte differences remain separate measurements',()=>{
 const r=analyzeComparison({...base,localSizeBytes:110});
 assert.equal(r.status,'different_length');assert.equal(r.commonBytes,100);assert.equal(r.appendedBytes,10);assert.equal(r.missingBytes,0);
 assert.equal(r.changedBytes,5);assert.equal(r.compatibilityConfirmed,false);
 const shorter=analyzeComparison({...base,localSizeBytes:80});
 assert.equal(shorter.commonBytes,80);assert.equal(shorter.missingBytes,20);
 const same=analyzeComparison({...base,changedBytes:0,changedRanges:0,identical:true});
 assert.equal(same.status,'identical');
 const suffix=analyzeComparison({...base,localSizeBytes:101,changedBytes:0,changedRanges:0});
 assert.equal(suffix.status,'different_length');assert.equal(suffix.changedBytes,0);
});
test('region coverage separates known reference positions from unclassified changes',()=>{
 const r=analyzeComparison({...base,regionStatus:'reference_regions_only',regions:[
  {kind:'program',regionCount:1,comparedBytes:30,changedBytes:0},
  {kind:'calibration',regionCount:2,comparedBytes:40,changedBytes:3}
 ],unclassifiedComparedBytes:30,unclassifiedChangedBytes:2});
 assert.deepEqual(r.regionCoverage,{classifiedBytes:70,totalBytes:100,classifiedChangedBytes:3,unclassifiedChangedBytes:2});
 assert.equal(r.changeDistribution,'partially_classified');assert.deepEqual(r.affectedRegions,['calibration']);
 assert(explainComparisonInsights(r,'fr').join(' ').includes('70/100'));
 assert(explainComparisonInsights(r,'en').join(' ').includes('not compatibility probability'));
});
test('only aligned and reviewed tables contribute changed or unchanged counts',()=>{
 const r=analyzeComparison({...base,tables:{status:'reviewed_pair',tables:[
  {status:'aligned',values:{count:4,changedCount:1}},{status:'aligned',values:{count:4,changedCount:0}},
  {status:'axes_unaligned',values:null},{status:'invalid_numeric_data',values:null}
 ]}});
 assert.deepEqual(r.tableCounts,{alignedChanged:1,alignedUnchanged:1,axesUnaligned:1,invalidNumeric:1});
 assert.equal(r.executionAuthorized,false);assert.equal(r.publicationAuthorized,false);
});
test('inconsistent counts, impossible ranges and layout claims fail closed',()=>{
 for(const bad of [
  {...base,changedBytes:101},{...base,changedBytes:0},{...base,identical:true},
  {...base,changedRanges:6},{...base,changedBytes:99,changedRanges:3},
  {...base,regionStatus:'different_length'},
  {...base,regionStatus:'reference_regions_only',regions:[{kind:'program',regionCount:1,comparedBytes:30,changedBytes:1}],unclassifiedComparedBytes:70,unclassifiedChangedBytes:0},
  {...base,tables:{status:'unknown_candidate',tables:[{status:'aligned',values:{count:2,changedCount:1}}]}}
 ])assert.throws(()=>analyzeComparison(bad),/invalid_asset_report/);
});
test('trusted comparison projection and chat explanation carry no raw bytes',()=>{
 const report={metadata:{executionAuthorized:false,sourceReferences:[]},data:{referenceSize:100,observedSize:110,comparedBytes:100,changedBytes:5,changedRanges:3,identical:false,executionAuthorized:false},
 referenceRegions:{status:'different_length',regions:[],unclassifiedComparedBytes:null,unclassifiedChangedBytes:null,executionAuthorized:false}};
 const e=comparisonEvidence(report);
 const text=explainAssetEvidence(e,'fr').message;
 assert(text.includes('10 / 0'));assert(text.includes('5.00 %'));assert(text.includes('compatibilité'));
 assert.throws(()=>comparisonEvidence({...report,data:{...report.data,comparedBytes:99}}),/invalid_asset_report/);
});
