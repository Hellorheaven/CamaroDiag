"use strict";
// This reads static source resources only, not Android preferences or vehicle
// data. Outputs private, unsigned documentary drafts; never writes to Git.
const fs=require('node:fs/promises'),path=require('node:path');
const {digest}=require('./publication-engine.cjs');
const {normalize}=require('./diagnostic-standard.cjs');
const {openPrivateIntake}=require('./private-research-intake.cjs');
const KEY=/^[a-z][a-z0-9_]{0,100}$/;
const HEX=/^[a-f0-9]{40}$/;
const fail=()=>{throw Error('invalid_application_help_source');};
const sensitive=k=>/^(control|cal|flexfuel|functional)_/.test(k)||['dtc_clear_description','guide_safety_body','guide_tests_body','guide_maps_body'].includes(k);
const pid=k=>/^(live_pid|obd_pid)_/.test(k);
const dtc=k=>/^dtc_desc_[pbcu][0-3][0-9a-f]{3}$/.test(k);
function readStrings(xml){
 if(typeof xml!=='string'||xml.length>4*1024*1024||/<!DOCTYPE|<!ENTITY/i.test(xml))fail();
 const rows=new Map();
 for(const m of xml.matchAll(/<string name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)){
  if(!KEY.test(m[1])||rows.has(m[1]))fail();
  rows.set(m[1],m[2]);
 }
 if(!rows.size)fail();return rows;
}
function decode(s){
 if(typeof s!=='string'||s.length>4096||/[<>%\r\n]/.test(s))fail();
 const out=s.replace(/&(?:amp|lt|gt|quot|apos);/g,x=>({'&amp;':'&','&lt;':'<','&gt;':'>','&quot;':'"','&apos;':"'"})[x])
  .replace(/\\'/g,"'").replace(/\\"/g,'"');
 if(!out.trim()||/\\|&[a-z#][^;]*;|[\p{C}]/u.test(out))fail();
 return out;
}
function buildDrafts({revision,english,french,mapping}){
 if(!HEX.test(revision??'')||typeof mapping!=='string'||mapping.length>128*1024)fail();
 const en=readStrings(english),fr=readStrings(french);
 const keys=[...mapping.matchAll(/Resource\("([a-z0-9_]+)",R\.string\.([a-z0-9_]+)\)/g)].map(m=>{if(m[1]!==m[2])fail();return m[1];});
 if(!keys.length||keys.length>1000||new Set(keys).size!==keys.length)fail();
 for(const k of en.keys())if(dtc(k)){if(!fr.has(k))fail();keys.push(k);}
 const scope={unverified_scope:'true'},sources=new Map(),entries=[];
 const source=(locale,file)=>{
  const raw={publisher:'CamaroDiag',title:'Embedded application strings ('+locale+')',
   url:'https://github.com/Hellorheaven/CamaroDiag/blob/'+revision+'/app/src/main/res/'+file+'/strings.xml',
   verification:'unreviewed_candidate'};
  const id='legacy-help.source.'+digest(raw);sources.set(id,{id,...raw});return id;
 };
 const enId=source('en','values'),frId=source('fr','values-fr');
 for(const k of [...new Set(keys)].sort()){
  if(!en.has(k)||!fr.has(k))fail();
  const code=dtc(k)?k.slice(9).toUpperCase():null;
  const summary={fr:decode(fr.get(k)),en:decode(en.get(k))};
  const limitations=pid(k)?{fr:'Libellé uniquement : aucune plage normale, formule ou prise en charge ECU déduite.',en:'Label only: no normal range, formula or ECU support inferred.'}:
   {fr:'Aide documentaire à relire ; aucune autorisation ECU ni compatibilité établie.',en:'Documentary help pending review; no ECU authorization or compatibility established.'};
  const record={id:code?'legacy-help.ui-dtc.'+code.toLowerCase():'legacy-help.application.'+k.replaceAll('_','-'),
   topic:code?'dtc:'+code:'help:'+k.replaceAll('_','-'),scope,keywords:code?[code]:['guide',k.replaceAll('_',' ')],
   summary,limitations,references:[{source_id:enId,locator:k},{source_id:frId,locator:k}],
   evidence_status:'unreviewed_candidate',verification:'unreviewed_candidate',vehicle_verified:false,execution_authorized:false,
   safety_critical:sensitive(k)};
  normalize(record,sources);entries.push({expectedDigest:null,record});
 }
 const batches=[];
 for(let i=0;i<entries.length;i+=100)batches.push({kind:'documentary',entries:entries.slice(i,i+100),
  sources:[...sources.values()].map(record=>({expectedDigest:null,record}))});
 return {schema:'camarodiag-application-help-review-v1',sourceRevision:revision,
  count:entries.length,batches,independentReviewRequired:true,publicationAuthorized:false,executionAuthorized:false};
}
async function run([root,revision,output],env=process.env){
 if(!root||!output||!path.isAbsolute(root)||!path.isAbsolute(output))fail();
 const parent=await fs.realpath(path.dirname(output)),st=await fs.lstat(parent);
 if(parent!==path.dirname(output)||!st.isDirectory()||(st.mode&0o077)!==0)fail();
 for(let d=parent;;d=path.dirname(d)){
  if(await fs.lstat(path.join(d,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;}))fail();
  if(d===path.dirname(d))break;
 }
 // Read the exact named Git revision, never claim that a dirty working copy
 // is the immutable provenance for the extracted text.
 if(!HEX.test(revision??''))fail();
 const {execFileSync}=require('node:child_process');
 const read=p=>execFileSync('git',['-C',root,'show',revision+':'+p],{encoding:'utf8',maxBuffer:4*1024*1024});
 const result=buildDrafts({revision,english:read('app/src/main/res/values/strings.xml'),
  french:read('app/src/main/res/values-fr/strings.xml'),
  mapping:read('app/src/main/java/com/camarodiag/gen5/knowledge/KnowledgeApplicationHelp.kt')});
 const bytes=Buffer.from(JSON.stringify(result));
 const h=await fs.open(output,'wx',0o600);
 try{await h.writeFile(bytes);await h.sync();}finally{bytes.fill(0);await h.close();}
 const store=await openPrivateIntake(env.KNOWLEDGE_INTAKE_DIR);
 await store.importFile(output,{kindHint:'documentation',origin:'authorized_generic',
  sourceRef:'https://github.com/Hellorheaven/CamaroDiag/tree/'+revision+'/app/src/main/res'});
 return {count:result.count,batches:result.batches.length,status:'awaiting_review'};
}
if(require.main===module)run(process.argv.slice(2)).then(r=>console.log(JSON.stringify(r))).catch(()=>{console.error('Application help import failed; no publication performed.');process.exitCode=1;});
module.exports={buildDrafts};
