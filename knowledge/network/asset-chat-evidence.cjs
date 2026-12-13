"use strict";
// Only called by the trusted local file-operation host. Detached aggregate
// evidence never includes a file name, path, local hash, raw bytes or offsets.
const fail=()=>{throw Error('invalid_asset_report');};
const {analyzeComparison,explainComparisonInsights}=require('./asset-comparison-insights.cjs');
const {validateCohortReport}=require('./calibration-cohort.cjs');
function cohortEvidence(report){
 return {kind:'calibration_cohort',report:validateCohortReport(report),sources:[],executionAuthorized:false};
}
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
const identityStatuses=['same_position_unique','relocated_unique','ambiguous','not_found','insufficient_pattern','scan_budget','search_incomplete'];
function tableIdentityEvidence(report,referenceSize,localSize){
 if(report?.schema!=='camarodiag-local-table-identity-v1'||!['tableDefinitionsVerified','compatibilityConfirmed','executionAuthorized','publicationAuthorized'].every(k=>report[k]===false)||
   !int(report.definitionCount)||report.definitionCount>1280000||!Array.isArray(report.rows)||report.rows.length!==Math.min(report.definitionCount,64)||
   report.reportedCount!==report.rows.length||report.truncated!==(report.definitionCount>report.rows.length||report.rows.some(r=>['scan_budget','search_incomplete'].includes(r?.status)||['scan_budget','search_incomplete'].includes(r?.axisHint?.status)||['scan_budget','search_incomplete'].includes(r?.valuesHint?.status))))fail();
 const rows=report.rows.map(r=>{
  if(!identityStatuses.includes(r?.status)||!int(r.rows)||!int(r.columns)||r.rows<1||r.columns<1||r.rows>256||r.columns>256||r.rows*r.columns>4096||
     typeof r.name?.fr!=='string'||typeof r.name?.en!=='string'||!r.name.fr.length||!r.name.en.length||r.name.fr.length>100||r.name.en.length>100)fail();
  const row={name:{fr:r.name.fr,en:r.name.en},rows:r.rows,columns:r.columns,status:r.status};
  if(r.axisHint!==undefined){
   const h=r.axisHint;
   if(!['not_found','insufficient_pattern'].includes(r.status)||r.rows*r.columns===1||!h||!identityStatuses.includes(h.status)||h.status==='insufficient_pattern')fail();
   if(['same_position_unique','relocated_unique'].includes(h.status)){
    if(!int(h.comparedBytes)||!int(h.changedBytes)||h.comparedBytes<r.rows*r.columns||
       ![1,2,4].includes(h.comparedBytes/(r.rows*r.columns))||h.comparedBytes+16>Math.min(referenceSize,localSize)||h.changedBytes>h.comparedBytes||r.status==='not_found'&&h.changedBytes===0)fail();
    row.axisHint={status:h.status,comparedBytes:h.comparedBytes,changedBytes:h.changedBytes};
   }else{
    if(h.comparedBytes!==undefined||h.changedBytes!==undefined)fail();
    row.axisHint={status:h.status};
   }
  }
  if(r.valuesHint!==undefined){
   const h=r.valuesHint;
   if(r.status!=='not_found'||r.axisHint&&r.axisHint.status!=='not_found'||r.rows*r.columns===1||!h||!identityStatuses.includes(h.status)||h.status==='insufficient_pattern')fail();
   if(['same_position_unique','relocated_unique'].includes(h.status)){
    const minAxes=Number(r.rows>1)+Number(r.columns>1);
    if(![h.comparedBytes,h.changedBytes,h.axisCount,h.changedFields].every(int)||h.axisCount<minAxes||h.axisCount>2||
       h.changedFields<1||h.changedFields>h.axisCount||h.changedBytes<h.changedFields||h.changedBytes>h.comparedBytes||
       h.comparedBytes<h.axisCount||h.comparedBytes>4*(r.rows+r.columns)||h.comparedBytes+Math.max(16,r.rows*r.columns)>Math.min(referenceSize,localSize))fail();
    row.valuesHint={status:h.status,comparedBytes:h.comparedBytes,changedBytes:h.changedBytes,axisCount:h.axisCount,changedFields:h.changedFields};
   }else{
    if(['comparedBytes','changedBytes','axisCount','changedFields'].some(k=>h[k]!==undefined))fail();
    row.valuesHint={status:h.status};
   }
  }
  return row;
 });
 return {schema:report.schema,definitionCount:report.definitionCount,reportedCount:rows.length,truncated:report.truncated,rows,
  tableDefinitionsVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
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
 if(report.tableIdentity!==undefined){if(evidence.tables.status!=='unknown_candidate')fail();evidence.tableIdentity=tableIdentityEvidence(report.tableIdentity,d.referenceSize,d.observedSize);}
 analyzeComparison(evidence);return evidence;
}
function candidateEvidence(report){
 if(report?.schema!=='camarodiag-local-candidate-comparison-v1'||report.compatibilityConfirmed!==false||report.executionAuthorized!==false||report.publicationAuthorized!==false||
   ![report.localSizeBytes,report.candidateCount,report.attemptedCount,report.comparedCount].every(int)||report.localSizeBytes<1||report.localSizeBytes>64*1024*1024||
   report.comparedCount>report.attemptedCount||report.attemptedCount>12||report.attemptedCount>report.candidateCount||
   !Array.isArray(report.groups)||report.groups.length!==2||!Array.isArray(report.sources)||report.sources.length>64)fail();
 const seen=new Set(),groups=[];
 for(const kind of ['firmware','calibration']){
  const g=report.groups.find(x=>x.kind===kind);
  if(!g||!Array.isArray(g.ranked)||!Array.isArray(g.unranked)||g.ranked.length+g.unranked.length>12||!int(g.closestCount))fail();
  for(const [ranked,rows] of [[true,g.ranked],[false,g.unranked]])for(const row of rows){
   if(row?.kind!==kind||typeof row.bindingId!=='string'||seen.has(row.bindingId)||!int(row.referenceSize)||row.referenceSize<1||row.referenceSize>64*1024*1024||
    row.sameSize!==(row.referenceSize===report.localSizeBytes)||!['compared','unavailable'].includes(row.status)||ranked!==(row.status==='compared'&&row.sameSize))fail();
   seen.add(row.bindingId);
   if(row.status==='compared'&&(!int(row.changedBytes)||row.commonBytes!==Math.min(report.localSizeBytes,row.referenceSize)||row.changedBytes>row.commonBytes||
     !int(row.changedRanges)||row.changedRanges>Math.min(row.changedBytes,row.commonBytes-row.changedBytes+1)||(row.changedBytes===0)!==(row.changedRanges===0)||
     row.identical!==(row.sameSize&&row.changedBytes===0)))fail();
  }
  const min=g.ranked.length?Math.min(...g.ranked.map(x=>x.changedBytes)):null;
  if(g.closestCount!==(min===null?0:g.ranked.filter(x=>x.changedBytes===min).length))fail();
  groups.push({kind,rankedCount:g.ranked.length,closestCount:g.closestCount,minimumChangedBytes:min,
   differentSizeCount:g.unranked.filter(x=>x.status==='compared').length,unavailableCount:g.unranked.filter(x=>x.status==='unavailable').length});
 }
 if(seen.size!==report.attemptedCount||groups.reduce((n,g)=>n+g.rankedCount+g.differentSizeCount,0)!==report.comparedCount)fail();
 return {kind:'candidate_comparison',localSizeBytes:report.localSizeBytes,candidateCount:report.candidateCount,attemptedCount:report.attemptedCount,
  comparedCount:report.comparedCount,groups,sources:sources(report.sources),executionAuthorized:false};
}
function corroborationLabel(s){return typeof s==='string'&&s.length>=1&&s.length<=100&&s.trim()===s&&s.normalize('NFC')===s&&!/[\p{C}\p{Zl}\p{Zp}]|@|https?:\/\/|\b[A-HJ-NPR-Z0-9]{17}\b|\b[0-9]{6,}\b/iu.test(s);}
function corroborationEvidence(report){
 if(report?.schema!=='camarodiag-local-table-corroboration-v1'||
   !['independentSourcesVerified','tableDefinitionsVerified','compatibilityConfirmed','executionAuthorized','publicationAuthorized'].every(k=>report[k]===false)||
   ![report.localSizeBytes,report.candidateCount,report.shortlistCount,report.eligibleShortlistCount,report.attemptedCount,
     report.analyzedReferenceCount,report.partialReferenceCount,report.unavailableReferenceCount].every(int)||
   report.localSizeBytes<1||report.localSizeBytes>64*1024*1024||report.shortlistCount>Math.min(12,report.candidateCount)||
   report.eligibleShortlistCount>report.shortlistCount||report.attemptedCount>Math.min(4,report.eligibleShortlistCount)||
   report.analyzedReferenceCount+report.unavailableReferenceCount!==report.attemptedCount||report.partialReferenceCount>report.analyzedReferenceCount||
   !Array.isArray(report.rows)||report.rows.length>64*report.analyzedReferenceCount)fail();
 const rows=report.rows.map(r=>{
  if(!corroborationLabel(r?.name?.fr)||!corroborationLabel(r?.name?.en)||
    ![r.rows,r.columns,r.locationCount,r.referenceCount,r.bestLocationReferenceCount].every(int)||r.rows<1||r.columns<1||r.rows>256||r.columns>256||r.rows*r.columns>4096||
    r.locationCount<1||r.locationCount>64*r.referenceCount||r.referenceCount<1||r.referenceCount>report.analyzedReferenceCount||
    r.bestLocationReferenceCount<1||r.bestLocationReferenceCount>r.referenceCount||r.locationCount*r.bestLocationReferenceCount<r.referenceCount||
    (r.locationCount===1&&r.bestLocationReferenceCount!==r.referenceCount)||typeof r.exactCorroborated!=='boolean'||r.exactCorroborated&&r.bestLocationReferenceCount<2||
    r.status!==(r.locationCount>1?'multiple_locations':r.bestLocationReferenceCount>1?'concordant':'single_reference'))fail();
  const complementaryPartial=r.complementaryPartial===undefined?false:r.complementaryPartial;
  if(typeof complementaryPartial!=='boolean'||complementaryPartial&&r.bestLocationReferenceCount<2)fail();
  const supportLevel=r.status==='multiple_locations'?'competing':r.status==='single_reference'?'isolated':
   r.exactCorroborated?'repeated_full':complementaryPartial?'complementary_partial':'concordant_geometry';
  if(r.supportLevel!==undefined&&r.supportLevel!==supportLevel)fail();
  return {name:{fr:r.name.fr,en:r.name.en},rows:r.rows,columns:r.columns,status:r.status,locationCount:r.locationCount,
   referenceCount:r.referenceCount,bestLocationReferenceCount:r.bestLocationReferenceCount,exactCorroborated:r.exactCorroborated,complementaryPartial,supportLevel};
 });
 return {kind:'table_corroboration',schema:report.schema,localSizeBytes:report.localSizeBytes,candidateCount:report.candidateCount,
  shortlistCount:report.shortlistCount,eligibleShortlistCount:report.eligibleShortlistCount,attemptedCount:report.attemptedCount,
  analyzedReferenceCount:report.analyzedReferenceCount,partialReferenceCount:report.partialReferenceCount,unavailableReferenceCount:report.unavailableReferenceCount,
  rows,sources:[],independentSourcesVerified:false,tableDefinitionsVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
}
const structureKeys=['uniformZero','uniformFF','uniformOther','lowEntropy','mediumEntropy','highEntropy','shortTail'];
const numericEncodings=['U16LE','U16BE','S16LE','S16BE'];
function numericPatternEvidence(patterns,size){
 if(patterns?.windowWords!==16||patterns.windowCount!==Math.floor(size/32)||patterns.tailBytes!==size%32||
   patterns.axisDefinitionsVerified!==false||!Array.isArray(patterns.rows)||patterns.rows.length!==4)fail();
 const rows=numericEncodings.map((encoding,i)=>{
  const row=patterns.rows[i];
  if(row?.encoding!==encoding||![row.increasing,row.decreasing,row.constantStep,row.variableStep].every(int)||
    row.increasing+row.decreasing>patterns.windowCount||row.constantStep+row.variableStep!==row.increasing+row.decreasing)fail();
  return {encoding,increasing:row.increasing,decreasing:row.decreasing,constantStep:row.constantStep,variableStep:row.variableStep};
 });
 return {windowWords:16,windowCount:patterns.windowCount,tailBytes:patterns.tailBytes,rows,axisDefinitionsVerified:false};
}
const runEncodings=['U8','S8','U16LE','U16BE','S16LE','S16BE','U32LE','U32BE','S32LE','S32BE'];
function numericRunEvidence(report,size){
 if(report?.minimumWords!==16||report.axisDefinitionsVerified!==false||!Array.isArray(report.rows)||report.rows.length!==runEncodings.length)fail();
 const rows=runEncodings.map((encoding,i)=>{
  const row=report.rows[i],width=encoding.includes('32')?4:encoding.includes('16')?2:1;
  const maxWords=Math.floor(size/width);
  // A qualifying run consumes at least 15 edges. Turning words can be shared.
  let maxRuns=0;
  for(let offset=0;offset<width;offset++)maxRuns+=Math.floor(Math.max(0,Math.floor((size-offset)/width)-1)/15);
  if(row?.encoding!==encoding||row.width!==width||row.alignments!==width||
    ![row.increasing,row.decreasing,row.constantStep,row.variableStep,row.longestWords].every(int)||
    row.increasing+row.decreasing>maxRuns||row.constantStep+row.variableStep!==row.increasing+row.decreasing||
    row.longestWords>maxWords||(row.increasing+row.decreasing===0?row.longestWords!==0:row.longestWords<16))fail();
  return {encoding,width,alignments:width,increasing:row.increasing,decreasing:row.decreasing,
    constantStep:row.constantStep,variableStep:row.variableStep,longestWords:row.longestWords};
 });
 return {minimumWords:16,rows,axisDefinitionsVerified:false};
}
const shapeDimensions=[4,8,12,16,24,32];
function tableShapeEvidence(report,size){
 if(report?.minimumAxisWords!==4||report.maximumAxisWords!==32||report.candidateLimitPerEncoding!==4096||
   report.tableDefinitionsVerified!==false||!Array.isArray(report.rows)||report.rows.length!==4)fail();
 const rows=numericEncodings.map((encoding,i)=>{
  const row=report.rows[i];
  if(row?.encoding!==encoding||![row.eligible,row.evaluated].every(int)||row.eligible>Math.max(0,2*(size-1))||
    row.evaluated!==Math.min(row.eligible,4096)||row.truncated!==(row.eligible>row.evaluated)||
    !Array.isArray(row.shapes)||row.shapes.length>36)fail();
  let total=0,last=-1;
  const shapes=row.shapes.map(s=>{
   const a=shapeDimensions.indexOf(s?.firstAxisWords),b=shapeDimensions.indexOf(s?.secondAxisWords),key=a*6+b;
   if(a<0||b<0||key<=last||!int(s.count)||s.count<1||
      (s.firstAxisWords+s.secondAxisWords+s.firstAxisWords*s.secondAxisWords)*2>size)fail();
   last=key;total+=s.count;
   return {firstAxisWords:s.firstAxisWords,secondAxisWords:s.secondAxisWords,count:s.count};
  });
  if(total>row.evaluated)fail();
  return {encoding,eligible:row.eligible,evaluated:row.evaluated,truncated:row.truncated,shapes};
 });
 return {minimumAxisWords:4,maximumAxisWords:32,candidateLimitPerEncoding:4096,rows,tableDefinitionsVerified:false};
}
function structureEvidence(report){
 if(report?.schema!=='camarodiag-local-binary-structure-v1'||report.blockSize!==4096||report.minimumSampleBytes!==256||
    !['layoutVerified','tableDefinitionsVerified','compatibilityConfirmed','executionAuthorized','publicationAuthorized'].every(k=>report[k]===false)||
    ![report.localSizeBytes,report.blockCount,report.zeroBytes,report.ffBytes].every(int)||report.localSizeBytes<1||report.localSizeBytes>64*1024*1024||
    report.blockCount!==Math.ceil(report.localSizeBytes/4096)||report.zeroBytes+report.ffBytes>report.localSizeBytes||
    !report.counts||!structureKeys.every(k=>int(report.counts[k]))||
    structureKeys.reduce((n,k)=>n+report.counts[k],0)!==report.blockCount||
    report.counts.shortTail!==Number(report.localSizeBytes%4096>0&&report.localSizeBytes%4096<256))fail();
 const counts=Object.fromEntries(structureKeys.map(k=>[k,report.counts[k]]));
 return {kind:'binary_structure',localSizeBytes:report.localSizeBytes,blockCount:report.blockCount,zeroBytes:report.zeroBytes,ffBytes:report.ffBytes,
    counts,numericPatterns:numericPatternEvidence(report.numericPatterns,report.localSizeBytes),
    ...(report.numericRuns===undefined?{}:{numericRuns:numericRunEvidence(report.numericRuns,report.localSizeBytes)}),
    ...(report.tableShapes===undefined?{}:{tableShapes:tableShapeEvidence(report.tableShapes,report.localSizeBytes)}),sources:[],executionAuthorized:false};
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
 }else if(evidence.kind==='calibration_cohort'){
  if(Object.keys(evidence).sort().join(',')!=='executionAuthorized,kind,report,sources'||
     !Array.isArray(evidence.sources)||evidence.sources.length)fail();
  const r=validateCohortReport(evidence.report),h=r.changedByExactly;
  lines.push(tr('Comparaison collective locale','Local collective comparison')+' · '+r.candidateCount+tr(' variantes distinctes',' distinct alternatives')+' · '+r.commonBytes+' B');
  lines.push(tr('Inchangés dans toutes les variantes : ','Unchanged in all alternatives: ')+h[0]);
  lines.push(tr('Modifiés dans certaines variantes : ','Changed in some alternatives: ')+(r.commonBytes-h[0]-h[r.candidateCount]));
  lines.push(tr('Modifiés partout, même valeur : ','Changed everywhere, same value: ')+r.unanimousChangedBytes);
  lines.push(tr('Modifiés partout, valeurs divergentes : ','Changed everywhere, divergent values: ')+r.conflictingChangedBytes);
  for(const [n,count] of h.entries())lines.push(tr('Nombre de variantes modifiées : ','Number of changed alternatives: ')+n+' · '+count+' B');
  lines.push(tr('Accord binaire positionnel seulement. Aucune fonction moteur, table ou compatibilité établie.',
    'Positional binary agreement only. No engine function, table or compatibility established.'));
 }else if(evidence.kind==='binary_structure'){
  lines.push(tr('Inspection statistique locale : ','Local statistical inspection: ')+evidence.localSizeBytes+' B · '+evidence.blockCount+tr(' blocs de 4 Kio maximum.',' blocks up to 4 KiB.'));
  lines.push(tr('Octets 00 / FF : ','00 / FF bytes: ')+evidence.zeroBytes+' / '+evidence.ffBytes);
  const names=[tr('Uniformes 00','Uniform 00'),tr('Uniformes FF','Uniform FF'),tr('Autres uniformes','Other uniform'),
   tr('Entropie faible','Low entropy'),tr('Entropie moyenne','Medium entropy'),tr('Entropie élevée','High entropy'),tr('Fin trop courte','Short tail')];
  for(let i=0;i<structureKeys.length;i++)lines.push(names[i]+': '+evidence.counts[structureKeys[i]]);
  if(evidence.numericPatterns){
   const patterns=numericPatternEvidence(evidence.numericPatterns,evidence.localSizeBytes);
   lines.push(tr('Fenêtres numériques alignées de 16 mots : ','Aligned 16-word numeric windows: ')+patterns.windowCount);
   for(const row of patterns.rows)lines.push(row.encoding+': '+tr('croissantes / décroissantes : ','increasing / decreasing: ')+row.increasing+' / '+row.decreasing+
     ' · '+tr('pas constant / variable : ','constant / variable step: ')+row.constantStep+' / '+row.variableStep);
   lines.push(tr('Les quatre encodages interprètent les mêmes octets : ne pas additionner leurs résultats. Aucun axe ni unité vérifiés.','All four encodings interpret the same bytes: do not sum results. No verified axis or unit.'));
  }
  if(evidence.numericRuns!==undefined){
   const runs=numericRunEvidence(evidence.numericRuns,evidence.localSizeBytes);
   lines.push(tr('Suites monotones maximales (tous alignements, 16 valeurs minimum) :','Maximal monotone runs (all alignments, at least 16 values):'));
   for(const row of runs.rows)lines.push(row.encoding+': '+tr('croissantes / décroissantes : ','increasing / decreasing: ')+row.increasing+' / '+row.decreasing+
     ' · '+tr('pas constant / variable : ','constant / variable step: ')+row.constantStep+' / '+row.variableStep+
     ' · '+tr('plus longue : ','longest: ')+row.longestWords);
   lines.push(tr('Encodages et alignements se recouvrent ; aucun axe ni dimension de table validés.','Encodings and alignments overlap; no axis or table dimensions verified.'));
  }
  if(evidence.tableShapes!==undefined){
   const shapes=tableShapeEvidence(evidence.tableShapes,evidence.localSizeBytes);
   lines.push(tr('Hypothèses de grilles à deux axes (non vérifiées) :','Two-axis grid hypotheses (unverified):'));
   for(const row of shapes.rows){
    lines.push(row.encoding+' · '+tr('candidats examinés / recensés : ','candidates evaluated / eligible: ')+row.evaluated+' / '+row.eligible);
    const top=row.shapes.slice().sort((a,b)=>b.count-a.count||a.firstAxisWords-b.firstAxisWords||a.secondAxisWords-b.secondAxisWords);
    for(const s of top.slice(0,8))lines.push(s.firstAxisWords+' × '+s.secondAxisWords+' : '+s.count);
    if(top.length>8)lines.push(tr('Autres dimensions dans le rapport local.','Other dimensions in the local report.'));
    if(row.truncated)lines.push(tr('Échantillonnage limité : résultats partiels.','Sampling limit reached: partial results.'));
   }
   lines.push(tr('Une forme numérique ne prouve ni l’existence d’une table, ni sa fonction.','A numeric shape proves neither the existence of a table nor its function.'));
  }
  lines.push(tr('Ces statistiques ne démontrent ni compression, ni chiffrement, ni tables de cartographie, ni organisation ECU.','These statistics do not establish compression, encryption, calibration tables or ECU layout.'));
 }else if(evidence.kind==='candidate_comparison'){
  lines.push(tr('Références comparées / tentées / recensées : ','References compared / attempted / indexed: ')+[evidence.comparedCount,evidence.attemptedCount,evidence.candidateCount].join(' / '));
  for(const g of evidence.groups){
   lines.push((g.kind==='firmware'?'Firmware':tr('Cartographie','Calibration'))+': '+g.rankedCount+tr(' classées, ',' ranked, ')+g.differentSizeCount+tr(' de taille différente, ',' of different size, ')+g.unavailableCount+tr(' indisponibles.',' unavailable.'));
   if(g.minimumChangedBytes!==null)lines.push(tr('Distance minimale en octets : ','Minimum byte distance: ')+g.minimumChangedBytes+' / '+evidence.localSizeBytes+' · '+tr('références ex æquo : ','tied references: ')+g.closestCount);
  }
  lines.push(tr('Classement limité aux références comparées de même type et taille, sans interprétation des zones inconnues.','Ranking limited to compared references of equal kind and size, without interpretation of unknown regions.'));
 }else if(evidence.kind==='table_corroboration'){
  const r=corroborationEvidence(evidence);
  lines.push(tr('Recoupement local des cartographies.','Local calibration corroboration.'));
  lines.push(tr('Références analysées / tentées / éligibles : ','References analyzed / attempted / eligible: ')+[r.analyzedReferenceCount,r.attemptedCount,r.eligibleShortlistCount].join(' / '));
  lines.push(tr('Sélection / candidats recensés : ','Shortlisted / indexed candidates: ')+r.shortlistCount+' / '+r.candidateCount);
  lines.push(tr('Analyses partielles / références indisponibles : ','Partial analyses / unavailable references: ')+r.partialReferenceCount+' / '+r.unavailableReferenceCount);
  if(!r.rows.length)lines.push(tr('Aucune correspondance unique exploitable dans les références analysées.','No usable unique match in analyzed references.'));
  const labels={single_reference:tr('référence unique','single reference'),concordant:tr('géométrie concordante','concordant geometry'),multiple_locations:tr('emplacements concurrents','competing locations')};
  for(const row of r.rows.slice().sort((a,b)=>b.bestLocationReferenceCount-a.bestLocationReferenceCount).slice(0,12)){
   lines.push(row.name[language]+' ('+row.rows+' × '+row.columns+'): '+labels[row.status]+' · '+tr('références : ','references: ')+row.referenceCount+
     ' · '+tr('emplacements : ','locations: ')+row.locationCount+' · '+tr('soutien maximal : ','maximum support: ')+row.bestLocationReferenceCount);
   if(row.exactCorroborated)lines.push(tr('Identité brute complète retrouvée par plusieurs binaires.','Full raw identity found by multiple binaries.'));
   if(row.complementaryPartial)lines.push(tr('Axes et données retrouvés séparément par des binaires distincts au même emplacement.','Axes and payload found separately by distinct binaries at the same location.'));
   if(row.supportLevel==='competing')lines.push(tr('Les emplacements concurrents empêchent de retenir une hypothèse unique.','Competing locations prevent choosing a single hypothesis.'));
  }
  if(r.rows.length>12)lines.push(tr('Autres observations dans le rapport local.','Other observations in the local report.'));
  lines.push(tr('Les fichiers distincts ne garantissent pas des sources indépendantes. Les absences de résultat ne sont pas des contradictions. Aucune définition locale validée.',
    'Distinct files do not guarantee independent sources. Missing matches are not contradictions. No local definition is verified.'));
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
  if(evidence.tableIdentity!==undefined){
   if(t.status!=='unknown_candidate')fail();
   const h=tableIdentityEvidence(evidence.tableIdentity,evidence.referenceSize,evidence.localSizeBytes);
   lines.push(tr('Correspondances binaires de champs documentés : ','Raw matches of reviewed fields: ')+h.reportedCount+' / '+h.definitionCount);
   const statuses={same_position_unique:tr('unique à la position de référence','unique at reference position'),
    relocated_unique:tr('unique déplacée','unique relocated'),ambiguous:tr('plusieurs correspondances','multiple matches'),
    not_found:tr('aucune correspondance exacte','no exact match'),insufficient_pattern:tr('motif insuffisamment distinctif','insufficiently distinctive pattern'),
    scan_budget:tr('budget de recherche atteint','search budget reached'),search_incomplete:tr('recherche incomplète','incomplete search')};
   const unique=s=>['same_position_unique','relocated_unique'].includes(s);
   const priority=r=>unique(r.status)?0:unique(r.axisHint?.status)||unique(r.valuesHint?.status)?1:r.status==='ambiguous'||r.axisHint?.status==='ambiguous'||r.valuesHint?.status==='ambiguous'?2:3;
   for(const row of h.rows.slice().sort((a,b)=>priority(a)-priority(b)).slice(0,12)){
    lines.push(row.name[language]+' ('+row.rows+' × '+row.columns+'): '+statuses[row.status]);
    if(row.axisHint){
     const hint=row.axisHint;
     lines.push(tr('  Axes bruts identiques, recherche distincte : ','  Raw axis identity, separate search: ')+statuses[hint.status]+
      (unique(hint.status)?' · '+tr('octets différents dans la zone présumée : ','different bytes in hypothesized region: ')+hint.changedBytes+' / '+hint.comparedBytes:''));
    }
    if(row.valuesHint){
     const hint=row.valuesHint;
     lines.push(tr('  Recherche distincte des données brutes : ','  Separate raw payload search: ')+statuses[hint.status]+
      (unique(hint.status)?' · '+tr('octets différents dans les axes présumés : ','different bytes in hypothesized axes: ')+hint.changedBytes+' / '+hint.comparedBytes+
       ' · '+tr('champs d’axe différents : ','different axis fields: ')+hint.changedFields+' / '+hint.axisCount:''));
    }
   }
   if(h.rows.length>12)lines.push(tr('Autres résultats dans le rapport local.','Other results in the local report.'));
   if(h.truncated)lines.push(tr('Résultats partiels : aucune conclusion pour les recherches limitées.','Partial results: no conclusion for bounded searches.'));
   lines.push(tr('Les axes ou données identiques ne valident pas les autres champs. Les écarts sont des octets, pas des valeurs physiques. Aucune définition locale ni fonction moteur vérifiées.','Identical axes or payload do not validate other fields. Differences are bytes, not engineering values. No verified local definition or engine function.'));
  }
 }else fail();
 lines.push(tr('Origine physique, activation E85, stratégie moteur, checksums ECU et compatibilité non établis.','Physical origin, E85 activation, engine strategy, ECU checksums and compatibility are unverified.'));
 return {message:lines.join('\n'),sources:evidence.kind==='table_corroboration'?[]:evidence.sources,executionAuthorized:false,publicationAuthorized:false,vehicleVerified:false};
}
module.exports={identificationEvidence,comparisonEvidence,candidateEvidence,structureEvidence,corroborationEvidence,cohortEvidence,explainAssetEvidence};
