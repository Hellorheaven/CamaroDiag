"use strict";
// Non-overlapping windows of 16 words. Four interpretations of the same
// bytes are independent hypotheses, not four independent observations.
// No offsets, values, units, scaling, identities or inferred table definitions.
const MAX=64*1024*1024,WORDS=16,WINDOW=WORDS*2;
const ENCODINGS=['U16LE','U16BE','S16LE','S16BE'];
function inspectNumericPatterns(bytes,guard=()=>{}){
 if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>MAX||typeof guard!=='function')throw Error('invalid_local_buffers');
 const windows=Math.floor(bytes.length/WINDOW);
 const rows=ENCODINGS.map(encoding=>({encoding,increasing:0,decreasing:0,constantStep:0,variableStep:0}));
 function word(offset,encoding){
  const le=encoding.endsWith('LE'),signed=encoding.startsWith('S');
  const raw=le?bytes[offset]+256*bytes[offset+1]:256*bytes[offset]+bytes[offset+1];
  return signed&&raw>=32768?raw-65536:raw;
 }
 for(let i=0;i<windows;i++){
  if(i%128===0)guard();
  const start=i*WINDOW;
  for(const row of rows){
   let previous=word(start,row.encoding),firstStep=0,constant=true,up=true,down=true;
   for(let j=1;j<WORDS;j++){
    const current=word(start+j*2,row.encoding),step=current-previous;
    if(j===1)firstStep=step;else if(step!==firstStep)constant=false;
    if(step<=0)up=false;if(step>=0)down=false;
    if(!up&&!down)break;
    previous=current;
   }
   if(up||down){if(up)row.increasing++;else row.decreasing++;if(constant)row.constantStep++;else row.variableStep++;}
  }
 }
 guard();
 return {windowWords:WORDS,windowCount:windows,tailBytes:bytes.length%WINDOW,rows,axisDefinitionsVerified:false};
}
module.exports={inspectNumericPatterns};
