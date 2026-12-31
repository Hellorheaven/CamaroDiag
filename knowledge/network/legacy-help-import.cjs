"use strict";
// Local trusted maintainer only. No secret, network, automatic review or
// publication. Reuse existing private intake and documentary patch format.
const fs=require('node:fs/promises'),path=require('node:path');
const {openPrivateIntake,readFile}=require('./private-research-intake.cjs');
const {digest}=require('./publication-engine.cjs');
const {normalize}=require('./diagnostic-standard.cjs');
const MAX=8*1024*1024;
const DTC=/^[PBCU][0-3][0-9A-F]{3}$/;
const HEX=/^[a-f0-9]{40}$/;
const RPO=/^(LLT|LFX|LS3|L99|LSA|LS7|LTG|LGX|LT1|LT4)$/;
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
const fail=()=>{throw Error('invalid_legacy_help_export');};
const safe=(s,max=4096,empty=false)=>typeof s==='string'&&(empty||s.trim().length>0)&&s.length<=max&&!/[\p{C}\p{Zl}\p{Zp}]/u.test(s);
function text(x,empty=false){if(!exact(x,['fr','en'])||!['fr','en'].every(l=>safe(x[l],4096,empty)))fail();return x;}
function lines(x){if(!exact(x,['fr','en'])||!['fr','en'].every(l=>Array.isArray(x[l])&&x[l].length<=64&&x[l].every(s=>safe(s,512))))fail();return x;}
function scope(x){
 if(!exact(x,['make','model','engine','year_from','year_to','module'])||x.make!=='Chevrolet'||x.model!=='Camaro'||
    !RPO.test(x.engine)||!Number.isInteger(x.year_from)||x.year_from<2010||x.year_from>2024||
    x.year_to!==x.year_from||x.module!=='ECM')fail();
 return x;
}
function buildDrafts(input){
 if(!exact(input,['schema','source_revision','review_status','publication_authorized','counts','records'])||
    input.schema!=='camarodiag-legacy-help-candidates-v1'||!HEX.test(input.source_revision)||
    input.review_status!=='awaiting_review'||input.publication_authorized!==false||
    !Array.isArray(input.records)||input.records.length<1||input.records.length>10000)fail();
 const revision=input.source_revision,seen=new Set(),counts={},sources=new Map(),entries=[];
 const root='https://github.com/Hellorheaven/CamaroDiag/blob/'+revision+'/core/src/main/java/com/camarodiag/gen5/domain/model/';
 const limits={fr:'Fiche embarquée à relire : vérifier la source, le périmètre et les mesures. Aucun ordre ECU ni panne confirmée.',
  en:'Embedded guidance pending review: verify source, scope and measurements. No ECU command or confirmed fault.'};
 const source=(file,label)=>{
  // A single immutable documentary source per file and label. The code
  // and page remain on each reference; never allocate a source per engine/year.
  const raw={publisher:'CamaroDiag',title:label,url:root+file,verification:'unreviewed_candidate'};
  const id='legacy-help.source.'+digest(raw);
  sources.set(id,{id,...raw});return id;
 };
 for(const row of input.records){
  const k=row?.kind,code=row?.code;
  if(!DTC.test(code??'')||!['generic','explanation','applicability','monitor'].includes(k))fail();
  const keys=['kind','code',...(k==='generic'?[]:['scope'])];
  const fields=k==='explanation'?['meaning','severity','causes','checks','applicability']:
    k==='monitor'?['source_label','source_page','component','strategy','malfunction_criteria','enable_conditions','failure_criteria','mil_classification']:['meaning'];
  if(!exact(row,[...keys,...fields]))fail();
  const s=k==='generic'?{unverified_scope:'true'}:scope(row.scope);
  const id='legacy-help.'+(k==='generic'?'generic':s.engine.toLowerCase()+'.'+s.year_from)+'.'+code.toLowerCase()+'.'+k;
  if(seen.has(id))fail();seen.add(id);counts[k]=(counts[k]??0)+1;
  let summary,details={...limits},ref,locator=code;
  if(k==='explanation'){
   const m=text(row.meaning),severity=text(row.severity),causes=lines(row.causes),checks=lines(row.checks),app=text(row.applicability,true);
   // Match the embedded assistant's descriptive excerpt shape. The local
   // model rejects control characters before inference; ordered checks stay
   // in the separate documentary fields, never in the model excerpt.
   summary={fr:[m.fr,'Gravité : '+severity.fr,'Causes possibles : '+causes.fr.join(' ; ')].join(' '),
    en:[m.en,'Severity: '+severity.en,'Possible causes: '+causes.en.join(' ; ')].join(' ')};
   details={fr:[limits.fr,app.fr,'Contrôles documentés : '+checks.fr.join(' ; ')].filter(Boolean).join('\n'),
    en:[limits.en,app.en,'Documented checks: '+checks.en.join(' ; ')].filter(Boolean).join('\n')};
   ref=source('CamaroDtcCatalog.kt','Embedded vehicle DTC catalogue / dispatch',code);
  }else if(k==='monitor'){
   const fields=['component','strategy','malfunction_criteria','enable_conditions','failure_criteria'];
   if(!safe(row.source_label,100)||!Number.isInteger(row.source_page)||row.source_page<1||!safe(row.mil_classification,512))fail();
   for(const f of fields)text(row[f]);
   summary=Object.fromEntries(['fr','en'].map(l=>[l,fields.map(f=>row[f][l]).concat(row.mil_classification).join('\n')]));
   locator=row.source_label+' p. '+row.source_page+' / '+code;
   ref=source('GmLltMonitorCatalog.kt','GM '+row.source_label+' (embedded monitor dispatch; verify original document)',locator);
  }else{
   summary=text(row.meaning);
   ref=source(k==='generic'?'DtcCatalogRegistry.kt':'CamaroDtcCatalog.kt',
    k==='generic'?'Embedded generic DTC definitions':'Embedded architecture applicability warnings',code);
  }
  // Client parser accepts at most 4096 characters per bilingual field.
  // Never silently truncate; an oversized row requires split/review.
  for(const l of ['fr','en'])if(summary[l].length>4096||details[l].length>4096)fail();
  const record={id,topic:'dtc:'+code,scope:s,keywords:[code],summary,limitations:details,
   references:[{source_id:ref,locator}],evidence_status:'unreviewed_candidate',
   verification:'unreviewed_candidate',vehicle_verified:false,execution_authorized:false};
  if(k==='explanation')record.documented_checks=structuredClone(row.checks);
  normalize(record,sources);
  entries.push({expectedDigest:null,record});
 }
 if(digest(counts)!==digest(input.counts))fail();
 entries.sort((a,b)=>a.record.id.localeCompare(b.record.id,'en'));
 // Small, independently reviewable patches; repeated exact sources are safe
 // for the existing idempotent CAS publisher after approval.
 const batches=[];
 for(let i=0;i<entries.length;i+=100){
  const rows=entries.slice(i,i+100),ids=new Set(rows.flatMap(e=>e.record.references.map(x=>x.source_id)));
  batches.push({kind:'documentary',entries:rows,sources:[...ids].sort().map(id=>({expectedDigest:null,record:sources.get(id)}))});
 }
 return {schema:'camarodiag-legacy-help-review-v1',sourceRevision:revision,counts,batches,
  independentReviewRequired:true,publicationAuthorized:false,executionAuthorized:false};
}
async function run([input,output],env=process.env){
 if(!input||!output||!path.isAbsolute(input)||!path.isAbsolute(output)||input===output)fail();
 const root=await fs.realpath(path.dirname(output)),stat=await fs.lstat(root);
 if(root!==path.dirname(output)||!stat.isDirectory()||(stat.mode&0o077)!==0)fail();
 for(let d=root;;d=path.dirname(d)){
  if(await fs.lstat(path.join(d,'.git')).catch(e=>{if(e.code==='ENOENT')return null;throw e;}))fail();
  if(d===path.dirname(d))break;
 }
 const bytes=await readFile(input,MAX,{privateOnly:true});
 try{
  const result=buildDrafts(JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes)));
  const store=await openPrivateIntake(env.KNOWLEDGE_INTAKE_DIR);
  const intake=await store.importFile(input,{kindHint:'dtc',origin:'authorized_generic',
   sourceRef:'https://github.com/Hellorheaven/CamaroDiag/tree/'+result.sourceRevision+'/core/src/main/java/com/camarodiag/gen5/domain/model'});
  const data=Buffer.from(JSON.stringify({...result,intake}));
  const h=await fs.open(output,'wx',0o600);
  try{await h.writeFile(data);await h.sync();}finally{data.fill(0);await h.close();}
  return {counts:result.counts,batches:result.batches.length,status:'awaiting_review'};
 }finally{bytes.fill(0);}
}
if(require.main===module)run(process.argv.slice(2)).then(r=>console.log(JSON.stringify(r))).catch(()=>{console.error('Legacy help import failed; no publication performed.');process.exitCode=1;});
module.exports={buildDrafts,run};
