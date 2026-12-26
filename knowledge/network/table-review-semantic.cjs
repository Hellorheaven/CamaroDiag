"use strict";
// Local model advisory only. Signed generic documentary excerpts are selected
// by shared source and exact documented variant. No raw image or user context.
const {digest}=require('./ecu-reference.cjs');
const {makePair}=require('./ecu-table-comparison.cjs');
const {isDeepStrictEqual}=require('node:util');
const MAX_TABLES=12,MAX_RECORDS=3,MAX_EXCERPT=640;
const {SCHEMA:DIAGNOSTIC_SCHEMA}=require('./diagnostic-standard.cjs');
const fail=()=>{throw Error('invalid_documentary_advisory');};
const sensitive=/\b[A-HJ-NPR-Z0-9]{17}\b|@|https?:\/\/|[\p{C}\p{Zl}\p{Zp}]|\b[0-9]{6,}\b|\b[0-9a-f]{24,}\b/iu;
const operational=/\b(?:flash|flasher|reprogram|reprogrammer|bypass|contourner|erase|effacer|write|ecrire|activer|activate|desactiver|deactivate|disable|neutraliser)\b|\b0x[0-9a-f]+\b|\b(?:[0-9a-f]{2} ){3,}[0-9a-f]{2}\b/i;
const normalized=s=>s.normalize('NFD').replace(/\p{M}/gu,'').toLowerCase();
const GENERIC=new Set(['synthetic','fixture','fictif','fictive','table','label','cartographie','calibration','valeur','valeurs','value','values','engine','moteur','unit','unite','units','unites','description']);
const tokens=s=>[...new Set(normalized(s).split(/[^a-z0-9]+/).filter(t=>t.length>=4&&!GENERIC.has(t)))];
const safe=(s,max)=>typeof s==='string'&&s.trim().length>0&&s.length<=max&&!sensitive.test(s)&&!operational.test(normalized(s));
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
function prepareSemanticPacket(corpus,dossier){
 if(dossier?.schema!=='camarodiag-documentary-dossier-v1'||dossier.publicationAuthorized!==false||
    dossier.executionAuthorized!==false||dossier.documentaryDefinitionsVerified!==false||dossier.independentReviewRequired!==true)fail();
 const proposal=dossier.proposal;
 if(!proposal)return {packet:{schema:'camarodiag-documentary-advisory-v1',tables:[]},mapping:[],eligibleCount:0,skippedCount:0};
 if(dossier.status!=='documentary_review_required')fail();
 const pair=makePair(proposal.input,corpus);
 if(pair.id!==proposal.pairId||!Array.isArray(proposal.evidence)||proposal.evidence.length>128||
    !Array.isArray(dossier.numericPreflight?.rows))fail();
 const passed=new Set(dossier.numericPreflight.rows.filter(r=>r.passed===true).map(r=>r.tableId));
 const ids=proposal.evidence.map(e=>e.tableId);
 if(new Set(ids).size!==ids.length||ids.some(id=>!passed.has(id)||!pair.tables.some(t=>t.id===id)))fail();
 const refs=new Map((corpus.ecu_references??[]).map(r=>[r.id,r]));
 const bindings=new Map((corpus.ecu_asset_bindings??[]).map(b=>[b.id,b]));
 const pairIndex=new Map((corpus.ecu_table_pairs??[]).map(p=>[p.id,p]));
 const pairsByBindings=new Map((corpus.ecu_table_pairs??[]).map(p=>[p.referenceBindingId+'\0'+p.candidateBindingId,p]));
 const scopeCache=new Map();
 function scopesFor(bindingId,sourceId){
  const key=JSON.stringify([bindingId,sourceId]);
  if(!scopeCache.has(key)){
   const result=new Map(),binding=bindings.get(bindingId);
   if(!binding)fail();
   for(const id of binding.referenceIds){
    const r=refs.get(id);
    if(!r?.controller.hardwarePartNumber||!r.software.osId||!r.sourceIds.includes(sourceId))continue;
    for(const variant of r.variantIds){
     const scope=JSON.stringify([r.controller.manufacturer,r.controller.family,r.controller.module,r.controller.hardwarePartNumber,r.software.osId,variant]);
     result.set(scope,variant);
    }
   }
   scopeCache.set(key,result);
  }
  return scopeCache.get(key);
 }
 function uniquePath(x,y,id){
  const forward=pairsByBindings.get(x+'\0'+y),reverse=pairsByBindings.get(y+'\0'+x);
  if(forward&&reverse||!(forward??reverse)|| (forward??reverse).id!==id||!pairIndex.has(id))fail();
  return forward??reverse;
 }
 const sourceScopes=new Map(),scopesByTable=new Map(),proposedTables=new Map(pair.tables.map(t=>[t.id,t]));
 const swap=f=>f===null?null:{unit:f.unit,reference:f.candidate,candidate:f.reference};
 function orientedTable(p,first,id){
  const t=p.tables.find(t=>t.id===id);
  if(!t)fail();
  return p.referenceBindingId===first?t:{...t,values:swap(t.values),xAxis:swap(t.xAxis),yAxis:swap(t.yAxis)};
 }
 function agrees(t,l,r){
  if(t.rows!==l.rows||t.rows!==r.rows||t.columns!==l.columns||t.columns!==r.columns||
     !isDeepStrictEqual(t.name,l.name)||!isDeepStrictEqual(t.name,r.name))return false;
  return ['values','xAxis','yAxis'].every(k=>{
   const a=l[k],b=r[k],v=t[k];
   if(!a||!b||!v)return a===null&&b===null&&v===null;
   return a.unit===b.unit&&a.unit===v.unit&&isDeepStrictEqual(a.candidate,b.reference)&&
    isDeepStrictEqual(a.reference,v.reference)&&isDeepStrictEqual(b.candidate,v.candidate);
  });
 }
 for(const e of proposal.evidence){
  if(!Array.isArray(e.witnesses)||!e.witnesses.length||e.witnesses.length>32)fail();
  const tableScopes=new Map(),seenVia=new Set();
  const endpointObjects=new Set([bindings.get(pair.referenceBindingId)?.objectId,bindings.get(pair.candidateBindingId)?.objectId]);
  const seenObjects=new Set();
  for(const w of e.witnesses){
   if(!exact(w,['viaBindingId','leftPairId','rightPairId','sourceIds'])||seenVia.has(w.viaBindingId)||
      w.viaBindingId===pair.referenceBindingId||w.viaBindingId===pair.candidateBindingId||
      !Array.isArray(w.sourceIds)||!w.sourceIds.length||w.sourceIds.length>8||new Set(w.sourceIds).size!==w.sourceIds.length)fail();
   const objectId=bindings.get(w.viaBindingId)?.objectId;
   if(!objectId||endpointObjects.has(objectId)||seenObjects.has(objectId))fail();
   seenObjects.add(objectId);
   seenVia.add(w.viaBindingId);
   const p=uniquePath(pair.referenceBindingId,w.viaBindingId,w.leftPairId),q=uniquePath(w.viaBindingId,pair.candidateBindingId,w.rightPairId);
   if(!agrees(proposedTables.get(e.tableId),orientedTable(p,pair.referenceBindingId,e.tableId),orientedTable(q,w.viaBindingId,e.tableId)))fail();
   for(const s of w.sourceIds){
    if(!pair.sourceIds.includes(s)||!p.sourceIds.includes(s)||!q.sourceIds.includes(s))fail();
    const a=scopesFor(pair.referenceBindingId,s),b=scopesFor(pair.candidateBindingId,s),via=scopesFor(w.viaBindingId,s);
    const valid=[...via].filter(([key])=>a.has(key)&&b.has(key)).map(([,variant])=>variant);
    if(!valid.length)fail();
    const perTable=tableScopes.get(s)??new Set(),all=sourceScopes.get(s)??new Set();
    for(const v of valid){perTable.add(v);all.add(v);}
    tableScopes.set(s,perTable);sourceScopes.set(s,all);
   }
  }
  scopesByTable.set(e.tableId,tableScopes);
 }
 const sourceIndex=new Map((corpus.sources??[]).map(s=>[s.id,s]));
 const entries=[];
 // The signed corpus is trusted for provenance, not for prompt instructions.
 for(const row of corpus.entries??[]){
  const d=row.diagnostic_v2;
  if(row.execution_authorized!==false||d?.schema!==DIAGNOSTIC_SCHEMA||d.record_id!==row.id||
     d?.evidence?.execution_authorized!==false||!d.diagnostic||
     d.diagnostic.safety_critical===true||d.applicability?.requires_individual_verification!==false||
     d.diagnostic.primary_dtc||d.diagnostic.condition?.codes?.length||d.diagnostic.related_dtcs?.length||
     d.diagnostic.symptom_bytes?.length||d.diagnostic.protocol_status)continue;
  const variants=(d.applicability.variants??[]).filter(v=>v.scope_status==='documented_scope'&&v.make&&v.model&&
    Number.isInteger(v.model_year?.from)&&Number.isInteger(v.model_year?.to)).map(v=>'variant.'+digest(v));
  // A signed index entry is not itself a reviewed document. Require explicit
  // review metadata and a useful source locator, not an indexed excerpt.
  const sources=(d.evidence.references??[]).filter(r=>{
   const source=sourceIndex.get(r.source_id);
   return source?.verification==='document_reviewed'&&r.verification==='document_reviewed'&&
    typeof r.locator==='string'&&r.locator.trim()!==''&&r.locator!=='—';
  }).map(r=>r.source_id).filter(s=>sourceScopes.has(s)&&variants.some(v=>sourceScopes.get(s).has(v)));
  if(!sources.length)continue;
  const raw=d.content?.original_text;
  if(typeof raw!=='string'||raw.length>2500)continue;
  const excerpt=raw.replace(/\s+/g,' ').trim();
  if(!safe(excerpt,2500)||!safe(excerpt.slice(0,MAX_EXCERPT),MAX_EXCERPT))continue;
  entries.push({recordId:row.id,sources:[...new Set(sources)].sort(),variants,excerpt:excerpt.slice(0,MAX_EXCERPT),
   words:new Set(tokens(excerpt.slice(0,MAX_EXCERPT)))});
 }
 const mapping=[],tables=[];
 let eligibleCount=0;
 for(const table of pair.tables.filter(t=>ids.includes(t.id))){
  if(!safe(table.name.fr,100)||!safe(table.name.en,100)||!safe(table.values.unit,32))continue;
  const words=tokens(table.name.fr+' '+table.name.en);
  if(!words.length)continue;
  const tableScopes=scopesByTable.get(table.id);
  const matches=entries.map(e=>({e,sourceIds:e.sources.filter(s=>tableScopes.has(s)&&e.variants.some(v=>tableScopes.get(s).has(v))),score:words.filter(w=>e.words.has(w)).length})).filter(x=>x.score>0&&x.sourceIds.length)
   .sort((a,b)=>b.score-a.score||(a.e.recordId<b.e.recordId?-1:1)).slice(0,MAX_RECORDS);
  if(!matches.length)continue;
  eligibleCount++;
  if(tables.length>=MAX_TABLES)continue;
  const token='T'+(tables.length+1);
  const rows=matches.map(({e,sourceIds},i)=>({token:'E'+(i+1),recordId:e.recordId,sourceIds,excerpt:e.excerpt}));
  mapping.push({token,tableId:table.id,rows});
  tables.push({token,label:{fr:table.name.fr,en:table.name.en},unit:table.values.unit,
   excerpts:rows.map(({token,excerpt})=>({token,text:excerpt}))});
 }
 return {packet:{schema:'camarodiag-documentary-advisory-v1',tables},mapping,eligibleCount,skippedCount:ids.length-tables.length};
}
// Validate the minimized packet again at the actual model boundary.
function validateSemanticPacket(packet){
 if(!exact(packet,['schema','tables'])||packet.schema!=='camarodiag-documentary-advisory-v1'||
    !Array.isArray(packet.tables)||packet.tables.length<1||packet.tables.length>MAX_TABLES)fail();
 for(const [i,t] of packet.tables.entries()){
  if(!exact(t,['token','label','unit','excerpts'])||t.token!=='T'+(i+1)||
     !exact(t.label,['fr','en'])||!safe(t.label.fr,100)||!safe(t.label.en,100)||!safe(t.unit,32)||
     !Array.isArray(t.excerpts)||!t.excerpts.length||t.excerpts.length>MAX_RECORDS)fail();
  for(const [j,e] of t.excerpts.entries()){
   if(!exact(e,['token','text'])||e.token!=='E'+(j+1)||!safe(e.text,MAX_EXCERPT))fail();
  }
 }
 return structuredClone(packet);
}
function interpretSemanticSelection(selection,prepared){
 if(!exact(selection,['tables'])||!Array.isArray(selection.tables)||selection.tables.length!==prepared.mapping.length)fail();
 const seen=new Set(),byToken=new Map(prepared.mapping.map(r=>[r.token,r]));
 const rows=selection.tables.map(x=>{
  if(!exact(x,['token','status','references'])||seen.has(x.token)||!byToken.has(x.token)||
     !['possible_support','possible_conflict','insufficient_evidence'].includes(x.status)||
     !Array.isArray(x.references)||x.references.length>MAX_RECORDS||new Set(x.references).size!==x.references.length||
     (x.status!=='insufficient_evidence'&&!x.references.length))fail();
  seen.add(x.token);
  const map=byToken.get(x.token),refs=new Map(map.rows.map(r=>[r.token,r]));
  if(x.references.some(t=>!refs.has(t)))fail();
  return {tableId:map.tableId,status:x.status,references:x.references.map(t=>{
   const r=refs.get(t);return {recordId:r.recordId,sourceIds:r.sourceIds.slice()};
  })};
 });
 return {schema:'camarodiag-documentary-semantic-advisory-v1',status:'unverified_model_advice',rows,
  eligibleCount:prepared.eligibleCount,skippedCount:prepared.skippedCount,
  independentReviewRequired:true,documentaryDefinitionsVerified:false,executionAuthorized:false,publicationAuthorized:false};
}
async function annotateDossier(corpus,dossier,advisor,{signal}={}){
 signal?.throwIfAborted();
 const prepared=prepareSemanticPacket(corpus,dossier);
 const base={schema:'camarodiag-documentary-semantic-advisory-v1',eligibleCount:prepared.eligibleCount,skippedCount:prepared.skippedCount,
  independentReviewRequired:true,documentaryDefinitionsVerified:false,executionAuthorized:false,publicationAuthorized:false};
 let semanticAdvisory={...base,status:'no_eligible_evidence',rows:[]};
 if(prepared.mapping.length){
  try{
   if(typeof advisor?.select==='function'){
    const selection=await advisor.select(validateSemanticPacket(prepared.packet),{signal});
    signal?.throwIfAborted();
    semanticAdvisory=interpretSemanticSelection(selection,prepared);
    return {...dossier,semanticAdvisory};
   }
   const result=await advisor.advise(structuredClone(corpus),structuredClone(dossier),{signal});
   signal?.throwIfAborted();
   if(result?.schema!==base.schema||result.status!=='unverified_model_advice'||result.independentReviewRequired!==true||
      result.documentaryDefinitionsVerified!==false||result.executionAuthorized!==false||result.publicationAuthorized!==false||
      !Array.isArray(result.rows)||result.rows.length!==prepared.mapping.length)fail();
   // Rebuild using the known token map. Even an injected trusted adapter
   // cannot add references or arbitrary text to the delivered dossier.
   const selection={tables:result.rows.map(row=>{
    const mapping=prepared.mapping.find(t=>t.tableId===row.tableId);
    if(!mapping||!Array.isArray(row.references))fail();
    const references=row.references.map(r=>{
     const match=mapping.rows.find(x=>x.recordId===r.recordId&&JSON.stringify(x.sourceIds)===JSON.stringify(r.sourceIds));
     if(!match)fail();return match.token;
    });
    return {token:mapping.token,status:row.status,references};
   })};
   semanticAdvisory=interpretSemanticSelection(selection,prepared);
  }catch(e){signal?.throwIfAborted();semanticAdvisory={...base,status:'model_unavailable',rows:[]};}
 }
 return {...dossier,semanticAdvisory};
}
module.exports={prepareSemanticPacket,validateSemanticPacket,interpretSemanticSelection,annotateDossier};
