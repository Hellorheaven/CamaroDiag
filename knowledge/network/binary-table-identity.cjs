"use strict";
// Raw correspondence only. No positions, decoded values or local definitions
// leave this matcher. The first field is the reviewed values field.
const MAX=64*1024*1024,MAX_SCAN=256*1024*1024,MAX_DEFINITIONS=64,MAX_HITS=256;
function search(reference,local,anchor,required,extent,guard){
 const pattern=reference.subarray(anchor.offset,anchor.offset+anchor.length),prefix=new Int32Array(pattern.length);
 try{
  for(let i=1,j=0;i<pattern.length;i++){
   while(j&&pattern[i]!==pattern[j])j=prefix[j-1];
   if(pattern[i]===pattern[j])j++;
   prefix[i]=j;
  }
  let hits=0,matches=0,displacement=0;
  for(let i=0,j=0;i<local.length;i++){
   if(i%8192===0)guard();
   while(j&&local[i]!==pattern[j])j=prefix[j-1];
   if(local[i]===pattern[j])j++;
   if(j!==pattern.length)continue;
   const delta=i-pattern.length+1-anchor.offset;
   j=prefix[j-1];
   if(++hits>MAX_HITS)return {status:'search_incomplete'};
   if(extent.some(f=>f.offset+delta<0||f.offset+delta+f.length>local.length))continue;
   if(required.every(f=>reference.subarray(f.offset,f.offset+f.length).equals(local.subarray(f.offset+delta,f.offset+delta+f.length)))){
    displacement=delta;if(++matches===2)return {status:'ambiguous'};
   }
  }
  return matches===0?{status:'not_found'}:{status:displacement===0?'same_position_unique':'relocated_unique',displacement};
 }finally{prefix.fill(0);}
}
function inspectTableIdentity(reference,local,definitions,guard=()=>{},observe=()=>{}){
 if(!Buffer.isBuffer(reference)||!Buffer.isBuffer(local)||!reference.length||!local.length||
    reference.length>MAX||local.length>MAX||!Array.isArray(definitions)||typeof guard!=='function'||typeof observe!=='function')throw Error('invalid_local_buffers');
 let scanned=0;const rows=[];
 const distinct=f=>new Set(reference.subarray(f.offset,f.offset+f.length)).size;
 function run(anchor,required,extent){
  if(scanned+local.length>MAX_SCAN)return {status:'scan_budget'};
  scanned+=local.length;
  return search(reference,local,anchor,required,extent,guard);
 }
 for(const d of definitions.slice(0,MAX_DEFINITIONS)){
  guard();
  const result=status=>({name:{fr:d.name.fr,en:d.name.en},rows:d.rows,columns:d.columns,status});
  const fields=d.fields;
  if(!Array.isArray(fields)||!fields.length||fields.some(f=>!Number.isInteger(f.offset)||!Number.isInteger(f.length)||
      f.offset<0||f.length<1||f.offset+f.length>reference.length))throw Error('invalid_reference_fields');
  const sorted=fields.slice().sort((a,b)=>a.offset-b.offset),anchor=fields[0];
  if(!d.complete||sorted.some((f,i)=>i>0&&sorted[i-1].offset+sorted[i-1].length>f.offset)){
   rows.push(result('insufficient_pattern'));continue;
  }
  const exact=anchor.length>=16&&distinct(anchor)>=4?run(anchor,fields,fields):{status:'insufficient_pattern'};
  const row=result(exact.status);
  // Trusted in-process aggregation only; no coordinates in the returned report.
  const record=(match,kind)=>{if(match.displacement!==undefined)observe(d,kind,fields.map(f=>({role:f.role??null,offset:f.offset+match.displacement,length:f.length})));};
  record(exact,'exact');
  // Only investigate unchanged axes after no exact match or weak values anchor.
  // Never infer that the surrounding bytes are an active calibration.
  if(['not_found','insufficient_pattern'].includes(exact.status)){
   const axes=fields.slice(1);
   const axis=axes.slice().sort((a,b)=>b.length-a.length||a.offset-b.offset)[0];
   const minimumAxes=(d.columns>1?1:0)+(d.rows>1?1:0);
   if(minimumAxes>0&&axes.length>=minimumAxes&&axis&&axis.length>=8&&distinct(axis)>=4&&axes.reduce((n,f)=>n+f.length,0)>=16){
    const found=run(axis,axes,fields);
    row.axisHint={status:found.status};
    if(found.displacement!==undefined){
     let changedBytes=0;
     for(let i=0;i<anchor.length;i++)if(reference[anchor.offset+i]!==local[anchor.offset+found.displacement+i])changedBytes++;
     row.axisHint={status:found.status,comparedBytes:anchor.length,changedBytes};
     record(found,'axes');
    }
   }
  }
  // Complementary evidence: an unchanged values field may survive changes
  // to the axes. Search it independently, but never decode the presumed axes.
  if(exact.status==='not_found'&&fields.length>1&&(!row.axisHint||row.axisHint.status==='not_found')){
   const axes=fields.slice(1),minimumAxes=(d.columns>1?1:0)+(d.rows>1?1:0);
   if(minimumAxes>0&&axes.length>=minimumAxes){
    const found=run(anchor,[anchor],fields);
    row.valuesHint={status:found.status};
    if(found.displacement!==undefined){
     let comparedBytes=0,changedBytes=0,changedFields=0;
     for(const axis of axes){
      let changed=0;
      for(let i=0;i<axis.length;i++)if(reference[axis.offset+i]!==local[axis.offset+found.displacement+i])changed++;
      comparedBytes+=axis.length;changedBytes+=changed;if(changed)changedFields++;
     }
     row.valuesHint={status:found.status,comparedBytes,changedBytes,axisCount:axes.length,changedFields};
     record(found,'values');
    }
   }
  }
  rows.push(row);
 }
 guard();
 return {schema:'camarodiag-local-table-identity-v1',definitionCount:definitions.length,reportedCount:rows.length,
  truncated:definitions.length>rows.length||rows.some(r=>['scan_budget','search_incomplete'].includes(r.status)||['scan_budget','search_incomplete'].includes(r.axisHint?.status)||['scan_budget','search_incomplete'].includes(r.valuesHint?.status)),
  rows,tableDefinitionsVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
}
module.exports={inspectTableIdentity,MAX_DEFINITIONS};
