"use strict";
// Local read-only extraction of research candidates. These are not reviewed
// corpus entries, active diagnostic definitions or commands to execute.
const {digest}=require('./ecu-reference.cjs');
const {parseGenericPid}=require('./research-generic-pid.cjs');
const {parseAssetSourceIndex}=require('./research-asset-references.cjs');
const MAX_TEXT=8*1024*1024,MAX_ROWS=20000;
const fail=code=>{throw Object.assign(Error(code),{code});};
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
const safeText=(s,max)=>typeof s==='string'&&s.trim().length>0&&s.length<=max&&!/[\p{C}\p{Zl}\p{Zp}]/u.test(s);
function sourceUrl(s){
 if(typeof s!=='string'||s.length>2048)return false;
 try{const u=new URL(s);return ['http:','https:'].includes(u.protocol)&&!u.username&&!u.password&&!!u.hostname;}catch{return false;}
}
function dtcCandidates(text){
 const lines=text.split(/\r?\n/).filter(s=>s.trim());
 if(lines.length>MAX_ROWS)fail('research_candidate_budget');
 const rows=[],conflicts=new Map(),byCode=new Map();let invalid=0,duplicates=0;
 for(const line of lines){
  let r;try{if(line.length>16384)throw Error();r=JSON.parse(line);}catch{invalid++;continue;}
  if(!exact(r,['code','title','sourceUrls','upstreamReviewedOn'])||! /^[PBCU][0-3][0-9A-F]{3}$/.test(r.code??'')||
     !exact(r.title,['en','de'])||!safeText(r.title.en,300)||!safeText(r.title.de,300)||
     !Array.isArray(r.sourceUrls)||r.sourceUrls.length>32||!r.sourceUrls.every(sourceUrl)||
     (r.upstreamReviewedOn!==null&&(typeof r.upstreamReviewedOn!=='string'||! /^\d{4}-\d{2}-\d{2}$/.test(r.upstreamReviewedOn)))){
   invalid++;continue;
  }
  const normalized={code:r.code,title:{en:r.title.en,de:r.title.de},sourceUrls:[...new Set(r.sourceUrls)].sort(),
   upstreamReviewedOn:r.upstreamReviewedOn};
  const old=byCode.get(r.code);
  if(old){if(digest(old)===digest(normalized))duplicates++;else{
   const alternatives=conflicts.get(r.code)??[];
   if(alternatives.some(x=>digest(x)===digest(normalized)))duplicates++;
   else{if(alternatives.length>=16)fail('research_candidate_budget');alternatives.push(normalized);conflicts.set(r.code,alternatives);}
  }continue;}
  byCode.set(r.code,normalized);
 }
 for(const r of byCode.values())rows.push({...r,status:conflicts.has(r.code)?'conflicting_candidates':'awaiting_review',alternatives:conflicts.get(r.code)??[],applicabilityVerified:false,executionAuthorized:false});
 return {kind:'dtc_candidates',rows:rows.sort((a,b)=>a.code.localeCompare(b.code,'en')),invalidCount:invalid,duplicateCount:duplicates,conflictCount:conflicts.size};
}
function signalCandidates(text){
 let input;try{input=JSON.parse(text);}catch{fail('invalid_research_json');}
 if(input?.schema!=='camarodiag-obdb-research-v1'||input.publicationAuthorized!==false||input.executionAuthorized!==false||
    !Array.isArray(input.commands)||input.commands.length>MAX_ROWS||!input.source||!safeText(input.source.repository,180)||
    !safeText(input.source.path,240)||!safeText(input.source.license,80)||!safeText(input.source.attribution,2000)||
    !sourceUrl(input.source.licenseUrl)||! /^[a-f0-9]{40}$/.test(input.source.gitBlobSha??''))fail('invalid_obdb_research');
 const provenance={repository:input.source.repository,path:input.source.path,gitBlobSha:input.source.gitBlobSha,
  license:input.source.license,licenseUrl:input.source.licenseUrl,attribution:input.source.attribution};
 const rows=[],byKey=new Map(),conflicts=new Map();let invalid=0,duplicates=0;
 for(const command of input.commands){
  const cmd=command?.cmd,keys=cmd&&Object.keys(cmd);
  // Only already present read-only mode 01/22 definitions are inventory
  // candidates. No command construction, polling or expression evaluation.
  if(!keys||keys.length!==1||!['01','22'].includes(keys[0])||
     typeof cmd[keys[0]]!=='string'||!(keys[0]==='01'?/^[0-9a-f]{2}$/i:/^[0-9a-f]{4}$/i).test(cmd[keys[0]])||
     !Array.isArray(command.signals)||command.signals.length>128||
     !/^[0-9a-f]{3,8}$/i.test(command.hdr??'')||
     (command.rax!==undefined&&!/^[0-9a-f]{3,8}$/i.test(command.rax))) {invalid++;continue;}
  for(const s of command.signals){
   if(!safeText(s?.id,120)||!safeText(s.name,240)||!s.fmt||Object.getPrototypeOf(s.fmt)!==Object.prototype){invalid++;continue;}
   // Retain original format and scope constraints as detached review data.
   // Their presence does not establish a correct formula or year mapping.
   const row={signalId:s.id,name:s.name,mode:keys[0],parameter:cmd[keys[0]].toUpperCase(),
    header:command.hdr.toUpperCase(),responseHeader:command.rax?.toUpperCase()??null,
    format:structuredClone(s.fmt),debug:command.dbg===true,
    scopeHints:{filter:command.filter??null,debugFilter:command.dbgfilter??null},
    path:s.path??null,suggestedMetric:s.suggestedMetric??null};
   if(Buffer.byteLength(JSON.stringify(row))>8192){invalid++;continue;}
   const key=JSON.stringify([row.header,row.mode,row.parameter,row.signalId]),old=byKey.get(key);
   if(old){if(digest(old)===digest(row))duplicates++;else{
    const alternatives=conflicts.get(key)??[];
    if(alternatives.some(x=>digest(x)===digest(row)))duplicates++;
    else{if(alternatives.length>=16)fail('research_candidate_budget');alternatives.push(row);conflicts.set(key,alternatives);}
   }continue;}
   if(byKey.size>=MAX_ROWS)fail('research_candidate_budget');
   byKey.set(key,row);
  }
 }
 for(const [key,r] of byKey)rows.push({...r,status:conflicts.has(key)?'conflicting_candidates':'awaiting_review',alternatives:conflicts.get(key)??[],applicabilityVerified:false,executionAuthorized:false});
 rows.sort((a,b)=>a.signalId.localeCompare(b.signalId,'en')||a.header.localeCompare(b.header,'en')||a.parameter.localeCompare(b.parameter,'en'));
 return {kind:'signal_candidates',provenance,rows,invalidCount:invalid,duplicateCount:duplicates,conflictCount:conflicts.size};
}
function extractResearch(bytes,record){
 if(!Buffer.isBuffer(bytes)||!record?.metadata)fail('invalid_research_analysis');
 const base={schema:'camarodiag-private-research-analysis-v1',recordId:record.recordId,
  publicationAuthorized:false,executionAuthorized:false,independentReviewRequired:true};
 if(bytes.length>MAX_TEXT)return {...base,kind:'manual_review',reason:'text_size_limit',rows:[]};
 let text;try{text=new TextDecoder('utf-8',{fatal:true}).decode(bytes);}catch{return {...base,kind:'manual_review',reason:'non_text',rows:[]};}
 let result;
 if(record.metadata.kindHint==='dtc'&&/\.jsonl$/i.test(record.metadata.sourceRef))result=dtcCandidates(text);
 else if(record.metadata.kindHint==='pid'&&/(?:^|\/)mode0[19]\.ya?ml$/i.test(record.metadata.sourceRef)){
  const mode=record.metadata.sourceRef.match(/mode(0[19])\.ya?ml$/i)[1];result=parseGenericPid(bytes,mode);
 }
 else if(record.formatHint==='json_candidate'&&['pid','unknown','firmware','calibration','definition'].includes(record.metadata.kindHint)){
  let probe;try{probe=JSON.parse(text);}catch{}
  if(record.metadata.kindHint==='pid'&&probe?.schema==='camarodiag-obdb-research-v1')result=signalCandidates(text);
  else if(probe?.schema==='camarodiag-unreviewed-asset-source-index-v1')result=parseAssetSourceIndex(text);
 }
 if(!result)return {...base,kind:'manual_review',reason:'unsupported_source_format',rows:[]};
 return {...base,...result};
}
function analyzeResearch(bytes,record,{offset=0,limit=50}={}){
 if(!Number.isInteger(offset)||offset<0||offset>MAX_ROWS||!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_research_analysis');
 const {rows,...summary}=extractResearch(bytes,record),items=rows.slice(offset,offset+limit);
 return {...summary,candidateCount:rows.length,items,nextOffset:offset+items.length<rows.length?offset+items.length:null};
}
module.exports={analyzeResearch,extractResearch,dtcCandidates,signalCandidates};
