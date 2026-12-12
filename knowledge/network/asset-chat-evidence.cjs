"use strict";
// Only called by the trusted local file-operation host. Detached aggregate
// evidence never includes a file name, path, local hash, raw bytes or offsets.
const fail=()=>{throw Error('invalid_asset_report');};
function sources(rows){
 const out=new Map();for(const s of rows){if(typeof s?.id!=='string')fail();if(!out.has(s.id))out.set(s.id,{id:s.id,url:s.url??null,locator:s.locator??null});}
 return [...out.values()].slice(0,64);
}
const int=x=>Number.isSafeInteger(x)&&x>=0;
function identificationEvidence(report){
 if(report?.schema!=='camarodiag-local-asset-identification-v1'||report.executionAuthorized!==false||
   ![report.localSizeBytes,report.matchedReferenceCount,report.exactScopeSameSizeObjects,report.exactScopeOtherSizeObjects].every(int)||!Array.isArray(report.matches)||report.matches.length>30)fail();
 const counts={match:0,unknown:0,other:0};
 for(const m of report.matches){if(!Object.hasOwn(counts,m.scopeStatus))fail();counts[m.scopeStatus]++;}
 return {kind:'identification',localSizeBytes:report.localSizeBytes,matchedReferenceCount:report.matchedReferenceCount,
  displayedReferenceCount:report.matches.length,scopeCounts:counts,sameSizeObjects:report.exactScopeSameSizeObjects,
  otherSizeObjects:report.exactScopeOtherSizeObjects,sources:sources(report.matches.flatMap(m=>m.sources)),executionAuthorized:false};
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
 return {kind:'comparison',referenceSize:d.referenceSize,localSizeBytes:d.observedSize,changedBytes:d.changedBytes,
  changedRanges:d.changedRanges,identical:d.identical===true,regionStatus:r.status,regions,
  unclassifiedChangedBytes:r.unclassifiedChangedBytes,unclassifiedComparedBytes:r.unclassifiedComparedBytes,
  sources:sources(m.sourceReferences??[]),executionAuthorized:false};
}
function explainAssetEvidence(evidence,language){
 if(!['fr','en'].includes(language)||evidence?.executionAuthorized!==false)fail();
 const fr=language==='fr',tr=(f,e)=>fr?f:e,lines=[];
 if(evidence.kind==='identification'){
  lines.push(evidence.matchedReferenceCount?tr('Empreinte générique indexée ; aucune comparaison distante effectuée.','Indexed generic digest; no remote byte comparison performed.'):
   tr('Fichier absent de cet index ; cela ne prouve pas une modification.','File absent from this index; this does not prove modification.'));
  lines.push(tr('Références : ','References: ')+evidence.matchedReferenceCount+' ('+evidence.displayedReferenceCount+tr(' affichées)',' displayed)'));
  lines.push(tr('Périmètre exact / incomplet / autre : ','Exact / incomplete / other scope: ')+Object.values(evidence.scopeCounts).join(' / '));
  lines.push(tr('Une taille commune ne prouve pas une similitude.','A common size does not establish similarity.'));
 }else if(evidence.kind==='comparison'){
  lines.push(evidence.identical?tr('Les fichiers comparés sont identiques octet par octet.','Compared files are byte-for-byte identical.'):
   tr('Les fichiers comparés sont différents.','Compared files differ.'));
  lines.push(tr('Octets différents dans la partie commune : ','Different bytes in common length: ')+evidence.changedBytes+' · '+tr('plages : ','ranges: ')+evidence.changedRanges);
  if(evidence.regionStatus==='reference_regions_only'){
   for(const r of evidence.regions)lines.push(r.kind+': '+r.changedBytes+' / '+r.comparedBytes+' B');
   lines.push(tr('Octets différents non classifiés : ','Unclassified changed bytes: ')+evidence.unclassifiedChangedBytes);
   lines.push(tr('Les zones décrivent uniquement la référence, pas le fichier local.','Regions describe the reference only, not the local file.'));
  }else if(evidence.regionStatus==='different_length')lines.push(tr('Longueurs différentes : attribution aux zones refusée.','Different lengths: region attribution unavailable.'));
  else lines.push(tr('Aucune définition de zones vérifiée : comparaison binaire seulement.','No reviewed region layout: binary comparison only.'));
 }else fail();
 lines.push(tr('Origine physique, activation E85, paramètres, checksums ECU et compatibilité non établis.','Physical origin, E85 activation, parameters, ECU checksums and compatibility are unverified.'));
 return {message:lines.join('\n'),sources:evidence.sources,executionAuthorized:false,publicationAuthorized:false,vehicleVerified:false};
}
module.exports={identificationEvidence,comparisonEvidence,explainAssetEvidence};
