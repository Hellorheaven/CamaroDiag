"use strict";
// Read-only engineering-value comparison of TWO independently reviewed generic
// images. Definitions are file-relative, never ECU addresses. A similar size,
// CAL ID, OS, or matching reference digest alone cannot qualify an unknown file.
const {createHash}=require('node:crypto');
const {digest}=require('./ecu-reference.cjs');
const {isDeepStrictEqual}=require('node:util');
const MAX=64*1024*1024,MAX_CELLS=65536;
const SCHEMA='camarodiag-reviewed-table-pair-v1';
const BINDING=/^asset-ref\.[a-f0-9]{64}$/;
const ID=/^[a-z0-9][a-z0-9.-]{0,63}$/;
const SOURCE=/^[a-z0-9][a-z0-9.-]{0,159}$/;
const widths={U8:1,S8:1,U16:2,S16:2,U32:4,S32:4,F32:4};
const FLAGS=['trustedEvaluator','bothImagesInspected','definitionsDocumented','axesAndUnitsVerified','scopeVerified','privacyCleared','rightsCleared','noExecutableInstructions'];
const fail=code=>{throw Object.assign(Error(code),{code});};
function exact(x,keys){if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).sort().join(',')!==keys.slice().sort().join(','))fail('invalid_table_pair');}
function integer(n,min,max){if(!Number.isSafeInteger(n)||n<min||n>max)fail('invalid_table_pair');return n;}
function label(s,max){if(typeof s!=='string'||s.length<1||s.length>max||s.trim()!==s||s.normalize('NFC')!==s||/[\p{C}\p{Zl}\p{Zp}]|@|https?:\/\/|\b[A-HJ-NPR-Z0-9]{17}\b|\b[0-9]{6,}\b/iu.test(s))fail('invalid_table_pair');return s;}
// Fixed-point coefficients represented as bounded integers to preserve exact
// canonical JSON in JS and Kotlin; denominator is positive.
function encoding(x,count,size){
 exact(x,['offset','type','endian','scaleNumerator','biasNumerator','denominator']);
 if(typeof x.type!=='string'||!Object.hasOwn(widths,x.type)||!['LE','BE'].includes(x.endian))fail('invalid_table_pair');
 const offset=integer(x.offset,0,size-1),scaleNumerator=integer(x.scaleNumerator,-1000000000,1000000000);
 if(!scaleNumerator||offset+count*widths[x.type]>size)fail('invalid_table_pair');
 return {offset,type:x.type,endian:x.endian,scaleNumerator,biasNumerator:integer(x.biasNumerator,-1000000000,1000000000),denominator:integer(x.denominator,1,1000000000)};
}
function field(x,count,a,b){
 exact(x,['unit','reference','candidate']);
 return {unit:label(x.unit,32),reference:encoding(x.reference,count,a),candidate:encoding(x.candidate,count,b)};
}
function axis(x,count,a,b){return x===null?null:field(x,count,a,b);}
function index(c){return {bindings:new Map((c.ecu_asset_bindings??[]).map(b=>[b.id,b])),objects:new Map((c.ecu_binary_objects??[]).map(o=>[o.id,o])),refs:new Map((c.ecu_references??[]).map(r=>[r.id,r]))};}
function resolve(i,id,size){
 const b=i.bindings.get(id),o=b&&i.objects.get(b.objectId);
 if(!b||!o||b.kind!=='calibration'||b.format!=='bin'||b.executionAuthorized!==false||o.sizeBytes!==size)fail('missing_table_reference');
 return {b,o,refs:b.referenceIds.map(id=>i.refs.get(id))};
}
function commonSources(a,b){
 // Require at least one exact documented common variant and controller
 // identity. No compatibility or interchangeability claim is made.
 const key=r=>JSON.stringify([r.controller.manufacturer,r.controller.family,r.controller.module,r.controller.hardwarePartNumber,r.software.osId]);
 const sources=new Set();
 for(const x of a.refs)for(const y of b.refs){
  if(x?.controller.hardwarePartNumber&&x.software.osId&&y&&key(x)===key(y)&&x.variantIds.some(v=>y.variantIds.includes(v)))
   for(const s of x.sourceIds)if(y.sourceIds.includes(s))sources.add(s);
 }
 return sources;
}
function makePair(input,corpus,i=corpus?index(corpus):null){
 exact(input,['referenceBindingId','candidateBindingId','referenceSize','candidateSize','sourceIds','tables']);
 const {referenceBindingId,candidateBindingId}=input;
 if(typeof referenceBindingId!=='string'||typeof candidateBindingId!=='string'||!BINDING.test(referenceBindingId)||!BINDING.test(candidateBindingId)||referenceBindingId===candidateBindingId)fail('invalid_table_pair');
 const a=integer(input.referenceSize,1,MAX),b=integer(input.candidateSize,1,MAX);
 let permitted;
 if(i){
  const left=resolve(i,referenceBindingId,a),right=resolve(i,candidateBindingId,b);
  permitted=commonSources(left,right);
  if(left.o.id===right.o.id||!permitted.size)fail('missing_table_reference');
 }
 if(!Array.isArray(input.sourceIds)||!input.sourceIds.length||input.sourceIds.length>8||input.sourceIds.some(s=>typeof s!=='string'||!SOURCE.test(s)||/\b[A-HJ-NPR-Z0-9]{17}\b/i.test(s)||permitted&&!permitted.has(s))||!isDeepStrictEqual(input.sourceIds,[...new Set(input.sourceIds)].sort()))fail('invalid_table_pair');
 if(!Array.isArray(input.tables)||!input.tables.length||input.tables.length>128)fail('invalid_table_pair');
 const seen=new Set();let cells=0;
 const tables=input.tables.map(t=>{
  exact(t,['id','name','rows','columns','values','xAxis','yAxis']);
  if(typeof t.id!=='string'||!ID.test(t.id)||seen.has(t.id)||/\b[A-HJ-NPR-Z0-9]{17}\b/i.test(t.id))fail('invalid_table_pair');
  seen.add(t.id);exact(t.name,['fr','en']);
  const rows=integer(t.rows,1,256),columns=integer(t.columns,1,256),n=rows*columns;
  cells+=n;if(n>4096||cells>MAX_CELLS)fail('invalid_table_pair');
  return {id:t.id,name:{fr:label(t.name.fr,100),en:label(t.name.en,100)},rows,columns,values:field(t.values,n,a,b),xAxis:axis(t.xAxis,columns,a,b),yAxis:axis(t.yAxis,rows,a,b)};
 });
 if(!isDeepStrictEqual(tables.map(t=>t.id),[...seen].sort()))fail('invalid_table_pair');
 const body={schema:SCHEMA,referenceBindingId,candidateBindingId,referenceSize:a,candidateSize:b,sourceIds:[...input.sourceIds],tables,executionAuthorized:false};
 return {id:'table-pair.'+digest(body),...body};
}
function verifyTablePairChange(change,corpus){
 exact(change,['kind','input','assessment']);if(change.kind!=='ecu_table_pair')fail('invalid_table_pair');
 const pair=makePair(change.input,corpus),a=change.assessment;
 exact(a,['pairDigest',...FLAGS]);
 if(a.pairDigest!==pair.id.slice(11)||FLAGS.some(k=>a[k]!==true))fail('table_pair_review_required');return pair;
}
function validateTablePairs(corpus){
 const rows=Object.hasOwn(corpus,'ecu_table_pairs')?corpus.ecu_table_pairs:[];
 if(!Array.isArray(rows)||rows.length>10000)fail('invalid_table_pair');
 const i=rows.length?index(corpus):null,byKey=new Map();
 for(const r of rows){
  exact(r,['id','schema','referenceBindingId','candidateBindingId','referenceSize','candidateSize','sourceIds','tables','executionAuthorized']);
  const {id,schema,executionAuthorized,...input}=r,expected=makePair(input,corpus,i);
  const k=r.referenceBindingId+'\0'+r.candidateBindingId;
  if(!isDeepStrictEqual(r,expected)||byKey.has(k))fail('invalid_table_pair');byKey.set(k,r);
 }
 return byKey;
}
function mergeTablePair(corpus,change){
 const row=verifyTablePairChange(change,corpus),pairs=validateTablePairs(corpus);
 const old=pairs.get(row.referenceBindingId+'\0'+row.candidateBindingId);
 const reverse=pairs.get(row.candidateBindingId+'\0'+row.referenceBindingId);
 if(old&&reverse)fail('record_conflict');
 if(old){if(!isDeepStrictEqual(row,old))fail('record_conflict');return {changed:false,corpus};}
 if(reverse){
  const swap=f=>f===null?null:{unit:f.unit,reference:f.candidate,candidate:f.reference};
  const oriented=makePair({referenceBindingId:row.candidateBindingId,candidateBindingId:row.referenceBindingId,
   referenceSize:row.candidateSize,candidateSize:row.referenceSize,sourceIds:row.sourceIds,
   tables:row.tables.map(t=>({...t,values:swap(t.values),xAxis:swap(t.xAxis),yAxis:swap(t.yAxis)}))},corpus);
  if(!isDeepStrictEqual(oriented,reverse))fail('record_conflict');
  return {changed:false,corpus};
 }
 return {changed:true,corpus:{...corpus,ecu_table_pairs:[...(corpus.ecu_table_pairs??[]),row].sort((a,b)=>a.id.localeCompare(b.id))}};
}
// A reviewed extension is an additive change against the exact prior pair.
// It cannot silently replace a previously verified table, remove sources,
// reverse its orientation, or reuse an attestation from a different revision.
function verifyTablePairExtension(change,corpus){
 exact(change,['kind','expectedPairId','input','assessment']);
 if(change.kind!=='ecu_table_pair_extension'||typeof change.expectedPairId!=='string'||
    !/^table-pair\.[a-f0-9]{64}$/.test(change.expectedPairId))fail('invalid_table_pair');
 const pair=makePair(change.input,corpus),a=change.assessment;
 exact(a,['extensionDigest',...FLAGS]);
 if(a.extensionDigest!==digest({expectedPairId:change.expectedPairId,pairId:pair.id})||
    FLAGS.some(k=>a[k]!==true))fail('table_pair_review_required');
 return pair;
}
function mergeTablePairExtension(corpus,change){
 const pair=verifyTablePairExtension(change,corpus),pairs=validateTablePairs(corpus);
 const key=pair.referenceBindingId+'\0'+pair.candidateBindingId;
 const prior=pairs.get(key);
 if(!prior)fail('missing_table_reference');
 // Reject inconsistent reverse definitions rather than hiding them.
 if(pairs.has(pair.candidateBindingId+'\0'+pair.referenceBindingId))fail('record_conflict');
 if(isDeepStrictEqual(prior,pair))return {changed:false,corpus};
 if(prior.id!==change.expectedPairId||pair.tables.length<=prior.tables.length||
    prior.sourceIds.some(s=>!pair.sourceIds.includes(s)))fail('record_conflict');
 const nextTables=new Map(pair.tables.map(t=>[t.id,t]));
 if(prior.tables.some(t=>!isDeepStrictEqual(t,nextTables.get(t.id))))fail('record_conflict');
 // Prevent duplicate descriptions of an identical value-field range pair
 // under new IDs. Shared axes alone do not constitute a duplicate table.
 const geometry=t=>JSON.stringify([t.values.reference.offset,t.rows*t.columns*widths[t.values.reference.type],
  t.values.candidate.offset,t.rows*t.columns*widths[t.values.candidate.type]]);
 const existing=new Set(prior.tables.map(t=>t.id)),geometries=new Set(prior.tables.map(geometry));
 for(const t of pair.tables){
  if(existing.has(t.id))continue;
  const key=geometry(t);
  if(geometries.has(key))fail('record_conflict');
  geometries.add(key);
 }
 const next={...corpus,ecu_table_pairs:corpus.ecu_table_pairs.map(t=>t.id===prior.id?pair:t).sort((a,b)=>a.id.localeCompare(b.id))};
 validateTablePairs(next);
 return {changed:true,corpus:next};
}
function read(buffer,e,i){
 const n=e.offset+i*widths[e.type],le=e.endian==='LE';
 const raw=({U8:()=>buffer.readUInt8(n),S8:()=>buffer.readInt8(n),U16:()=>le?buffer.readUInt16LE(n):buffer.readUInt16BE(n),
 S16:()=>le?buffer.readInt16LE(n):buffer.readInt16BE(n),U32:()=>le?buffer.readUInt32LE(n):buffer.readUInt32BE(n),
 S32:()=>le?buffer.readInt32LE(n):buffer.readInt32BE(n),F32:()=>le?buffer.readFloatLE(n):buffer.readFloatBE(n)})[e.type]();
 const v=raw*(e.scaleNumerator/e.denominator)+e.biasNumerator/e.denominator;
 if(!Number.isFinite(v))fail('invalid_table_value');return v;
}
// Read-only preflight of an independently supplied definition on two
// authenticated generic images. No values, offsets or inferred semantics
// leave this report. A numeric pass is NOT a documentary attestation.
function inspectPairNumerics(corpus,input,reference,candidate,{tableIds,guard=()=>{}}={}){
 const pair=makePair(input,corpus),i=index(corpus);
 if(!Buffer.isBuffer(reference)||!Buffer.isBuffer(candidate)||reference.length!==pair.referenceSize||
    candidate.length!==pair.candidateSize||typeof guard!=='function')fail('invalid_local_buffers');
 guard();
 const left=resolve(i,pair.referenceBindingId,reference.length).o,right=resolve(i,pair.candidateBindingId,candidate.length).o;
 const hash=b=>createHash('sha256').update(b).digest('hex');
 if(hash(reference)!==left.sha256||hash(candidate)!==right.sha256)fail('asset_hash_mismatch');
 const selected=tableIds===undefined?pair.tables.map(t=>t.id):tableIds;
 if(!Array.isArray(selected)||selected.length>128||new Set(selected).size!==selected.length||
    selected.some(id=>!pair.tables.some(t=>t.id===id)))fail('invalid_table_pair');
 const wanted=new Set(selected),rows=[];
 function inspectSide(buffer,t,side){
  const fields=[[t.values,t.rows*t.columns,false],[t.xAxis,t.columns,true],[t.yAxis,t.rows,true]].filter(([f])=>f!==null);
  const ranges=fields.map(([f,n])=>({start:f[side].offset,end:f[side].offset+n*widths[f[side].type]})).sort((a,b)=>a.start-b.start);
  if(ranges.some((r,i)=>i>0&&ranges[i-1].end>r.start))return 'overlapping_fields';
  try{
   for(const [f,n,axis] of fields){
    let previous,direction=0;
    for(let k=0;k<n;k++){
     if(k%256===0)guard();
     const value=read(buffer,f[side],k);
     if(axis&&k>0){
      const step=Math.sign(value-previous);
      if(!step||k>1&&step!==direction)return 'non_monotonic_axis';
      direction=step;
     }
     previous=value;
    }
   }
  }catch(e){if(e.code!=='invalid_table_value')throw e;return 'invalid_numeric_data';}
  return 'numeric_check_passed';
 }
 for(const t of pair.tables){
  if(!wanted.has(t.id))continue;
  guard();
  const complete=(t.columns===1||t.xAxis!==null)&&(t.rows===1||t.yAxis!==null);
  const referenceStatus=inspectSide(reference,t,'reference'),candidateStatus=inspectSide(candidate,t,'candidate');
  rows.push({tableId:t.id,axesComplete:complete,referenceStatus,candidateStatus,
   passed:complete&&referenceStatus==='numeric_check_passed'&&candidateStatus==='numeric_check_passed'});
 }
 guard();
 return {schema:'camarodiag-documentary-numeric-preflight-v1',tableCount:rows.length,passedCount:rows.filter(r=>r.passed).length,
  rows,documentaryDefinitionsVerified:false,independentReviewRequired:true,executionAuthorized:false,publicationAuthorized:false};
}
function compareField(a,b,f,n,axis=false){
 let changed=0,lo=Infinity,hi=-Infinity,referenceMin=Infinity,referenceMax=-Infinity,minDelta=Infinity,maxDelta=-Infinity,previousLeft,previousRight,leftDirection=0,rightDirection=0;
 for(let i=0;i<n;i++){
  const left=read(a,f.reference,i),right=read(b,f.candidate,i),delta=right-left;
  if(!Number.isFinite(delta))fail('invalid_table_value');
  if(axis&&i>0){
   const ld=Math.sign(left-previousLeft),rd=Math.sign(right-previousRight);
   if(!ld||!rd||i>1&&(ld!==leftDirection||rd!==rightDirection))fail('invalid_table_value');
   leftDirection=ld;rightDirection=rd;
  }
  previousLeft=left;previousRight=right;
  if(left!==right)changed++;
  referenceMin=Math.min(referenceMin,left);referenceMax=Math.max(referenceMax,left);
  lo=Math.min(lo,right);hi=Math.max(hi,right);minDelta=Math.min(minDelta,delta);maxDelta=Math.max(maxDelta,delta);
 }
 return {unit:f.unit,count:n,changedCount:changed,referenceMin,referenceMax,candidateMin:lo,candidateMax:hi,minDelta,maxDelta};
}
// Reader supplies only authenticated corpus metadata. Unknown local images
// never acquire engineering semantics from offsets in a reference.
function compareTablePairs(corpus,pairs,bindingId,reference,local){
 const empty=status=>({status,tables:[],sourceIds:[],candidateDigestMatched:false,physicalOriginVerified:false,executionAuthorized:false});
 if(!Buffer.isBuffer(reference)||!Buffer.isBuffer(local)||!reference.length||!local.length||reference.length>MAX||local.length>MAX)fail('invalid_local_buffers');
 const candidates=[...pairs.values()].filter(p=>p.referenceBindingId===bindingId||p.candidateBindingId===bindingId);
 if(!candidates.length)return empty('no_reviewed_pair');
 const i=index(corpus),ref=resolve(i,bindingId,reference.length);
 const hash=b=>createHash('sha256').update(b).digest('hex');
 if(hash(reference)!==ref.o.sha256)fail('asset_hash_mismatch');
 const localHash=hash(local);
 const matches=candidates.map(p=>({p,reverse:p.candidateBindingId===bindingId})).filter(({p,reverse})=>{
  const size=reverse?p.referenceSize:p.candidateSize,id=reverse?p.referenceBindingId:p.candidateBindingId;
  return size===local.length&&resolve(i,id,size).o.sha256===localHash;
 });
 if(!matches.length)return empty('unknown_candidate');
 if(matches.length!==1)return empty('ambiguous_candidate');
 const {p:pair,reverse}=matches[0];
 // Reorient only the independently reviewed encodings. Never infer a new
 // definition or silently select one of two conflicting directional reviews.
 const orient=f=>!reverse||f===null?f:{unit:f.unit,reference:f.candidate,candidate:f.reference};
 const tables=pair.tables.map(original=>{
  const t={...original,values:orient(original.values),xAxis:orient(original.xAxis),yAxis:orient(original.yAxis)};
  try{
   const x=t.xAxis?compareField(reference,local,t.xAxis,t.columns,true):null,y=t.yAxis?compareField(reference,local,t.yAxis,t.rows,true):null;
   // Cell-by-cell deltas are not comparable when either coordinate grid
   // changes or an axis for a multi-cell dimension is absent.
   const aligned=(t.columns===1||x!==null&&x.changedCount===0)&&(t.rows===1||y!==null&&y.changedCount===0)&&
     (x===null||x.changedCount===0)&&(y===null||y.changedCount===0);
   return {id:t.id,name:{...t.name},rows:t.rows,columns:t.columns,status:aligned?'aligned':'axes_unaligned',
    xAxis:x,yAxis:y,values:aligned?compareField(reference,local,t.values,t.rows*t.columns):null};
  }catch(e){if(e.code!=='invalid_table_value')throw e;return {id:t.id,name:{...t.name},rows:t.rows,columns:t.columns,status:'invalid_numeric_data',xAxis:null,yAxis:null,values:null};}
 });
 return {status:'reviewed_pair',tables,sourceIds:pair.sourceIds.slice(),candidateDigestMatched:true,physicalOriginVerified:false,executionAuthorized:false};
}
// The signed reference is the only source of field layout. An unknown
// image contributes only exact byte matches, never engineering definitions.
function findTableIdentityHints(corpus,pairs,bindingId,reference,local,guard=()=>{},observe=()=>{}){
 const {inspectTableIdentity}=require('./binary-table-identity.cjs');
 const applicable=[...pairs.values()].filter(p=>p.referenceBindingId===bindingId||p.candidateBindingId===bindingId).sort((a,b)=>a.id.localeCompare(b.id));
 const definitions=new Map();
 if(applicable.length){
  const obj=resolve(index(corpus),bindingId,reference.length).o;
  if(createHash('sha256').update(reference).digest('hex')!==obj.sha256)fail('asset_hash_mismatch');
  for(const p of applicable){
   guard();
   const reverse=p.candidateBindingId===bindingId;
   const field=(f,n,role)=>{const e=reverse?f.candidate:f.reference;return {role,offset:e.offset,length:n*widths[e.type]};};
   for(const t of p.tables){
    const fields=[field(t.values,t.rows*t.columns,'values')];
    if(t.xAxis)fields.push(field(t.xAxis,t.columns,'x'));
    if(t.yAxis)fields.push(field(t.yAxis,t.rows,'y'));
    const d={tableId:t.id,name:{...t.name},rows:t.rows,columns:t.columns,fields,complete:(t.columns===1||!!t.xAxis)&&(t.rows===1||!!t.yAxis)};
    definitions.set(JSON.stringify(d),d);
   }
  }
 }
 return inspectTableIdentity(reference,local,[...definitions.values()],guard,observe);
}
module.exports={makePair,verifyTablePairChange,validateTablePairs,mergeTablePair,verifyTablePairExtension,mergeTablePairExtension,inspectPairNumerics,compareTablePairs,findTableIdentityHints};
