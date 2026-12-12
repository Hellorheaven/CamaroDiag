"use strict";
// Geometry-only overlap with authenticated table definitions. The caller must
// choose a catalogue binding; no name, unit, value or offset leaves this module.
const {DIMENSIONS,ENCODINGS}=require('./binary-table-shapes.cjs');
const allowed=new Set(DIMENSIONS);
function reviewedShapeOverlap(report,pairs,bindingId,guard=()=>{}){
 if(!report||report.tableDefinitionsVerified!==false||!Array.isArray(report.rows)||report.rows.length!==4||
   typeof bindingId!=='string'||!/^asset-ref\.[a-f0-9]{64}$/.test(bindingId))throw Error('invalid_shape_review');
 const known=new Map();let pairCount=0,reviewedTableCount=0,eligibleTableCount=0;
 for(const pair of pairs.values()){
  guard();
  if(pair.referenceBindingId!==bindingId&&pair.candidateBindingId!==bindingId)continue;
  pairCount++;
  const side=pair.referenceBindingId===bindingId?'reference':'candidate';
  for(const t of pair.tables){
   reviewedTableCount++;
   if(!allowed.has(t.columns)||!allowed.has(t.rows)||!t.xAxis||!t.yAxis)continue;
   const x=t.xAxis[side],y=t.yAxis[side],v=t.values[side];
   const encoding=x.type+x.endian;
   if(!ENCODINGS.includes(encoding)||y.type+y.endian!==encoding||v.type+v.endian!==encoding)continue;
   let first,second;
   if(x.offset+t.columns*2===y.offset&&y.offset+t.rows*2===v.offset){first=t.columns;second=t.rows;}
   else if(y.offset+t.rows*2===x.offset&&x.offset+t.columns*2===v.offset){first=t.rows;second=t.columns;}
   else continue;
   eligibleTableCount++;
   const key=encoding+':'+first+':'+second;
   if(!known.has(key))known.set(key,{encoding,firstAxisWords:first,secondAxisWords:second,sourceIds:new Set()});
   const entry=known.get(key);
   for(const id of pair.sourceIds)if(entry.sourceIds.size<8)entry.sourceIds.add(id);
  }
 }
 const local=new Map();
 for(const row of report.rows)for(const s of row.shapes)local.set(row.encoding+':'+s.firstAxisWords+':'+s.secondAxisWords,s.count);
 const geometries=[...known.values()].sort((a,b)=>ENCODINGS.indexOf(a.encoding)-ENCODINGS.indexOf(b.encoding)||
  a.firstAxisWords-b.firstAxisWords||a.secondAxisWords-b.secondAxisWords).map(g=>({
   encoding:g.encoding,firstAxisWords:g.firstAxisWords,secondAxisWords:g.secondAxisWords,
   localHintCount:local.get(g.encoding+':'+g.firstAxisWords+':'+g.secondAxisWords)??0,sourceIds:[...g.sourceIds].sort()
  }));
 guard();
 return {schema:'camarodiag-local-shape-review-v1',bindingId,pairCount,reviewedTableCount,eligibleTableCount,
   reviewedGeometryCount:geometries.length,overlapGeometryCount:geometries.filter(g=>g.localHintCount>0).length,
   partialScan:report.rows.some(r=>r.truncated),geometries,tableDefinitionsVerified:false,compatibilityConfirmed:false,
   executionAuthorized:false,publicationAuthorized:false};
}
module.exports={reviewedShapeOverlap};
