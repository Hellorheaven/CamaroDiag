"use strict";
// Only called by the trusted local file-operation host. Detached aggregate
// evidence never includes a file name, path, local hash, raw bytes or offsets.
const fail=()=>{throw Error('invalid_asset_report');};
const {analyzeComparison,explainComparisonInsights}=require('./asset-comparison-insights.cjs');
function sources(rows){
 const out=new Map();for(const s of rows){if(typeof s?.id!=='string')fail();if(!out.has(s.id))out.set(s.id,{id:s.id,url:s.url??null,locator:s.locator??null});}
 return [...out.values()].slice(0,64);
}
const int=x=>Number.isSafeInteger(x)&&x>=0;
function identificationEvidence(report){
 if(report?.schema!=='camarodiag-local-asset-identification-v1'||report.executionAuthorized!==false||
   ![report.localSizeBytes,report.matchedReferenceCount,report.exactScopeSameSizeObjects,report.exactScopeOtherSizeObjects].every(int)||!Array.isArray(report.matches)||report.matches.length>30)fail();
 const leads=report.comparisonCandidates??[],leadCount=report.comparisonCandidateCount??0;
 if(!Array.isArray(leads)||leads.length>12||!int(leadCount)||leadCount<leads.length||report.matchedReferenceCount&&(leadCount||leads.length)||leads.some(x=>x.scopeStatus!=='match'||!['firmware','calibration'].includes(x.kind)||typeof x.sameSize!=='boolean'||!int(x.referenceSizeBytes)||x.sameSize!==(x.referenceSizeBytes===report.localSizeBytes)||x.referenceBytesCompared!==false||x.compatibilityConfirmed!==false||x.executionAuthorized!==false))fail();
 const counts={match:0,unknown:0,other:0};
 for(const m of report.matches){if(!Object.hasOwn(counts,m.scopeStatus))fail();counts[m.scopeStatus]++;}
 return {kind:'identification',localSizeBytes:report.localSizeBytes,matchedReferenceCount:report.matchedReferenceCount,
  displayedReferenceCount:report.matches.length,scopeCounts:counts,sameSizeObjects:report.exactScopeSameSizeObjects,
  otherSizeObjects:report.exactScopeOtherSizeObjects,comparisonCandidateCount:leadCount,displayedComparisonCandidates:leads.length,sameSizeComparisonCandidates:leads.filter(x=>x.sameSize).length,sources:sources(report.matches.flatMap(m=>m.sources)),executionAuthorized:false};
}
function tableEvidence(t){
 if(t===undefined)return {status:'no_reviewed_pair',tables:[]};
 if(t?.executionAuthorized!==false||!['no_reviewed_pair','unknown_candidate','ambiguous_candidate','reviewed_pair'].includes(t.status)||!Array.isArray(t.tables)||t.tables.length>128||t.status!=='reviewed_pair'&&t.tables.length)fail();
 const field=f=>{
  if(f===null)return null;
  if(typeof f?.unit!=='string'||f.unit.length>32||!int(f.count)||!int(f.changedCount)||f.changedCount>f.count||![f.referenceMin,f.referenceMax,f.candidateMin,f.candidateMax,f.minDelta,f.maxDelta].every(Number.isFinite)||f.referenceMin>f.referenceMax||f.candidateMin>f.candidateMax||f.minDelta>f.maxDelta)fail();
  return {unit:f.unit,count:f.count,changedCount:f.changedCount,referenceMin:f.referenceMin,referenceMax:f.referenceMax,candidateMin:f.candidateMin,candidateMax:f.candidateMax,minDelta:f.minDelta,maxDelta:f.maxDelta};
 };
 const tables=t.tables.map(row=>{
  if(!['aligned','axes_unaligned','invalid_numeric_data'].includes(row.status)||typeof row.name?.fr!=='string'||typeof row.name?.en!=='string'||row.name.fr.length>100||row.name.en.length>100||!int(row.rows)||!int(row.columns)||row.rows<1||row.columns<1||row.rows>256||row.columns>256||row.rows*row.columns>4096)fail();
  const values=field(row.values),xAxis=field(row.xAxis),yAxis=field(row.yAxis);
  if((row.status==='aligned')!==(values!==null)||values&&values.count!==row.rows*row.columns||xAxis&&xAxis.count!==row.columns||yAxis&&yAxis.count!==row.rows)fail();
  return {name:{fr:row.name.fr,en:row.name.en},rows:row.rows,columns:row.columns,status:row.status,values,xAxis,yAxis};
 });
 return {status:t.status,tables};
}
function comparisonEvidence(report){
 const d=report?.data,r=report?.referenceRegions,m=report?.metadata;
 if(m?.executionAuthorized!==false||d?.executionAuthorized!==false||r?.executionAuthorized!==false||
   ![d.referenceSize,d.observedSize,d.changedBytes,d.changedRanges,d.comparedBytes].every(int)||
   !['no_reviewed_layout','different_length','reference_regions_only'].includes(r.status)||!Array.isArray(r.regions)||r.regions.length>5)fail();
 const regions=r.regions.map(x=>{
  if(!['program','calibration','metadata','padding','other'].includes(x.kind)||![x.regionCount,x.comparedBytes,x.changedBytes].every(int)||x.changedBytes>x.comparedBytes)fail();
  return {kind:x.kind,regionCount:x.regionCount,comparedBytes:x.comparedBytes,changedBytes:x.changedBytes};
 });
 if(r.status==='reference_regions_only'&&(!int(r.unclassifiedComparedBytes)||!int(r.unclassifiedChangedBytes)||
  r.unclassifiedChangedBytes>r.unclassifiedComparedBytes||regions.reduce((a,x)=>a+x.comparedBytes,0)+r.unclassifiedComparedBytes!==d.comparedBytes||
  regions.reduce((a,x)=>a+x.changedBytes,0)+r.unclassifiedChangedBytes!==d.changedBytes))fail();
 if(r.status!=='reference_regions_only'&&(regions.length||r.unclassifiedComparedBytes!==null||r.unclassifiedChangedBytes!==null))fail();
 if(d.comparedBytes!==Math.min(d.referenceSize,d.observedSize)||typeof d.identical!=='boolean')fail();
 const evidence={kind:'comparison',referenceSize:d.referenceSize,localSizeBytes:d.observedSize,changedBytes:d.changedBytes,
  changedRanges:d.changedRanges,identical:d.identical===true,regionStatus:r.status,regions,
  unclassifiedChangedBytes:r.unclassifiedChangedBytes,unclassifiedComparedBytes:r.unclassifiedComparedBytes,
  tables:tableEvidence(report.tableComparison),sources:sources(m.sourceReferences??[]),executionAuthorized:false};
 analyzeComparison(evidence);return evidence;
}
function explainAssetEvidence(evidence,language){
 if(!['fr','en'].includes(language)||evidence?.executionAuthorized!==false)fail();
 const fr=language==='fr',tr=(f,e)=>fr?f:e,lines=[];
 if(evidence.kind==='identification'){
  lines.push(evidence.matchedReferenceCount?tr('Empreinte générique indexée ; aucune comparaison distante effectuée.','Indexed generic digest; no remote byte comparison performed.'):
   tr('Fichier absent de cet index ; cela ne prouve pas une modification.','File absent from this index; this does not prove modification.'));
  lines.push(tr('Références : ','References: ')+evidence.matchedReferenceCount+' ('+evidence.displayedReferenceCount+tr(' affichées)',' displayed)'));
  lines.push(tr('Périmètre exact / incomplet / autre : ','Exact / incomplete / other scope: ')+Object.values(evidence.scopeCounts).join(' / '));
  if(evidence.comparisonCandidateCount)lines.push(tr('Références binaires à comparer, sans mesure de similitude : ','Binary references to compare, without similarity measurement: ')+evidence.displayedComparisonCandidates+' / '+evidence.comparisonCandidateCount+' · '+tr('de même taille parmi les références affichées : ','same size among displayed references: ')+evidence.sameSizeComparisonCandidates);
  lines.push(tr('Une taille commune ne prouve pas une similitude.','A common size does not establish similarity.'));
 }else if(evidence.kind==='comparison'){
  const insights=analyzeComparison(evidence);
  lines.push(evidence.identical?tr('Les fichiers comparés sont identiques octet par octet.','Compared files are byte-for-byte identical.'):
   tr('Les fichiers comparés sont différents.','Compared files differ.'));
  lines.push(tr('Octets différents dans la partie commune : ','Different bytes in common length: ')+evidence.changedBytes+' · '+tr('plages : ','ranges: ')+evidence.changedRanges);
  if(evidence.regionStatus==='reference_regions_only'){
   for(const r of evidence.regions)lines.push(r.kind+': '+r.changedBytes+' / '+r.comparedBytes+' B');
   lines.push(tr('Octets différents non classifiés : ','Unclassified changed bytes: ')+evidence.unclassifiedChangedBytes);
   lines.push(tr('Les zones décrivent uniquement la référence, pas le fichier local.','Regions describe the reference only, not the local file.'));
  }else if(evidence.regionStatus==='different_length')lines.push(tr('Longueurs différentes : attribution aux zones refusée.','Different lengths: region attribution unavailable.'));
  else lines.push(tr('Aucune définition de zones vérifiée : pas de classification par zones.','No reviewed region layout: no region classification.'));
  lines.push(...explainComparisonInsights(insights,language));
  const t=evidence.tables;
  if(t.status==='reviewed_pair'){
   lines.push(tr('Tables documentées alignées : ','Aligned reviewed tables: ')+t.tables.filter(x=>x.status==='aligned').length+' / '+t.tables.length);
   for(const row of t.tables.slice(0,8)){
    const fields=[['X',row.xAxis],['Y',row.yAxis],[tr('valeurs','values'),row.values]].filter(x=>x[1]!==null);
    const summary=fields.map(([name,f])=>name+' '+f.changedCount+'/'+f.count+' Δ['+Number(f.minDelta.toPrecision(6))+'; '+Number(f.maxDelta.toPrecision(6))+'] '+f.unit).join(' · ');
    lines.push(row.name[language]+': '+(row.status==='aligned'?summary:row.status==='axes_unaligned'?tr('axes différents ou incomplets','different or incomplete axes')+(summary?' · '+summary:''):tr('données numériques invalides','invalid numeric data')));
   }
   if(t.tables.length>8)lines.push(tr('Autres tables dans le rapport local complet.','Other tables in the full local report.'));
  }else if(t.status==='unknown_candidate')lines.push(tr('Fichier local absent des paires vérifiées : tables non interprétées.','Local file absent from reviewed pairs: no table interpretation.'));
  else if(t.status==='ambiguous_candidate')lines.push(tr('Paires ambiguës : tables non interprétées.','Ambiguous pairs: no table interpretation.'));
  else lines.push(tr('Aucune paire de tables vérifiée.','No reviewed table pair.'));
 }else fail();
 lines.push(tr('Origine physique, activation E85, stratégie moteur, checksums ECU et compatibilité non établis.','Physical origin, E85 activation, engine strategy, ECU checksums and compatibility are unverified.'));
 return {message:lines.join('\n'),sources:evidence.sources,executionAuthorized:false,publicationAuthorized:false,vehicleVerified:false};
}
module.exports={identificationEvidence,comparisonEvidence,explainAssetEvidence};
