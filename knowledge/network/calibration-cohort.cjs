"use strict";
// Local positional agreement only. No raw bytes, file identities, offsets,
// physical calibration semantics, compatibility or execution authority.
const MAX_FILE_BYTES=16*1024*1024,MAX_CANDIDATES=3;
const SCHEMA='camarodiag-local-calibration-cohort-v1';
const fail=()=>{throw Error('invalid_calibration_cohort');};
const integer=(n,min,max)=>Number.isSafeInteger(n)&&n>=min&&n<=max;
function validateCohortReport(r){
 const keys=['schema','commonBytes','candidateCount','changedByExactly','candidateChangedBytes','unanimousChangedBytes','conflictingChangedBytes',
  'tableDefinitionsVerified','compatibilityConfirmed','executionAuthorized','publicationAuthorized'];
 if(!r||Object.getPrototypeOf(r)!==Object.prototype||Object.keys(r).sort().join(',')!==keys.sort().join(',')||
    r.schema!==SCHEMA||!integer(r.commonBytes,1,MAX_FILE_BYTES)||!integer(r.candidateCount,2,MAX_CANDIDATES)||
    r.tableDefinitionsVerified!==false||r.compatibilityConfirmed!==false||r.executionAuthorized!==false||r.publicationAuthorized!==false)fail();
 const n=r.candidateCount,size=r.commonBytes,h=r.changedByExactly,p=r.candidateChangedBytes;
 if(!Array.isArray(h)||h.length!==n+1||!h.every(x=>integer(x,0,size))||h.reduce((a,b)=>a+b,0)!==size||
    !Array.isArray(p)||p.length!==n||!p.every(x=>integer(x,h[n],size-h[0]))||
    p.reduce((a,b)=>a+b,0)!==h.reduce((a,b,i)=>a+b*i,0)||
    !integer(r.unanimousChangedBytes,0,h[n])||r.conflictingChangedBytes!==h[n]-r.unanimousChangedBytes)fail();
 return {...r,changedByExactly:h.slice(),candidateChangedBytes:p.slice()};
}
function compareCohort(reference,candidates,{guard=()=>{}}={}){
 if(typeof guard!=='function'||!Buffer.isBuffer(reference)||!integer(reference.length,1,MAX_FILE_BYTES)||
    !Array.isArray(candidates)||!integer(candidates.length,2,MAX_CANDIDATES)||
    candidates.some(c=>!Buffer.isBuffer(c)||c.length!==reference.length))fail();
 guard();
 for(let i=0;i<candidates.length;i++){
  guard();
  if(reference.equals(candidates[i])||candidates.slice(0,i).some(c=>c.equals(candidates[i])))fail();
 }
 const n=candidates.length,h=Array(n+1).fill(0),p=Array(n).fill(0);
 let unanimous=0;
 for(let i=0;i<reference.length;i++){
  if(i%8192===0)guard();
  const original=reference[i],first=candidates[0][i];let changed=0,same=true;
  for(let j=0;j<n;j++){
   const value=candidates[j][i];
   if(value!==original){changed++;p[j]++;}
   if(value!==first)same=false;
  }
  h[changed]++;
  if(changed===n&&same)unanimous++;
 }
 guard();
 return validateCohortReport({schema:SCHEMA,commonBytes:reference.length,candidateCount:n,
  changedByExactly:h,candidateChangedBytes:p,unanimousChangedBytes:unanimous,conflictingChangedBytes:h[n]-unanimous,
  tableDefinitionsVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false});
}
module.exports={compareCohort,validateCohortReport,MAX_FILE_BYTES,MAX_CANDIDATES};
