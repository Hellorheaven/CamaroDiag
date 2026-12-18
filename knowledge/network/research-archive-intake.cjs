"use strict";
// The historical Git archive is an input format, not a filesystem extractor.
// Validate every member first, then import regular files by content.
const z=require('node:zlib');
const MAX_TAR=128*1024*1024,MAX_FILES=1000,MAX_FILE=64*1024*1024,ROOT='knowledge/research/';
const fail=code=>{throw Object.assign(Error(code),{code});};
function ascii(b){const end=b.indexOf(0),part=end<0?b:b.subarray(0,end);if(part.some(x=>x<32||x>126))fail('invalid_research_tar');return part.toString('ascii');}
function octal(b){const s=b.toString('ascii').replace(/\0.*$/s,'').trim();if(!/^[0-7]+$/.test(s))fail('invalid_research_tar');const n=parseInt(s,8);if(!Number.isSafeInteger(n))fail('invalid_research_tar');return n;}
function members(tar){
 const rows=[],seen=new Set();let offset=0,ended=false,globalSeen=false;
 while(offset+512<=tar.length){
  const h=tar.subarray(offset,offset+512);
  if(h.every(x=>x===0)){
   if(offset+1024>tar.length||!tar.subarray(offset).every(x=>x===0))fail('invalid_research_tar');
   ended=true;break;
  }
  let sum=0;for(let i=0;i<512;i++)sum+=i>=148&&i<156?32:h[i];
  if(octal(h.subarray(148,156))!==sum||ascii(h.subarray(257,263))!=='ustar')fail('invalid_research_tar');
  const size=octal(h.subarray(124,136)),type=h[156],prefix=ascii(h.subarray(345,500)),name=ascii(h.subarray(0,100));
  const full=prefix?prefix+'/'+name:name,start=offset+512,end=start+size,padded=start+Math.ceil(size/512)*512;
  if(size>MAX_FILE||padded>tar.length||end>tar.length)fail('invalid_research_tar');
  if(type===103){ // git archive's optional global pax comment; never applied as path metadata.
   if(globalSeen||rows.length||size>4096)fail('invalid_research_tar');
   globalSeen=true;
   const value=tar.subarray(start,end).toString('utf8');
   if(!/^\d+ comment=[a-f0-9]{40}\n$/.test(value)||Number(value.split(' ')[0])!==size)fail('invalid_research_tar');
  }else if(type===53){
   if(size!==0||!(full==='knowledge/'||full===ROOT||full.startsWith(ROOT))||full.split('/').slice(0,-1).some(s=>!s||s==='.'||s==='..')||!full.endsWith('/'))fail('invalid_research_tar');
  }else if(type===48||type===0){
   if(!full.startsWith(ROOT)||size<1||full.length>240||full.includes('\\'))fail('invalid_research_tar');
   const relative=full.slice(ROOT.length);
   if(relative.split('/').some(s=>!s||s==='.'||s==='..')||seen.has(relative)||rows.length>=MAX_FILES)fail('invalid_research_tar');
   seen.add(relative);rows.push({relative,start,end});
  }else fail('invalid_research_tar');
  offset=padded;
 }
 if(!ended||!rows.length)fail('invalid_research_tar');
 return rows;
}
function hint(name){
 if(/\/dtc\//i.test(name))return 'dtc';
 if(/(?:mode0[19]|\/obdb\/)/i.test(name))return 'pid';
 if(/(?:\.pdf|\.md|LICENSE[^/]*)$/i.test(name))return 'documentation';
 return 'unknown';
}
async function importHistoricalArchive(store,archive){
 if(!Buffer.isBuffer(archive)||archive.length<1||archive.length>64*1024*1024||typeof store?.importBytes!=='function')fail('invalid_research_archive');
 let tar;
 try{
  try{tar=z.gunzipSync(archive,{maxOutputLength:MAX_TAR});}catch{fail('invalid_research_archive');}
  const files=members(tar);let imported=0,duplicates=0;
  for(const r of files){
   const result=await store.importBytes(tar.subarray(r.start,r.end),{kindHint:hint(r.relative),origin:'manual_review',sourceRef:'historical:'+r.relative});
   imported++;if(result.duplicateObject)duplicates++;
  }
  return {status:'historical_intake_complete',fileCount:files.length,imported,duplicates};
 }finally{tar?.fill(0);}
}
module.exports={importHistoricalArchive,members};
