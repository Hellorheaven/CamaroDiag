"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {buildDrafts}=require('./application-help-import.cjs');
const fixture=()=>({revision:'a'.repeat(40),
 english:'<resources><string name="guide_connect_step_body">Connect an adapter.</string><string name="control_windows_explanation">Verified hardware only.</string><string name="live_pid_rpm">Engine speed</string><string name="dtc_desc_p0010">Actuator circuit</string></resources>',
 french:'<resources><string name="guide_connect_step_body">Brancher l\\\'adaptateur.</string><string name="control_windows_explanation">Matériel vérifié uniquement.</string><string name="live_pid_rpm">Régime moteur</string><string name="dtc_desc_p0010">Circuit actionneur</string></resources>',
 mapping:'Resource("guide_connect_step_body",R.string.guide_connect_step_body),Resource("control_windows_explanation",R.string.control_windows_explanation),Resource("live_pid_rpm",R.string.live_pid_rpm)'});
test('bilingual static guides, PID labels and DTC labels become unsigned review candidates',()=>{
 const result=buildDrafts(fixture()),rows=result.batches[0].entries.map(x=>x.record);
 assert.equal(result.count,4);
 assert.equal(result.publicationAuthorized,false);
 assert.equal(result.batches[0].assessment,undefined);
 assert.ok(rows.every(r=>r.vehicle_verified===false&&r.execution_authorized===false&&r.scope.unverified_scope==='true'));
 assert.equal(rows.find(r=>r.topic==='help:guide-connect-step-body').summary.fr,"Brancher l'adaptateur.");
 assert.equal(rows.find(r=>r.topic==='help:control-windows-explanation').safety_critical,true);
 assert.match(rows.find(r=>r.topic==='help:live-pid-rpm').limitations.en,/no normal range/);
 assert.equal(rows.find(r=>r.topic==='dtc:P0010').summary.en,'Actuator circuit');
 assert.ok(result.batches[0].sources.every(s=>s.record.url.includes('a'.repeat(40))));
 assert.deepEqual(result,buildDrafts(fixture()));
});
test('fail closed for missing translations, dynamic format strings and unsafe XML',()=>{
 for(const mutate of [
  x=>{x.french=x.french.replace('name="live_pid_rpm"','name="other"')},
  x=>{x.english=x.english.replace('Engine speed','PID %1$s')},
  x=>{x.english='<!DOCTYPE resources>'+x.english},
  x=>{x.mapping+=',Resource("live_pid_rpm",R.string.live_pid_rpm)'},
  x=>{x.mapping=x.mapping.replace('R.string.live_pid_rpm','R.string.other')}
 ]){const x=fixture();mutate(x);assert.throws(()=>buildDrafts(x),/invalid_application_help_source/);}
});
