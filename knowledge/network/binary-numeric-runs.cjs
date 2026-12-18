"use strict";
// Aggregate maximal strict monotonic runs. The turning word belongs to
// both adjacent runs; overlapping interpretations must not be summed.
const MAX=64*1024*1024,MIN_WORDS=16;
const ENCODINGS=Object.freeze(['U8','S8','U16LE','U16BE','S16LE','S16BE','U32LE','U32BE','S32LE','S32BE']);
function inspectNumericRuns(bytes,guard=()=>{}){
 if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX||typeof guard!=='function')throw Error('invalid_local_buffers');
 const rows=[];
 for(const encoding of ENCODINGS){
  const width=encoding.includes('32')?4:encoding.includes('16')?2:1;
  const signed=encoding.startsWith('S'),le=encoding.endsWith('LE'),mod=2**(width*8);
  const read=offset=>{
   let n=0;
   for(let j=0;j<width;j++)n=n*256+bytes[offset+(le?width-1-j:j)];
   return signed&&n>=mod/2?n-mod:n;
  };
  const row={encoding,width,alignments:width,increasing:0,decreasing:0,constantStep:0,variableStep:0,longestWords:0};
  for(let offset=0;offset<width;offset++){
   guard();let previous=0,length=0,direction=0,firstStep=0,constant=true;
   const flush=()=>{
    if(length<MIN_WORDS)return;
    if(direction>0)row.increasing++;else row.decreasing++;
    if(constant)row.constantStep++;else row.variableStep++;
    row.longestWords=Math.max(row.longestWords,length);
   };
   for(let p=offset,index=0;p+width<=bytes.length;p+=width,index++){
    if(index%4096===0)guard();
    const current=read(p);
    if(length===0){previous=current;length=1;continue;}
    const step=current-previous,sign=Math.sign(step);
    if(sign===0){flush();length=1;direction=0;constant=true;}
    else if(sign===direction){length++;if(step!==firstStep)constant=false;}
    else{flush();length=2;direction=sign;firstStep=step;constant=true;}
    previous=current;
   }
   flush();
  }
  rows.push(row);
 }
 guard();
 return {minimumWords:MIN_WORDS,rows,axisDefinitionsVerified:false};
}
module.exports={inspectNumericRuns,ENCODINGS};
