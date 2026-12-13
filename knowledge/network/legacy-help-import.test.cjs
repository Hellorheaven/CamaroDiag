"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {buildDrafts}=require('./legacy-help-import.cjs');
const text=(fr,en)=>({fr,en});
const scope={make:'Chevrolet',model:'Camaro',engine:'LFX',year_from:2012,year_to:2012,module:'ECM'};
function fixture(){
 const records=[
  {kind:'generic',code:'P0010',meaning:text('Défaut','Fault')},
  {kind:'explanation',code:'P0010',scope,meaning:text('Interprétation','Meaning'),
   severity:text('Élevée','High'),causes:{fr:['Cause A'],en:['Cause B']},
   checks:{fr:['Contrôle A'],en:['Check B']},applicability:text('Restriction','Restriction')},
  {kind:'applicability',code:'P0308',scope,meaning:text('Inapplicable','Not applicable')},
  {kind:'monitor',code:'P0010',scope,source_label:'12OBDG01',source_page:12,
   component:text('Composant','Component'),strategy:text('Stratégie','Strategy'),
   malfunction_criteria:text('Critère','Criterion'),enable_conditions:text('Conditions','Conditions'),
   failure_criteria:text('Échec','Failure'),mil_classification:'2 driving cycles'}
 ];
 return {schema:'camarodiag-legacy-help-candidates-v1',source_revision:'a'.repeat(40),
  review_status:'awaiting_review',publication_authorized:false,
  counts:{generic:1,explanation:1,applicability:1,monitor:1},records};
}
test('drafts preserve scope, bilingual causes, checks, GM locator and no review claim',()=>{
 const result=buildDrafts(fixture()),batch=result.batches[0],rows=batch.entries.map(x=>x.record);
 assert.equal(rows.length,4);assert.equal(result.publicationAuthorized,false);
 assert.equal(result.independentReviewRequired,true);assert.equal(batch.assessment,undefined);
 const e=rows.find(x=>x.id.endsWith('.explanation'));
 assert.deepEqual(e.scope,scope);assert.match(e.summary.fr,/Cause A/);assert.match(e.limitations.en,/Check B/);
 assert.deepEqual(e.documented_checks,{fr:['Contrôle A'],en:['Check B']});
 assert.ok(!/[\r\n]/.test(e.summary.fr)&&!/[\r\n]/.test(e.summary.en));
 assert.ok(!e.summary.fr.includes('Contrôle A')&&!e.summary.en.includes('Check B'));
 const g=rows.find(x=>x.id.endsWith('.generic'));assert.deepEqual(g.scope,{unverified_scope:'true'});
 const monitor=rows.find(x=>x.id.endsWith('.monitor'));assert.match(monitor.references[0].locator,/12OBDG01 p\. 12/);
 assert.ok(batch.sources.every(x=>x.record.url.includes('a'.repeat(40))));
 assert.ok(rows.every(x=>x.vehicle_verified===false&&x.execution_authorized===false&&x.evidence_status==='unreviewed_candidate'));
 assert.ok(batch.sources.every(x=>x.record.verification==='unreviewed_candidate'));
 assert.deepEqual(result,buildDrafts(fixture()));
});
test('rejects duplicate, invalid scope, fake approved state, unknown fields and mismatched totals',()=>{
 for(const change of [
  x=>{x.records.push(x.records[0]);x.counts.generic++},
  x=>{x.records[1].scope={...scope,year_to:2014}},
  x=>{x.records[1].scope={...scope,engine:'unknown'}},
  x=>{x.publication_authorized=true},
  x=>{x.records[0].vin='not allowed'},
  x=>{x.counts.generic++},
  x=>{x.records[3].source_page=0}
 ]){
  const input=fixture();change(input);assert.throws(()=>buildDrafts(input),/invalid_legacy_help_export/);
 }
});
