"use strict";
// Deterministic interpretation of aggregate file evidence, not of ECU logic.
// No offsets, raw bytes, file identities, model calls or programming advice.
const MAX=64*1024*1024;
const integer=(n,min,max)=>Number.isSafeInteger(n)&&n>=min&&n<=max;
const fail=()=>{throw Error('invalid_asset_report');};
function analyzeComparison(e){
 if(e?.kind!=='comparison'||e.executionAuthorized!==false||
  !integer(e.referenceSize,1,MAX)||!integer(e.localSizeBytes,1,MAX))fail();
 const common=Math.min(e.referenceSize,e.localSizeBytes),extra=Math.max(0,e.localSizeBytes-e.referenceSize),missing=Math.max(0,e.referenceSize-e.localSizeBytes);
 if(!integer(e.changedBytes,0,common)||!integer(e.changedRanges,0,Math.min(e.changedBytes,common-e.changedBytes+1))||
  (e.changedBytes===0)!==(e.changedRanges===0)||e.identical!==(e.changedBytes===0&&extra===0&&missing===0))fail();
 const status=extra||missing?'different_length':e.identical?'identical':'same_length_different';
 let regionCoverage=null,changeDistribution='unclassified',affectedRegions=[];
 if(!Array.isArray(e.regions)||!['no_reviewed_layout','different_length','reference_regions_only'].includes(e.regionStatus))fail();
 if(e.regionStatus==='reference_regions_only'){
  if(extra||missing||e.regions.length<1||e.regions.length>5||!integer(e.unclassifiedComparedBytes,0,common)||!integer(e.unclassifiedChangedBytes,0,e.unclassifiedComparedBytes))fail();
  const kinds=new Set();let covered=0,changed=0;
  for(const r of e.regions){
   if(!['program','calibration','metadata','padding','other'].includes(r.kind)||kinds.has(r.kind)||!integer(r.regionCount,1,256)||!integer(r.comparedBytes,1,common)||!integer(r.changedBytes,0,r.comparedBytes))fail();
   kinds.add(r.kind);covered+=r.comparedBytes;changed+=r.changedBytes;
   if(r.changedBytes)affectedRegions.push(r.kind);
  }
  if(covered+e.unclassifiedComparedBytes!==common||changed+e.unclassifiedChangedBytes!==e.changedBytes)fail();
  regionCoverage={classifiedBytes:covered,totalBytes:common,classifiedChangedBytes:changed,unclassifiedChangedBytes:e.unclassifiedChangedBytes};
  changeDistribution=e.changedBytes===0?'no_changes':e.unclassifiedChangedBytes===e.changedBytes?'unclassified':e.unclassifiedChangedBytes>0?'partially_classified':'classified_reference_positions';
 }else if(e.regions.length||e.unclassifiedComparedBytes!==null||e.unclassifiedChangedBytes!==null||e.regionStatus==='different_length'&&!extra&&!missing)fail();
 const tableCounts={alignedChanged:0,alignedUnchanged:0,axesUnaligned:0,invalidNumeric:0};
 const t=e.tables;
 if(!t||!Array.isArray(t.tables)||!['reviewed_pair','no_reviewed_pair','unknown_candidate','ambiguous_candidate'].includes(t.status)||t.tables.length>128||t.status!=='reviewed_pair'&&t.tables.length)fail();
 for(const row of t.tables){
  if(row.status==='aligned'){
   if(!integer(row.values?.count,1,4096)||!integer(row.values.changedCount,0,row.values.count))fail();
   tableCounts[row.values.changedCount?'alignedChanged':'alignedUnchanged']++;
  }else if(row.status==='axes_unaligned')tableCounts.axesUnaligned++;
  else if(row.status==='invalid_numeric_data')tableCounts.invalidNumeric++;
  else fail();
 }
 return {status,commonBytes:common,appendedBytes:extra,missingBytes:missing,changedBytes:e.changedBytes,
  changedRanges:e.changedRanges,changeDistribution,regionCoverage,affectedRegions:affectedRegions.sort(),
  tableStatus:t.status,tableCounts,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
}
function explainComparisonInsights(i,language){
 if(!['fr','en'].includes(language))fail();
 const fr=language==='fr',tr=(a,b)=>fr?a:b,lines=[];
 lines.push(tr('Partie commune : ','Common length: ')+i.commonBytes+' B · '+tr('différences : ','differences: ')+i.changedBytes+' B ('+(100*i.changedBytes/i.commonBytes).toFixed(2)+' %)');
 if(i.appendedBytes||i.missingBytes)lines.push(tr('Octets supplémentaires / manquants : ','Appended / missing bytes: ')+i.appendedBytes+' / '+i.missingBytes);
 if(i.regionCoverage){
  const c=i.regionCoverage;
  lines.push(tr('Couverture des zones de référence : ','Reference region coverage: ')+c.classifiedBytes+'/'+c.totalBytes+' B · '+tr('différences classifiées : ','classified differences: ')+c.classifiedChangedBytes+'/'+i.changedBytes);
  if(i.affectedRegions.length)lines.push(tr('Zones de référence touchées : ','Affected reference regions: ')+i.affectedRegions.join(', '));
  if(c.unclassifiedChangedBytes)lines.push(tr('Une partie des écarts reste sans interprétation documentaire.','Some differences lack documentary interpretation.'));
 }
 if(i.tableStatus==='reviewed_pair'){
  const c=i.tableCounts;
  lines.push(tr('Tables alignées modifiées / inchangées : ','Aligned changed / unchanged tables: ')+c.alignedChanged+' / '+c.alignedUnchanged+' · '+tr('axes non alignés / données invalides : ','unaligned axes / invalid data: ')+c.axesUnaligned+' / '+c.invalidNumeric);
 }
 lines.push(tr('Le pourcentage d’écarts est une mesure binaire, pas une probabilité de compatibilité ni une mesure de changement de comportement.','Difference percentage is a binary measure, not compatibility probability or a measure of behavioral change.'));
 return lines;
}
module.exports={analyzeComparison,explainComparisonInsights};
