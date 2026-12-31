"use strict";
// Trusted local aggregation. Only exact same documentary identity, shape,
// controller scope and role-aware local field ranges are grouped. A different
// reference binary is not necessarily an independent documentary source.
const MAX_REFERENCES=4,MAX_ROWS=64,MAX_GROUPS=MAX_REFERENCES*MAX_ROWS;
const fail=()=>{throw Error('invalid_corroboration_observation');};
const label=s=>typeof s==='string'&&s.length>=1&&s.length<=100&&s.trim()===s&&s.normalize('NFC')===s&&!/[\p{C}\p{Zl}\p{Zp}]|@|https?:\/\/|\b[A-HJ-NPR-Z0-9]{17}\b|\b[0-9]{6,}\b/iu.test(s);
function summarizeCorroboration(references){
 if(!Array.isArray(references)||references.length>MAX_REFERENCES)fail();
 const groups=new Map(),seen=new Set();
 let analyzed=0,partial=0,unavailable=0;
 for(const ref of references){
  if(typeof ref?.objectId!=='string'||seen.has(ref.objectId))fail();
  seen.add(ref.objectId);
  if(ref.status==='unavailable'){unavailable++;continue;}
  if(ref.status!=='analyzed'||!Array.isArray(ref.observations)||ref.observations.length>MAX_ROWS||typeof ref.truncated!=='boolean'||typeof ref.scope!=='string')fail();
  analyzed++;if(ref.truncated)partial++;
  for(const o of ref.observations){
   if(!['exact','axes','values'].includes(o.kind)||typeof o.tableId!=='string'||
     !Number.isInteger(o.rows)||o.rows<1||o.rows>256||!Number.isInteger(o.columns)||o.columns<1||o.columns>256||o.rows*o.columns>4096||
     !label(o.name?.fr)||!label(o.name?.en)||!Array.isArray(o.fields)||o.fields.length<1||o.fields.length>3||
     o.fields[0].role!=='values'||new Set(o.fields.map(f=>f.role)).size!==o.fields.length||
     o.fields.some(f=>!['values','x','y'].includes(f.role)||!Number.isSafeInteger(f.offset)||f.offset<0||!Number.isSafeInteger(f.length)||f.length<1||f.offset+f.length>64*1024*1024))fail();
   const key=JSON.stringify([ref.scope,o.tableId,o.name.fr,o.name.en,o.rows,o.columns]);
   let group=groups.get(key);
   if(!group){group={name:{fr:o.name.fr,en:o.name.en},rows:o.rows,columns:o.columns,locations:new Map(),references:new Set()};groups.set(key,group);}
   // Positions exist only as ephemeral in-process grouping keys.
   const location=JSON.stringify(o.fields.map(f=>[f.role,f.offset,f.length]));
   let entry=group.locations.get(location);
   if(!entry){entry=new Map();group.locations.set(location,entry);}
   const kinds=entry.get(ref.objectId)??new Set();
   kinds.add(o.kind);entry.set(ref.objectId,kinds);group.references.add(ref.objectId);
  }
 }
 if(groups.size>MAX_GROUPS)fail();
 const rows=[...groups.values()].map(g=>{
  const locations=[...g.locations.values()];
  const bestLocationReferenceCount=Math.max(...locations.map(x=>x.size));
  const exactCorroborated=locations.some(x=>[...x.values()].filter(k=>k.has('exact')).length>=2);
  const complementaryPartial=locations.some(location=>{
   const axes=[...location].filter(([,kinds])=>kinds.has('axes')).map(([id])=>id);
   const payload=[...location].filter(([,kinds])=>kinds.has('values')).map(([id])=>id);
   return axes.some(a=>payload.some(b=>a!==b));
  });
  const status=locations.length>1?'multiple_locations':bestLocationReferenceCount>=2?'concordant':'single_reference';
  const supportLevel=status==='multiple_locations'?'competing':status==='single_reference'?'isolated':
   exactCorroborated?'repeated_full':complementaryPartial?'complementary_partial':'concordant_geometry';
  return {name:g.name,rows:g.rows,columns:g.columns,status,locationCount:locations.length,referenceCount:g.references.size,
   bestLocationReferenceCount,exactCorroborated,complementaryPartial,supportLevel};
 }).sort((a,b)=>b.bestLocationReferenceCount-a.bestLocationReferenceCount||a.name.en.localeCompare(b.name.en)||a.rows-b.rows||a.columns-b.columns);
 return {analyzedReferenceCount:analyzed,partialReferenceCount:partial,unavailableReferenceCount:unavailable,rows,
  independentSourcesVerified:false,tableDefinitionsVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
}
module.exports={summarizeCorroboration,MAX_REFERENCES};
