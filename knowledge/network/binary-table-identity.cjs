"use strict";
// Exact raw-byte correspondence only. No offsets, bytes, decoded values,
// scaling or candidate table definitions leave this local matcher.
const MAX=64*1024*1024,MAX_SCAN=256*1024*1024,MAX_DEFINITIONS=64,MAX_HITS=256;
function inspectTableIdentity(reference,local,definitions,guard=()=>{}){
 if(!Buffer.isBuffer(reference)||!Buffer.isBuffer(local)||!reference.length||!local.length||
    reference.length>MAX||local.length>MAX||!Array.isArray(definitions)||typeof guard!=='function')throw Error('invalid_local_buffers');
 let scanned=0;const rows=[];
 for(const d of definitions.slice(0,MAX_DEFINITIONS)){
  guard();
  const result=status=>({name:{fr:d.name.fr,en:d.name.en},rows:d.rows,columns:d.columns,status});
  const fields=d.fields;
  if(!Array.isArray(fields)||!fields.length||fields.some(f=>!Number.isInteger(f.offset)||!Number.isInteger(f.length)||
      f.offset<0||f.length<1||f.offset+f.length>reference.length))throw Error('invalid_reference_fields');
  const sorted=fields.slice().sort((a,b)=>a.offset-b.offset);
  const anchor=fields[0];
  const distinct=new Set(reference.subarray(anchor.offset,anchor.offset+anchor.length));
  if(!d.complete||anchor.length<16||distinct.size<4||
     sorted.some((f,i)=>i>0&&sorted[i-1].offset+sorted[i-1].length>f.offset)){
   rows.push(result('insufficient_pattern'));continue;
  }
  if(scanned+local.length>MAX_SCAN){rows.push(result('scan_budget'));continue;}
  scanned+=local.length;
  const pattern=reference.subarray(anchor.offset,anchor.offset+anchor.length),prefix=new Int32Array(pattern.length);
  try{
   for(let i=1,j=0;i<pattern.length;i++){
    while(j&&pattern[i]!==pattern[j])j=prefix[j-1];
    if(pattern[i]===pattern[j])j++;
    prefix[i]=j;
   }
   let hits=0,matches=0,samePosition=false,incomplete=false;
   for(let i=0,j=0;i<local.length;i++){
    if(i%8192===0)guard();
    while(j&&local[i]!==pattern[j])j=prefix[j-1];
    if(local[i]===pattern[j])j++;
    if(j!==pattern.length)continue;
    const delta=i-pattern.length+1-anchor.offset;
    j=prefix[j-1];
    if(++hits>MAX_HITS){incomplete=true;break;}
    const aligned=fields.every(f=>{
     const start=f.offset+delta;
     return start>=0&&start+f.length<=local.length&&reference.subarray(f.offset,f.offset+f.length).equals(local.subarray(start,start+f.length));
    });
    if(aligned){matches++;samePosition=delta===0;if(matches===2)break;}
   }
   rows.push(result(matches>=2?'ambiguous':incomplete?'search_incomplete':matches===0?'not_found':samePosition?'same_position_unique':'relocated_unique'));
  }finally{prefix.fill(0);}
 }
 guard();
 return {schema:'camarodiag-local-table-identity-v1',definitionCount:definitions.length,reportedCount:rows.length,
  truncated:definitions.length>rows.length||rows.some(r=>['scan_budget','search_incomplete'].includes(r.status)),
  rows,tableDefinitionsVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
}
module.exports={inspectTableIdentity,MAX_DEFINITIONS};
