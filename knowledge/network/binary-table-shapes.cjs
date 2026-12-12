"use strict";
// A shape hint is two adjacent, reset-separated monotone runs followed
// by enough words for a nonconstant sampled grid. This is not a map decoder.
const MAX=64*1024*1024,LIMIT=4096;
const DIMENSIONS=Object.freeze([4,8,12,16,24,32]);
const ENCODINGS=Object.freeze(['U16LE','U16BE','S16LE','S16BE']);
const allowed=new Set(DIMENSIONS);
function inspectTableShapes(bytes,guard=()=>{}){
 if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX||typeof guard!=='function')throw Error('invalid_local_buffers');
 const results=[];
 for(const encoding of ENCODINGS){
  const le=encoding.endsWith('LE'),signed=encoding.startsWith('S');
  const read=p=>{const n=le?bytes[p]+256*bytes[p+1]:256*bytes[p]+bytes[p+1];return signed&&n>=32768?n-65536:n;};
  const counts=new Map();let evaluated=0,eligible=0;
  for(let offset=0;offset<2;offset++)for(const direction of [1,-1]){
   guard();let priorLength=0,length=0,previous=0;
   for(let p=offset,index=0;p+1<bytes.length;p+=2,index++){
    if(index%4096===0)guard();
    const current=read(p);
    if(length===0)length=1;
    else if((current-previous)*direction>0)length++;
    else{
     const cells=priorLength*length;
     if(allowed.has(priorLength)&&allowed.has(length)&&p+cells*2<=bytes.length){
      eligible++;
      if(evaluated<LIMIT){
       evaluated++;
       const first=current;
       let varied=false;
       // Inspect a fixed set of evenly distributed samples, not all cells.
       for(let j=1;j<8;j++)if(read(p+2*Math.floor(j*(cells-1)/7))!==first){varied=true;break;}
       if(varied){
        const key=priorLength+':'+length;
        counts.set(key,(counts.get(key)??0)+1);
       }
      }
     }
     priorLength=length;length=1;
    }
    previous=current;
   }
  }
  const shapes=DIMENSIONS.flatMap(first=>DIMENSIONS.flatMap(second=>{
   const count=counts.get(first+':'+second);
   return count?[{firstAxisWords:first,secondAxisWords:second,count}]:[];
  }));
  results.push({encoding,eligible,evaluated,truncated:eligible>evaluated,shapes});
 }
 guard();
 return {minimumAxisWords:4,maximumAxisWords:32,candidateLimitPerEncoding:LIMIT,rows:results,tableDefinitionsVerified:false};
}
module.exports={inspectTableShapes,DIMENSIONS,ENCODINGS};
