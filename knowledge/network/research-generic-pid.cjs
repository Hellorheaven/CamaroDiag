"use strict";
// Restricted reader for the collected OBDex PID YAML subset. This is not a
// general YAML loader: aliases, tags, directives and multiline values fail.
const {createHash}=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const MAX_ROWS=512;
const fail=code=>{throw Object.assign(Error(code),{code});};
const safe=(s,max)=>typeof s==='string'&&s.trim().length>0&&s.length<=max&&!/[\p{C}\p{Zl}\p{Zp}]/u.test(s);
function scalar(s,max){
 let v=s;
 if(s.startsWith('"')){try{v=JSON.parse(s);}catch{fail('invalid_pid_yaml');}}
 else if(!s||/^[!&*>{\[|%@`'"]/.test(s)||s.includes(' #'))fail('invalid_pid_yaml');
 if(!safe(v,max))fail('invalid_pid_yaml');return v;
}
function url(s){
 if(!safe(s,2048))fail('invalid_pid_yaml');
 let u;try{u=new URL(s);}catch{fail('invalid_pid_yaml');}
 if(!['https:','http:'].includes(u.protocol)||u.username||u.password||!u.hostname)fail('invalid_pid_yaml');
 return s;
}
function parseGenericPid(bytes,expectedMode){
 if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>512*1024||!['01','09'].includes(expectedMode))fail('invalid_pid_yaml');
 let text;try{text=new TextDecoder('utf-8',{fatal:true}).decode(bytes);}catch{fail('invalid_pid_yaml');}
 const rows=[],keys=new Map(),conflicts=new Map();let current=null,section=null,duplicates=0;
 function finish(){
  if(!current)return;
  const r=current;
  if(r.mode!==expectedMode||! /^[0-9A-F]{2}$/.test(r.pid)||!Number.isInteger(r.bytes)||r.bytes<1||r.bytes>64||
     !r.unit||!r.name?.en||!r.name?.de||!r.sources?.length||
     (r.range!==undefined&&r.formula===undefined)||(r.formula!==undefined&&r.range===undefined))fail('invalid_pid_yaml');
  const row={mode:r.mode,parameter:r.pid,name:{en:r.name.en,de:r.name.de},bytes:r.bytes,unit:r.unit,formula:r.formula??null,range:r.range??null,
   sourceUrls:[...new Set(r.sources)].sort(),identifierSensitive:r.mode==='09'&&['02','0D'].includes(r.pid)};
  const key=r.mode+':'+r.pid,old=keys.get(key);
  if(old){if(digest(old)===digest(row))duplicates++;else{
   const alternatives=conflicts.get(key)??[];
   if(alternatives.some(x=>digest(x)===digest(row)))duplicates++;
   else{if(alternatives.length>=16)fail('research_candidate_budget');alternatives.push(row);conflicts.set(key,alternatives);}
  }}else{if(keys.size>=MAX_ROWS)fail('research_candidate_budget');keys.set(key,row);}
 }
 for(const line of text.split(/\r?\n/)){
  if(!line.trim())continue;
  if(line.length>4096||line.includes('\t'))fail('invalid_pid_yaml');
  let m;
  if((m=/^- pid: ("[0-9A-Fa-f]{2}")$/.exec(line))){
   finish();current={pid:scalar(m[1],2).toUpperCase()};section=null;continue;
  }
  if(!current)fail('invalid_pid_yaml');
  if((m=/^  (mode|bytes|unit|formula|range): (.+)$/.exec(line))){
   const [,k,v]=m;if(Object.hasOwn(current,k))fail('invalid_pid_yaml');section=null;
   if(k==='bytes'){if(!/^\d{1,2}$/.test(v))fail('invalid_pid_yaml');current[k]=Number(v);}
   else if(k==='range'){
    let parsed;try{parsed=JSON.parse(v);}catch{fail('invalid_pid_yaml');}
    if(!Array.isArray(parsed)||parsed.length!==2||!parsed.every(Number.isFinite)||parsed[0]>parsed[1])fail('invalid_pid_yaml');
    current[k]=parsed;
   }else current[k]=scalar(v,k==='formula'?512:64);
   continue;
  }
  if((m=/^  (name|sources):$/.exec(line))){
   const k=m[1];if(Object.hasOwn(current,k))fail('invalid_pid_yaml');
   current[k]=k==='name'?{}:[];section=k;continue;
  }
  if(section==='name'&&(m=/^    (en|de): (.+)$/.exec(line))){
   if(Object.hasOwn(current.name,m[1]))fail('invalid_pid_yaml');current.name[m[1]]=scalar(m[2],300);continue;
  }
  if(section==='sources'&&(m=/^    - (.+)$/.exec(line))){
   if(current.sources.length>=32)fail('research_candidate_budget');current.sources.push(url(m[1]));continue;
  }
  fail('invalid_pid_yaml');
 }
 finish();
 if(!keys.size)fail('invalid_pid_yaml');
 for(const [key,row] of keys)rows.push({...row,status:conflicts.has(key)?'conflicting_candidates':'awaiting_review',alternatives:conflicts.get(key)??[],applicabilityVerified:false,executionAuthorized:false});
 rows.sort((a,b)=>a.parameter.localeCompare(b.parameter,'en'));
 const blobSha=createHash('sha1').update('blob '+bytes.length+'\0').update(bytes).digest('hex');
 return {kind:'generic_pid_candidates',rows,invalidCount:0,duplicateCount:duplicates,conflictCount:conflicts.size,
  provenance:{gitBlobSha:blobSha,sourceClaimVerified:false,licenseVerified:false}};
}
module.exports={parseGenericPid};
