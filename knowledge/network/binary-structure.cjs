"use strict";
// Local descriptive statistics only. No raw bytes, offsets, hashes, addresses,
// table definitions, ECU semantics, programming or publication permissions.
const {inspectNumericPatterns}=require('./binary-numeric-patterns.cjs');
const {inspectNumericRuns}=require('./binary-numeric-runs.cjs');
const {inspectTableShapes}=require('./binary-table-shapes.cjs');
const MAX=64*1024*1024,BLOCK=4096,MIN_SAMPLE=256;
function inspectBinary(bytes,{guard=()=>{}}={}){
 if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX||typeof guard!=='function')throw Error('invalid_local_buffers');
 const histogram=new Uint32Array(256);
 const counts={uniformZero:0,uniformFF:0,uniformOther:0,lowEntropy:0,mediumEntropy:0,highEntropy:0,shortTail:0};
 let blocks=0,zeroBytes=0,ffBytes=0;
 try{
  for(let start=0;start<bytes.length;start+=BLOCK){
   guard();histogram.fill(0);const length=Math.min(BLOCK,bytes.length-start);
   for(let i=start;i<start+length;i++)histogram[bytes[i]]++;
   zeroBytes+=histogram[0];ffBytes+=histogram[255];blocks++;
   if(length<MIN_SAMPLE){counts.shortTail++;continue;}
   if(histogram[0]===length){counts.uniformZero++;continue;}
   if(histogram[255]===length){counts.uniformFF++;continue;}
   if(histogram.some(n=>n===length)){counts.uniformOther++;continue;}
   let entropy=0;
   for(const n of histogram)if(n){const p=n/length;entropy-=p*Math.log2(p);}
   if(entropy<3)counts.lowEntropy++;
   else if(entropy<7)counts.mediumEntropy++;
   else counts.highEntropy++;
  }
  guard();
  return {schema:'camarodiag-local-binary-structure-v1',localSizeBytes:bytes.length,blockSize:BLOCK,
   minimumSampleBytes:MIN_SAMPLE,blockCount:blocks,zeroBytes,ffBytes,counts,
   numericPatterns:inspectNumericPatterns(bytes,guard),numericRuns:inspectNumericRuns(bytes,guard),tableShapes:inspectTableShapes(bytes,guard),
   layoutVerified:false,tableDefinitionsVerified:false,compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
 }finally{histogram.fill(0);}
}
module.exports={inspectBinary};
